#include "AudioEngine.h"

#define SP_LOG_MODULE "AudioEngine"
#include "SiliconLog.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>
#include <cerrno>
#include <pthread.h>
#include <sched.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <thread>
#include <unistd.h>

extern "C" {
#include <libswresample/swresample.h>
#include <libavutil/opt.h>
#include <libavutil/channel_layout.h>
#include <libavutil/mathematics.h>
}

namespace {
    // Queue ceiling while the scope is consuming: keeps buffered-ahead inside
    // the slider's depth, with room for the compensation to span one BT-sized
    // callback interval (~12k frames on some transports).
    constexpr int kScopeVisibleMaxQueueTargetFrames = 8192;
    // Same budget as the frame count above, but rate-scaled so high-rate
    // transports keep the same wall-clock headroom.
    constexpr int kScopeVisibleMaxQueueBudgetMs = 170;
    // Recovery headroom must stay within what the scope's delay estimator spans.
    constexpr int kScopeVisibleRecoveryMaxQueueFrames = 14000;
    // The spatializer already adds algorithmic latency; do not multiply that
    // with seconds of decoded-ahead queue during background/recovery fills.
    constexpr int kSpatializerMaxQueueBudgetMs = 100;

    pid_t currentThreadId() {
#ifdef SYS_gettid
        return static_cast<pid_t>(syscall(SYS_gettid));
#else
        return getpid();
#endif
    }

    void promoteThreadForAudio(const char* role, int targetNice) {
        const pid_t tid = currentThreadId();
#ifdef __linux__
        sched_param realTimeParams{};
        realTimeParams.sched_priority = 1;
        if (pthread_setschedparam(pthread_self(), SCHED_RR, &realTimeParams) == 0) {
            LOGD(
                    "Thread real-time scheduling enabled for %s: tid=%d policy=SCHED_RR priority=1",
                    role,
                    static_cast<int>(tid)
            );
            return;
        }
#endif
        const int before = getpriority(PRIO_PROCESS, tid);
        errno = 0;
        if (setpriority(PRIO_PROCESS, tid, targetNice) == 0) {
            const int after = getpriority(PRIO_PROCESS, tid);
            LOGD(
                    "Thread priority promoted for %s: tid=%d nice(before=%d after=%d target=%d)",
                    role,
                    static_cast<int>(tid),
                    before,
                    after,
                    targetNice
            );
            return;
        }

        const int err = errno;
        LOGD(
                "Thread priority promotion skipped for %s: tid=%d targetNice=%d errno=%d",
                role,
                static_cast<int>(tid),
                targetNice,
                err
        );
    }

    const char* outputResamplerName(int preference) {
        return preference == 2 ? "SoX" : "Built-in";
    }
}

void AudioEngine::resetResamplerStateLocked(bool preserveBuffer) {
    if (!preserveBuffer) {
        resampleInputBuffer.clear();
        resampleInputStartFrame = 0;
        resampleInputPosition = 0.0;
        sharedAbsoluteInputPosition = 0;
        const double currentPosition = positionSeconds.load();
        sharedAbsoluteInputPositionBaseSeconds = currentPosition >= 0.0 ? currentPosition : 0.0;
        outputClockSeconds = currentPosition >= 0.0 ? currentPosition : 0.0;
        timelineSmoothedSeconds = outputClockSeconds;
    } else {
        // When switching resamplers, preserve the tracking but reset the buffer
        // New buffer starts empty, so position relative to buffer start is 0
        resampleInputBuffer.clear();
        resampleInputStartFrame = 0;
        resampleInputPosition = 0.0;
    }
    timelineSmootherInitialized = false;
    if (!preserveBuffer) {
        effectChain.reset();
        spatializerEngine.reset();
    }
    resetLookaheadClipperStateLocked();
    pendingBackwardTimelineTargetSeconds = -1.0;
    pendingBackwardTimelineConfirmations = 0;
    resamplerPathLoggedForCurrentTrack = false;
    resamplerNoOpLoggedForCurrentTrack = false;
    if (outputSoxrContext != nullptr) {
        swr_close(outputSoxrContext);
        swr_init(outputSoxrContext);
        // SoX uses internal buffering, so we don't set position explicitly.
        // It will continue processing from the next frame read from decoder.
    }
}

void AudioEngine::freeOutputSoxrContextLocked() {
    if (outputSoxrContext != nullptr) {
        swr_free(&outputSoxrContext);
    }
    outputSoxrInputRate = 0;
    outputSoxrOutputRate = 0;
    outputSoxrChannels = 0;
}

bool AudioEngine::ensureOutputSoxrContextLocked(int channels, int inputRate, int outputRate) {
    if (channels <= 0 || inputRate <= 0 || outputRate <= 0) {
        return false;
    }

    if (outputSoxrContext != nullptr &&
        outputSoxrChannels == channels &&
        outputSoxrInputRate == inputRate &&
        outputSoxrOutputRate == outputRate) {
        return true;
    }

    freeOutputSoxrContextLocked();

    AVChannelLayout inLayout{};
    av_channel_layout_default(&inLayout, channels > 0 ? channels : 2);
    AVChannelLayout outLayout{};
    av_channel_layout_copy(&outLayout, &inLayout);

    int result = swr_alloc_set_opts2(
            &outputSoxrContext,
            &outLayout,
            AV_SAMPLE_FMT_FLT,
            outputRate,
            &inLayout,
            AV_SAMPLE_FMT_FLT,
            inputRate,
            0,
            nullptr
    );

    av_channel_layout_uninit(&outLayout);
    av_channel_layout_uninit(&inLayout);

    if (result < 0 || outputSoxrContext == nullptr) {
        LOGE("SoX context allocation failed (channels=%d inRate=%d outRate=%d result=%d)",
             channels, inputRate, outputRate, result);
        freeOutputSoxrContextLocked();
        return false;
    }

    // Select SoX resampler engine in libswresample.
    if (av_opt_set_int(outputSoxrContext, "resampler", SWR_ENGINE_SOXR, 0) < 0) {
        LOGE("Failed to select SWR_ENGINE_SOXR in swresample options");
        freeOutputSoxrContextLocked();
        return false;
    }

    if (swr_init(outputSoxrContext) < 0) {
        LOGE("SoX swr_init failed (channels=%d inRate=%d outRate=%d)", channels, inputRate, outputRate);
        freeOutputSoxrContextLocked();
        return false;
    }

    LOGD("SoX context ready (channels=%d inRate=%d outRate=%d)", channels, inputRate, outputRate);

    outputSoxrChannels = channels;
    outputSoxrInputRate = inputRate;
    outputSoxrOutputRate = outputRate;
    return true;
}

int AudioEngine::readFromDecoderLocked(float* buffer, int numFrames, int channels, bool& reachedEnd) {
    if (!decoder || !buffer || numFrames <= 0 || channels <= 0) return 0;

    const int mode = repeatMode.load();
    const int loopPassLimit = offlineLoopPointRepeatPasses.load(std::memory_order_relaxed);
    auto readDecoderFrames = [&](float* destination, int frameCount) -> int {
        if (offlineRenderMode.load(std::memory_order_relaxed) && mode == 2 && loopPassLimit > 0 &&
            decoder->getLoopPointWrapCount() >= loopPassLimit) {
            reachedEnd = true;
            return 0;
        }
        return decoder->read(destination, frameCount);
    };

    int framesRead = readDecoderFrames(buffer, numFrames);
    if (framesRead > 0) {
        if (mode == 2 && framesRead < numFrames) {
            // Keep filling in loop-point mode to avoid inserting silence when a
            // decoder emits a short chunk around wrap boundaries.
            int total = framesRead;
            constexpr int kMaxTopUpRounds = 8;
            for (int round = 0; round < kMaxTopUpRounds && total < numFrames; ++round) {
                float* writePtr = buffer + static_cast<size_t>(total) * channels;
                const int remaining = numFrames - total;
                int more = readDecoderFrames(writePtr, remaining);
                if (more > 0) {
                    total += more;
                    continue;
                }

                bool recovered = false;
                for (int retry = 0; retry < 8; ++retry) {
                    more = readDecoderFrames(writePtr, remaining);
                    if (more > 0) {
                        total += more;
                        recovered = true;
                        break;
                    }
                }
                if (!recovered) {
                    break;
                }
            }
            transportStallStartNs.store(0, std::memory_order_relaxed);
            return total;
        }
        transportStallStartNs.store(0, std::memory_order_relaxed);
        return framesRead;
    }

    if (decoder->hasFatalReadError()) {
        // Transport error, not EOF: hold position and keep retrying on every
        // callback. Only a stall timeout ends this, as an honest error.
        const int64_t nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch()
        ).count();
        const int64_t stallStartNs = transportStallStartNs.load(std::memory_order_relaxed);
        if (stallStartNs == 0) {
            transportStallStartNs.store(nowNs, std::memory_order_relaxed);
            LOGE("Transport stalled mid-track (pos=%.2f), retrying reads",
                 decoder->getPlaybackPositionSeconds());
        } else if (nowNs - stallStartNs > kTransportStallTimeoutNs) {
            transportStallStartNs.store(0, std::memory_order_relaxed);
            naturalEndPending.store(false);
            transportErrorPending.store(true);
            isPlaying.store(false);
            LOGE("Transport still stalled after timeout, stopping (pos=%.2f)",
                 decoder->getPlaybackPositionSeconds());
        }
        return 0;
    }

    if (mode == 2) {
        // Loop-point mode can return transient 0-frame reads at wrap boundaries.
        for (int retry = 0; retry < 32; ++retry) {
            framesRead = readDecoderFrames(buffer, numFrames);
            if (framesRead > 0) {
                return framesRead;
            }
        }
        static std::atomic<int> exhaustedLoopPointLogs{0};
        if (exhaustedLoopPointLogs.fetch_add(1) < 5) {
            LOGD(
                    "Loop-point mode: decoder returned no frames after 32 retries (pos=%.2f)",
                    decoder->getPlaybackPositionSeconds()
            );
        }
    }

    if (mode == 3) {
        // Repeat current subtune/track only.
        decoder->seek(0.0);
        positionSeconds.store(0.0);
        resetResamplerStateLocked();
        sharedAbsoluteInputPositionBaseSeconds = 0.0;
        outputClockSeconds = 0.0;
        timelineSmoothedSeconds = 0.0;
        timelineSmootherInitialized = false;
        framesRead = readDecoderFrames(buffer, numFrames);
        if (framesRead > 0) {
            return framesRead;
        }
    }

    if (mode == 1) {
        // Repeat whole track set: advance subtune when available, otherwise restart from start.
        const int subtuneCount = std::max(1, decoder->getSubtuneCount());
        if (subtuneCount > 1) {
            const int currentIndex = std::clamp(decoder->getCurrentSubtuneIndex(), 0, subtuneCount - 1);
            bool switched = false;
            if (currentIndex + 1 < subtuneCount) {
                switched = decoder->selectSubtune(currentIndex + 1);
            } else {
                switched = decoder->selectSubtune(0);
                if (switched) {
                    decoder->seek(0.0);
                }
            }
            if (!switched) {
                decoder->seek(0.0);
            }
            positionSeconds.store(0.0);
            resetResamplerStateLocked();
            sharedAbsoluteInputPositionBaseSeconds = 0.0;
            outputClockSeconds = 0.0;
            timelineSmoothedSeconds = 0.0;
            timelineSmootherInitialized = false;
            framesRead = readDecoderFrames(buffer, numFrames);
            if (framesRead > 0) {
                return framesRead;
            }
        } else {
            decoder->seek(0.0);
            positionSeconds.store(0.0);
            resetResamplerStateLocked();
            sharedAbsoluteInputPositionBaseSeconds = 0.0;
            outputClockSeconds = 0.0;
            timelineSmoothedSeconds = 0.0;
            timelineSmootherInitialized = false;
            framesRead = readDecoderFrames(buffer, numFrames);
            if (framesRead > 0) {
                return framesRead;
            }
        }
    }

    if (mode != 2) {
        reachedEnd = true;
    }
    return 0;
}

void AudioEngine::renderResampledLocked(
        float* outputData,
        int32_t numFrames,
        int channels,
        int streamRate,
        bool& reachedEnd,
        int* renderedFrames) {
    if (renderedFrames) *renderedFrames = 0;
    if (!decoder || !outputData || numFrames <= 0 || channels <= 0) {
        if (outputData && numFrames > 0) {
            memset(outputData, 0, numFrames * std::max(channels, 1) * sizeof(float));
        }
        return;
    }

    const int renderRate = decoderRenderSampleRate > 0 ? decoderRenderSampleRate : streamRate;
    if (streamRate <= 0 || renderRate == streamRate) {
        if (!resamplerNoOpLoggedForCurrentTrack) {
            LOGD(
                    "Resampler bypassed: decoderRate=%d streamRate=%d (decoder=%s preference=%s)",
                    renderRate,
                    streamRate,
                    decoder ? decoder->getName() : "none",
                    outputResamplerName(outputResamplerPreference)
            );
            resamplerNoOpLoggedForCurrentTrack = true;
        }
        int framesRead = readFromDecoderLocked(outputData, numFrames, channels, reachedEnd);
        if (renderedFrames) *renderedFrames = std::max(0, framesRead);
        if (framesRead < numFrames) {
            memset(
                    outputData + (framesRead * channels),
                    0,
                    (numFrames - framesRead) * channels * sizeof(float)
            );
        }
        return;
    }

    const bool decoderHasDiscontinuousTimeline =
            decoder->getTimelineMode() == AudioDecoder::TimelineMode::Discontinuous;
    const bool allowSoxForCurrentDecoder = !decoderHasDiscontinuousTimeline;
    if (outputResamplerPreference == 2 && !outputSoxrUnavailable && allowSoxForCurrentDecoder) {
        if (!resamplerPathLoggedForCurrentTrack) {
            LOGD(
                    "Resampler path selected: SoX (decoderRate=%d -> streamRate=%d, decoder=%s)",
                    renderRate,
                    streamRate,
                    decoder ? decoder->getName() : "none"
            );
            resamplerPathLoggedForCurrentTrack = true;
        }
        renderSoxrResampledLocked(outputData, numFrames, channels, streamRate, renderRate, reachedEnd, renderedFrames);
        return;
    }

    if (outputResamplerPreference == 2 && decoderHasDiscontinuousTimeline && !resamplerPathLoggedForCurrentTrack) {
        LOGD(
                "Resampler path selected: Built-in linear (SoX experimental guard, decoderRate=%d -> streamRate=%d, decoder=%s)",
                renderRate,
                streamRate,
                decoder ? decoder->getName() : "none"
        );
        resamplerPathLoggedForCurrentTrack = true;
    }

    if (!resamplerPathLoggedForCurrentTrack) {
        LOGD(
                "Resampler path selected: Built-in linear (decoderRate=%d -> streamRate=%d, decoder=%s, pref=%s, soxUnavailable=%d)",
                renderRate,
                streamRate,
                decoder ? decoder->getName() : "none",
                outputResamplerName(outputResamplerPreference),
                outputSoxrUnavailable ? 1 : 0
        );
        resamplerPathLoggedForCurrentTrack = true;
    }

    const double inputPerOutputFrame = static_cast<double>(renderRate) / static_cast<double>(streamRate);
    // Channel-scope captures are published per decode callback so an attached
    // visualizer sees fresh per-frame data; audio-only exports have no
    // consumer for them, so they keep the larger chunk and skip that overhead.
    const bool needsScopeChunks = offlineRenderMode.load(std::memory_order_relaxed) &&
            channelScopeVisualizerActive.load(std::memory_order_relaxed);
    const int decodeChunkFrames = needsScopeChunks ? 128 : 1024;
    const size_t neededScratchSize = static_cast<size_t>(decodeChunkFrames) * channels;
    if (resampleDecodeScratch.size() < neededScratchSize) {
        resampleDecodeScratch.resize(neededScratchSize);
    }

    int outFrame = 0;
    while (outFrame < numFrames) {
        int totalFrames = static_cast<int>(resampleInputBuffer.size() / channels);
        int availableFrames = std::max(0, totalFrames - resampleInputStartFrame);
        int baseFrame = static_cast<int>(std::floor(resampleInputPosition));

        while (baseFrame + 1 >= availableFrames) {
            int decoded = readFromDecoderLocked(resampleDecodeScratch.data(), decodeChunkFrames, channels, reachedEnd);
            if (decoded <= 0) {
                break;
            }
            sharedAbsoluteInputPosition += decoded;  // Track total frames consumed
            const size_t oldSize = resampleInputBuffer.size();
            const size_t appendCount = static_cast<size_t>(decoded) * channels;
            resampleInputBuffer.resize(oldSize + appendCount);
            memcpy(
                    resampleInputBuffer.data() + oldSize,
                    resampleDecodeScratch.data(),
                    appendCount * sizeof(float)
            );
            totalFrames = static_cast<int>(resampleInputBuffer.size() / channels);
            availableFrames = std::max(0, totalFrames - resampleInputStartFrame);
            baseFrame = static_cast<int>(std::floor(resampleInputPosition));
        }

        totalFrames = static_cast<int>(resampleInputBuffer.size() / channels);
        availableFrames = std::max(0, totalFrames - resampleInputStartFrame);
        baseFrame = static_cast<int>(std::floor(resampleInputPosition));
        if (baseFrame >= availableFrames) {
            break;
        }

        int nextFrame = std::min(baseFrame + 1, availableFrames - 1);
        const double frac = std::clamp(resampleInputPosition - baseFrame, 0.0, 1.0);

        const int absoluteBaseFrame = resampleInputStartFrame + baseFrame;
        const int absoluteNextFrame = resampleInputStartFrame + nextFrame;
        for (int c = 0; c < channels; ++c) {
            const float a = resampleInputBuffer[static_cast<size_t>(absoluteBaseFrame) * channels + c];
            const float b = resampleInputBuffer[static_cast<size_t>(absoluteNextFrame) * channels + c];
            outputData[static_cast<size_t>(outFrame) * channels + c] =
                    static_cast<float>(a + (b - a) * frac);
        }

        outFrame++;
        resampleInputPosition += inputPerOutputFrame;
    }

    if (outFrame < numFrames) {
        memset(
                outputData + (static_cast<size_t>(outFrame) * channels),
                0,
                (numFrames - outFrame) * channels * sizeof(float)
        );
    }

    const int totalFrames = static_cast<int>(resampleInputBuffer.size() / channels);
    const int availableFrames = std::max(0, totalFrames - resampleInputStartFrame);
    int trimFrames = std::max(0, static_cast<int>(std::floor(resampleInputPosition)) - 1);
    trimFrames = std::min(trimFrames, availableFrames);
    if (trimFrames > 0) {
        resampleInputStartFrame += trimFrames;
        resampleInputPosition -= trimFrames;
    }

    // Compact infrequently to avoid per-callback front erases.
    if (resampleInputStartFrame > 4096) {
        resampleInputBuffer.erase(
                resampleInputBuffer.begin(),
                resampleInputBuffer.begin() + (static_cast<size_t>(resampleInputStartFrame) * channels)
        );
        resampleInputStartFrame = 0;
    }
    if (renderedFrames) *renderedFrames = outFrame;
}

void AudioEngine::setOfflineLoopPointRepeatPasses(int passes) {
    std::lock_guard<std::mutex> lock(decoderMutex);
    offlineLoopPointRepeatPasses.store(std::max(0, passes), std::memory_order_relaxed);
    if (decoder) decoder->resetLoopPointWrapCount();
}

int AudioEngine::getOfflineLoopPointWrapCount() {
    std::lock_guard<std::mutex> lock(decoderMutex);
    return decoder ? decoder->getLoopPointWrapCount() : 0;
}

int AudioEngine::renderOfflineAudioFrames(float* outputStereo, int numFrames, int sampleRateHz) {
    if (!outputStereo || numFrames <= 0 || sampleRateHz <= 0) return -1;

    std::lock_guard<std::mutex> lock(decoderMutex);
    if (!decoder) return -1;

    const int decodeChannels = std::clamp(decoder->getChannelCount(), 1, 16);
    const auto bedLayout = resolveDecoderOutputBedLayoutLocked(decodeChannels);
    std::vector<float> buffer(static_cast<size_t>(numFrames) * static_cast<size_t>(std::max(2, decodeChannels)));
    bool reachedEnd = false;
    int renderedFrames = 0;
    renderResampledLocked(buffer.data(), numFrames, decodeChannels, sampleRateHz, reachedEnd, &renderedFrames);
    renderedFrames = std::clamp(renderedFrames, 0, numFrames);

    const double nextPosition = positionSeconds.load(std::memory_order_relaxed) +
            static_cast<double>(renderedFrames) / sampleRateHz;
    const double duration = decoder->getDuration();
    positionSeconds.store(duration > 0.0 ? std::min(nextPosition, duration) : nextPosition,
                          std::memory_order_relaxed);
    const float endFadeGain = computeEndFadeGainLocked(positionSeconds.load(std::memory_order_relaxed));

    applyGain(buffer.data(), renderedFrames, decodeChannels, endFadeGain);
    effectChain.processInputStage(buffer.data(), renderedFrames, decodeChannels);
    spatializerEngine.processOrDownmix(
            buffer.data(),
            outputStereo,
            renderedFrames,
            decodeChannels,
            bedLayout,
            2,
            sampleRateHz
    );
    if (reachedEnd && renderedFrames < numFrames) {
        // Render the convolution tail that is still pending in the spatializer.
        const int flushed = spatializerEngine.flush(
                outputStereo + static_cast<size_t>(renderedFrames) * 2,
                numFrames - renderedFrames
        );
        renderedFrames += flushed;
    }
    applyMasterChannelRouting(outputStereo, renderedFrames, 2);
    effectChain.processNodesAndMasterStage(
            outputStereo,
            renderedFrames,
            2,
            sampleRateHz,
            decodeChannels != 2
    );
    applyOutputLimiter(outputStereo, renderedFrames, 2);
    applyLookaheadClipper(outputStereo, renderedFrames, 2, sampleRateHz);
    for (int i = 0; i < renderedFrames * 2; ++i) {
        outputStereo[i] = std::clamp(outputStereo[i], -1.0f, 1.0f);
    }
    return renderedFrames;
}

void AudioEngine::renderSoxrResampledLocked(
        float* outputData,
        int32_t numFrames,
        int channels,
        int streamRate,
        int renderRate,
        bool& reachedEnd,
        int* renderedFrames) {
    if (renderedFrames) *renderedFrames = 0;
    if (!ensureOutputSoxrContextLocked(channels, renderRate, streamRate)) {
        outputSoxrUnavailable = true;
        LOGE("SoX resampler unavailable in current native build, falling back to built-in resampler");
        renderResampledLocked(outputData, numFrames, channels, streamRate, reachedEnd, renderedFrames);
        return;
    }

    // Channel-scope captures are published per decode callback so an attached
    // visualizer sees fresh per-frame data; audio-only exports have no
    // consumer for them, so they keep the larger chunk and skip that overhead.
    const bool needsScopeChunks = offlineRenderMode.load(std::memory_order_relaxed) &&
            channelScopeVisualizerActive.load(std::memory_order_relaxed);
    const int decodeChunkFrames = needsScopeChunks ? 128 : 1024;
    const size_t neededScratchSize = static_cast<size_t>(decodeChunkFrames) * channels;
    if (resampleDecodeScratch.size() < neededScratchSize) {
        resampleDecodeScratch.resize(neededScratchSize);
    }

    int outFrame = 0;
    bool draining = false;

    while (outFrame < numFrames) {
        const int outputCapacity = numFrames - outFrame;
        uint8_t* outData[1] = {
                reinterpret_cast<uint8_t*>(outputData + static_cast<size_t>(outFrame) * channels)
        };

        const int64_t delay = swr_get_delay(outputSoxrContext, renderRate);
        const int64_t bufferedOutput = av_rescale_rnd(delay, streamRate, renderRate, AV_ROUND_DOWN);

        const uint8_t* inData[1] = { nullptr };
        int inCount = 0;
        bool didRead = false;

        // Only read more input if the buffer is insufficient for the requested output.
        if (bufferedOutput < outputCapacity && !draining) {
            int decoded = readFromDecoderLocked(resampleDecodeScratch.data(), decodeChunkFrames, channels, reachedEnd);
            if (decoded > 0) {
                sharedAbsoluteInputPosition += decoded;
                inData[0] = reinterpret_cast<const uint8_t*>(resampleDecodeScratch.data());
                inCount = decoded;
                didRead = true;
            } else if (reachedEnd) {
                draining = true;
            }
        }

        int converted = swr_convert(outputSoxrContext, outData, outputCapacity, inData, inCount);
        if (converted < 0) {
            LOGE("swr_convert failed: %d", converted);
            break;
        }

        outFrame += converted;

        if (converted == 0 && !didRead && !draining) {
            // Estimated buffer was sufficient, but resampler produced no output.
            // Force a read to advance the pipeline.
            int decoded = readFromDecoderLocked(resampleDecodeScratch.data(), decodeChunkFrames, channels, reachedEnd);
            if (decoded > 0) {
                sharedAbsoluteInputPosition += decoded;
                inData[0] = reinterpret_cast<const uint8_t*>(resampleDecodeScratch.data());
                inCount = decoded;
                didRead = true;
                // Retry conversion immediately
                converted = swr_convert(outputSoxrContext, outData, outputCapacity, inData, inCount);
                if (converted > 0) {
                    outFrame += converted;
                }
            } else if (reachedEnd) {
                draining = true;
                // Retry conversion in draining mode
                converted = swr_convert(outputSoxrContext, outData, outputCapacity, nullptr, 0);
                if (converted > 0) {
                    outFrame += converted;
                }
            }
        }

        // Check for completion or stall
        if (outFrame >= numFrames) break;

        if (draining && converted == 0) break; // Drain complete

        // If input was provided but no output produced (filter priming), continue loop.
        // If force-read failed (EOF/error), terminate.
        if (didRead && inCount == 0 && !draining) break;
    }

    if (outFrame < numFrames) {
        memset(
                outputData + (static_cast<size_t>(outFrame) * channels),
                0,
                (numFrames - outFrame) * channels * sizeof(float)
        );
    }
    if (renderedFrames) *renderedFrames = outFrame;
}

void AudioEngine::clearRenderQueue() {
    std::lock_guard<std::mutex> lock(renderQueueMutex);
    renderQueueReadIndex = 0;
    renderQueueWriteIndex = 0;
    renderQueueSampleCount = 0;
    renderTerminalStopPending.store(false);
    clearUacFifo();
}

void AudioEngine::ensureRenderQueueCapacityLocked(size_t minSampleCapacity) {
    minSampleCapacity = std::max<size_t>(minSampleCapacity, 4096u);
    if (renderQueueRing.size() >= minSampleCapacity) {
        return;
    }

    size_t newCapacity = renderQueueRing.empty() ? 4096u : renderQueueRing.size();
    while (newCapacity < minSampleCapacity) {
        newCapacity *= 2u;
    }

    std::vector<float> resizedRing(newCapacity, 0.0f);
    if (renderQueueSampleCount > 0 && !renderQueueRing.empty()) {
        const size_t firstChunk = std::min(
                renderQueueSampleCount,
                renderQueueRing.size() - renderQueueReadIndex
        );
        std::memcpy(
                resizedRing.data(),
                renderQueueRing.data() + renderQueueReadIndex,
                firstChunk * sizeof(float)
        );
        if (renderQueueSampleCount > firstChunk) {
            std::memcpy(
                    resizedRing.data() + firstChunk,
                    renderQueueRing.data(),
                    (renderQueueSampleCount - firstChunk) * sizeof(float)
            );
        }
    }

    renderQueueRing.swap(resizedRing);
    renderQueueReadIndex = 0;
    renderQueueWriteIndex = renderQueueSampleCount % renderQueueRing.size();
}

void AudioEngine::appendRenderQueue(const float* data, int numFrames, int channels) {
    if (!data || numFrames <= 0 || channels <= 0) return;
    std::lock_guard<std::mutex> lock(renderQueueMutex);
    const size_t requestedSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
    if (renderQueueRing.empty()) {
        ensureRenderQueueCapacityLocked(requestedSamples);
    }
    if (renderQueueRing.empty()) {
        return;
    }
    const size_t freeSamples = renderQueueRing.size() - renderQueueSampleCount;
    if (freeSamples == 0u) {
        return;
    }

    const size_t sampleCount = std::min(requestedSamples, freeSamples);
    const size_t firstChunk = std::min(sampleCount, renderQueueRing.size() - renderQueueWriteIndex);
    std::memcpy(
            renderQueueRing.data() + renderQueueWriteIndex,
            data,
            firstChunk * sizeof(float)
    );
    if (sampleCount > firstChunk) {
        std::memcpy(
                renderQueueRing.data(),
                data + firstChunk,
                (sampleCount - firstChunk) * sizeof(float)
        );
    }
    renderQueueWriteIndex = (renderQueueWriteIndex + sampleCount) % renderQueueRing.size();
    renderQueueSampleCount += sampleCount;
}

void AudioEngine::prependRenderQueueSilence(int numFrames, int channels) {
    if (numFrames <= 0 || channels <= 0) return;
    std::lock_guard<std::mutex> lock(renderQueueMutex);
    const size_t silenceSamples = static_cast<size_t>(numFrames) * static_cast<size_t>(channels);
    if (silenceSamples == 0u) return;
    if (renderQueueRing.empty()) {
        ensureRenderQueueCapacityLocked(silenceSamples);
        if (renderQueueRing.empty()) return;
    }
    if (renderQueueRing.size() - renderQueueSampleCount < silenceSamples) {
        ensureRenderQueueCapacityLocked(renderQueueSampleCount + silenceSamples);
        if (renderQueueRing.size() - renderQueueSampleCount < silenceSamples) return;
    }
    // Free space always ends exactly at the read index, so moving it back
    // stays inside free slots; the write index is untouched by construction.
    const size_t ringSize = renderQueueRing.size();
    const size_t back = silenceSamples % ringSize;
    renderQueueReadIndex = (renderQueueReadIndex + ringSize - back) % ringSize;
    const size_t firstPart = std::min(silenceSamples, ringSize - renderQueueReadIndex);
    std::memset(renderQueueRing.data() + renderQueueReadIndex, 0, firstPart * sizeof(float));
    if (silenceSamples > firstPart) {
        std::memset(renderQueueRing.data(), 0, (silenceSamples - firstPart) * sizeof(float));
    }
    renderQueueSampleCount += silenceSamples;
}

int AudioEngine::popRenderQueue(float* outputData, int numFrames, int channels) {
    if (!outputData || numFrames <= 0 || channels <= 0) return 0;
    std::lock_guard<std::mutex> lock(renderQueueMutex);
    const int availableFrames = static_cast<int>(renderQueueSampleCount / static_cast<size_t>(channels));
    const int framesToCopy = std::min(numFrames, availableFrames);
    const size_t samplesToCopy = static_cast<size_t>(framesToCopy) * static_cast<size_t>(channels);
    if (samplesToCopy > 0u) {
        const size_t firstChunk = std::min(samplesToCopy, renderQueueRing.size() - renderQueueReadIndex);
        std::memcpy(
                outputData,
                renderQueueRing.data() + renderQueueReadIndex,
                firstChunk * sizeof(float)
        );
        if (samplesToCopy > firstChunk) {
            std::memcpy(
                outputData + firstChunk,
                renderQueueRing.data(),
                (samplesToCopy - firstChunk) * sizeof(float)
            );
        }
        renderQueueReadIndex = (renderQueueReadIndex + samplesToCopy) % renderQueueRing.size();
        renderQueueSampleCount -= samplesToCopy;
        if (renderQueueSampleCount == 0u) {
            renderQueueReadIndex = 0;
            renderQueueWriteIndex = 0;
        }
    }
    return framesToCopy;
}

int AudioEngine::renderQueueFrames() const {
    std::lock_guard<std::mutex> lock(renderQueueMutex);
    const size_t ch = streamChannelCount > 0 ? static_cast<size_t>(streamChannelCount) : 2u;
    return static_cast<int>(renderQueueSampleCount / ch);
}

void AudioEngine::renderWorkerLoop() {
    pthread_setname_np(pthread_self(), "sp_render");
    // Best effort: keep decoder/render worker responsive under UI/system load.
    promoteThreadForAudio("render-worker", -16);

    std::vector<float> localBuffer;
    localBuffer.resize(1024u * 2u);
    std::vector<float> spatializerTail;

    for (;;) {
        const bool backgroundHeadroomActive = backgroundPlaybackMode.load(std::memory_order_relaxed);
        const int configuredChunkFrames = std::max(256, renderWorkerChunkFrames.load(std::memory_order_relaxed));
        const int baseChunkFrames = backgroundHeadroomActive
                ? std::max(configuredChunkFrames, 1024)
                : configuredChunkFrames;
        const int baseTargetFrames = std::max(
                baseChunkFrames * 2,
                renderWorkerTargetFrames.load(std::memory_order_relaxed) * (backgroundHeadroomActive ? 2 : 1)
        );
        const int64_t nowNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch()
        ).count();
        const int64_t boostUntilNs = renderQueueRecoveryBoostUntilNs.load(std::memory_order_relaxed);
        const bool recoveryBoostActive = nowNs < boostUntilNs;
        const int recoveryTargetMultiplier = backgroundHeadroomActive ? 2 : 4;
        const int targetFrames = recoveryBoostActive
                ? std::max(baseTargetFrames, baseTargetFrames * recoveryTargetMultiplier)
                : baseTargetFrames;
        bool needsFill = false;
        int bufferedFramesBeforeFill = 0;

        // Vis demand bumps queue headroom only; CPU-heavy 1/4-chunk burst
        // stays gated on basic vis (channel scope captures per-sample anyway).
        uint32_t demandFeaturesEarly = 0u;
        const bool visualizationDemand = shouldUpdateVisualization(&demandFeaturesEarly);
        (void)demandFeaturesEarly;
        const int visualizationHeadroom =
                (visualizationDemand && !recoveryBoostActive && !backgroundHeadroomActive)
                ? std::max(baseChunkFrames * 8, 2048) : 0;
        int effectiveTarget = targetFrames + visualizationHeadroom;
        // Rate-scaled ceiling while the scope is watched; recovery may exceed
        // it, but stays within what the delay estimator can span.
        if (visualizationDemand) {
            const int budgetRate = streamSampleRate > 0 ? streamSampleRate : 48000;
            const int steadyCeiling = std::max(
                    kScopeVisibleMaxQueueTargetFrames,
                    (budgetRate * kScopeVisibleMaxQueueBudgetMs) / 1000);
            const int scopeCeiling = recoveryBoostActive
                    ? std::max(steadyCeiling, kScopeVisibleRecoveryMaxQueueFrames)
                    : steadyCeiling;
            effectiveTarget = std::min(effectiveTarget, scopeCeiling);
        } else if (channelScopeVisualizerActive.load(std::memory_order_relaxed)) {
            // Mounted but not pulling. Without a ceiling the recovery boost
            // fills the ring outright and this worker then idles for the whole
            // drain, so the decoder stops being read and the scope's history
            // freezes on an early frame. Keeping the fill small enough that
            // the delay estimate never saturates keeps the history advancing.
            effectiveTarget = std::min(effectiveTarget, kScopeVisibleRecoveryMaxQueueFrames);
        }
        if (spatializerEngine.isRenderingMultichannel() &&
            activeMiniaudioBackend != ma_backend_aaudio) {
            const int queueRate = streamSampleRate > 0 ? streamSampleRate : 48000;
            const int spatializerCeiling = std::max(
                    baseChunkFrames * 2,
                    (queueRate * kSpatializerMaxQueueBudgetMs) / 1000);
            effectiveTarget = std::min(effectiveTarget, spatializerCeiling);
        }
        {
            std::unique_lock<std::mutex> lock(renderQueueMutex);
            renderWorkerCv.wait(lock, [this, effectiveTarget]() {
                if (renderWorkerStop) return true;
                if (!isPlaying.load() || seekInProgress.load()) return false;
                const size_t ch = streamChannelCount > 0 ? static_cast<size_t>(streamChannelCount) : 2u;
                // Never wait for more frames than the ring can hold, or a
                // target past capacity spins this worker decoding dropped
                // chunks all the way to end-of-track.
                const int capacityFrames = static_cast<int>(renderQueueRing.size() / ch);
                const int clampedTarget = effectiveTarget < capacityFrames ? effectiveTarget : capacityFrames;
                const int bufferedFrames = static_cast<int>(renderQueueSampleCount / ch);
                return bufferedFrames < clampedTarget;
            });
            if (renderWorkerStop) {
                break;
            }
            if (!isPlaying.load() || seekInProgress.load()) {
                continue;
            }
            const size_t ch = streamChannelCount > 0 ? static_cast<size_t>(streamChannelCount) : 2u;
            bufferedFramesBeforeFill = static_cast<int>(renderQueueSampleCount / ch);
            const int capacityFrames = static_cast<int>(renderQueueRing.size() / ch);
            if (effectiveTarget > capacityFrames) {
                effectiveTarget = capacityFrames;
            }
            needsFill = bufferedFramesBeforeFill < effectiveTarget;
        }

        if (!needsFill) {
            continue;
        }

        bool reachedEnd = false;
        uint64_t chunkDecoderSerial = 0;
        uint64_t chunkEffectChainGeneration = 0;
        int channels = streamChannelCount > 0 ? streamChannelCount : 2;
        int decodeChannels = channels;
        int chunkFrames = baseChunkFrames;
        const int deficitFrames = std::max(0, effectiveTarget - bufferedFramesBeforeFill);
        if (recoveryBoostActive || backgroundHeadroomActive ||
            bufferedFramesBeforeFill < std::max(baseChunkFrames * 2, effectiveTarget / 3)) {
            const int aggressiveMinimumFrames = backgroundHeadroomActive
                    ? std::max(baseChunkFrames * 2, 2048)
                    : std::max(baseChunkFrames * 4, 1024);
            chunkFrames = std::clamp(
                    std::max(deficitFrames, aggressiveMinimumFrames),
                    baseChunkFrames,
                    backgroundHeadroomActive ? 8192 : 4096
            );
        }
        const int64_t fillStartNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch()
        ).count();
        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            if (!decoder || !isPlaying.load() || seekInProgress.load()) {
                continue;
            }
            chunkDecoderSerial = decoderSerial.load(std::memory_order_relaxed);
            chunkEffectChainGeneration = effectChainGeneration;
            // The decoder emits its own output channel count per frame, while the
            // render queue consumes streamChannelCount. During track switches the
            // two disagree (e.g. 12ch decoder installed before the stream is
            // rebuilt); decode at the decoder's stride and adapt below, or a
            // wider decoder stride overflows the buffer sized for the stream.
            decodeChannels = std::clamp(decoder->getChannelCount(), 1, 16);
            channels = streamChannelCount > 0 ? streamChannelCount : decodeChannels;
            if (channels <= 0) channels = 2;
            localBuffer.resize(static_cast<size_t>(chunkFrames) *
                    static_cast<size_t>(std::max(channels, decodeChannels)));

            const int outputSampleRate = streamSampleRate > 0 ? streamSampleRate : 48000;
            const int64_t decodeStartNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()
            ).count();
            renderResampledLocked(localBuffer.data(), chunkFrames, decodeChannels, outputSampleRate, reachedEnd);
            const int64_t decodeEndNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()
            ).count();
            lastFillDecodeNs.store(decodeEndNs - decodeStartNs, std::memory_order_relaxed);

            const double callbackDeltaSeconds = (outputSampleRate > 0)
                    ? static_cast<double>(chunkFrames) / outputSampleRate
                    : 0.0;
            if (!reachedEnd && callbackDeltaSeconds > 0.0) {
                outputClockSeconds += callbackDeltaSeconds;
            }

            double calculatedPosition = -1.0;
            if (decoderRenderSampleRate > 0) {
                calculatedPosition =
                        sharedAbsoluteInputPositionBaseSeconds +
                        (static_cast<double>(sharedAbsoluteInputPosition) / decoderRenderSampleRate);
                if (calculatedPosition < 0.0) {
                    calculatedPosition = 0.0;
                }
            }
            const AudioDecoder::TimelineMode timelineMode = decoder->getTimelineMode();
            double decoderPosition = -1.0;

            if (timelineMode == AudioDecoder::TimelineMode::Discontinuous) {
                decoderPosition = decoder->getPlaybackPositionSeconds();
                if (!timelineSmootherInitialized) {
                    timelineSmoothedSeconds = (calculatedPosition >= 0.0 && sharedAbsoluteInputPosition > 0)
                            ? calculatedPosition
                            : outputClockSeconds;
                    timelineSmootherInitialized = true;
                }
                double nextPosition = timelineSmoothedSeconds;
                if (!reachedEnd && callbackDeltaSeconds > 0.0) {
                    nextPosition += callbackDeltaSeconds;
                }
                if (decoderPosition >= 0.0) {
                    const bool loopPointRepeatMode = repeatMode.load() == 2;
                    const int repeatModeNow = repeatMode.load();
                    const double backwardJumpSeconds = nextPosition - decoderPosition;
                    const bool restartLikeBackwardJump =
                            !loopPointRepeatMode &&
                            (repeatModeNow == 1 || repeatModeNow == 3) &&
                            backwardJumpSeconds > 1.0 &&
                            decoderPosition < 2.0;
                    if (loopPointRepeatMode && backwardJumpSeconds > 0.5) {
                        // In loop-point mode, backward timeline jumps are expected at wrap.
                        // Snap immediately to avoid visible "step-back" drift in the seek bar.
                        nextPosition = decoderPosition;
                        outputClockSeconds = decoderPosition;
                    } else if (restartLikeBackwardJump) {
                        // Repeat-track/subtune restarts should also snap immediately instead
                        // of easing back from the previous end position.
                        nextPosition = decoderPosition;
                        outputClockSeconds = decoderPosition;
                    } else {
                        const double correction = decoderPosition - nextPosition;
                        nextPosition += std::clamp(correction * 0.12, -0.25, 0.25);
                    }
                } else if (calculatedPosition >= 0.0) {
                    const double correction = calculatedPosition - nextPosition;
                    nextPosition += correction * 0.10;
                }
                const double durationNow = decoder->getDuration();
                if (durationNow > 0.0 && repeatMode.load() != 2) {
                    nextPosition = std::clamp(nextPosition, 0.0, durationNow);
                } else if (nextPosition < 0.0) {
                    nextPosition = 0.0;
                }
                timelineSmoothedSeconds = nextPosition;
                positionSeconds.store(nextPosition);
            } else if (calculatedPosition >= 0.0 && sharedAbsoluteInputPosition > 0) {
                decoderPosition = decoder->getPlaybackPositionSeconds();
                const int repeatModeNow = repeatMode.load();
                const double backwardJumpSeconds = decoderPosition >= 0.0
                        ? calculatedPosition - decoderPosition
                        : 0.0;
                const bool loopPointBackwardJump =
                        repeatModeNow == 2 &&
                        decoderPosition >= 0.0 &&
                        backwardJumpSeconds > 0.5;
                const bool restartBackwardJump =
                        (repeatModeNow == 1 || repeatModeNow == 3) &&
                        decoderPosition >= 0.0 &&
                        backwardJumpSeconds > 1.0 &&
                        decoderPosition < 2.0;
                if (loopPointBackwardJump || restartBackwardJump) {
                    positionSeconds.store(decoderPosition);
                    sharedAbsoluteInputPositionBaseSeconds =
                            decoderPosition -
                            (static_cast<double>(sharedAbsoluteInputPosition) / decoderRenderSampleRate);
                    outputClockSeconds = decoderPosition;
                    timelineSmoothedSeconds = decoderPosition;
                    timelineSmootherInitialized = false;
                    pendingBackwardTimelineTargetSeconds = -1.0;
                    pendingBackwardTimelineConfirmations = 0;
                } else {
                    positionSeconds.store(calculatedPosition);
                }
            } else if (!reachedEnd && callbackDeltaSeconds > 0.0) {
                decoderPosition = decoder->getPlaybackPositionSeconds();
                if (decoderPosition >= 0.0) {
                    positionSeconds.store(decoderPosition);
                } else {
                    positionSeconds.fetch_add(callbackDeltaSeconds);
                }
            }

            const auto bedLayout = resolveDecoderOutputBedLayoutLocked(decodeChannels);
            const double gainTimelinePosition = positionSeconds.load();
            const float endFadeGain = computeEndFadeGainLocked(gainTimelinePosition);
            applyGain(localBuffer.data(), chunkFrames, decodeChannels, endFadeGain);
            effectChain.processInputStage(localBuffer.data(), chunkFrames, decodeChannels);
            spatializerEngine.processOrDownmix(
                    localBuffer.data(),
                    localBuffer.data(),
                    chunkFrames,
                    decodeChannels,
                    bedLayout,
                    channels,
                    outputSampleRate
            );
            applyMasterChannelRouting(localBuffer.data(), chunkFrames, channels);
            effectChain.processNodesAndMasterStage(
                    localBuffer.data(),
                    chunkFrames,
                    channels,
                    outputSampleRate,
                    decodeChannels != 2
            );
            applyOutputLimiter(localBuffer.data(), chunkFrames, channels);
            applyLookaheadClipper(localBuffer.data(), chunkFrames, channels, outputSampleRate);

            if (reachedEnd && channels == 2) {
                // Render the convolution tail that is still pending in the spatializer.
                spatializerTail.assign(
                        static_cast<size_t>(siliconplayer::spatial::SpatializerEngine::kBlockSize) * 2,
                        0.0f
                );
                const int flushed = spatializerEngine.flush(
                        spatializerTail.data(),
                        siliconplayer::spatial::SpatializerEngine::kBlockSize
                );
                spatializerTail.resize(static_cast<size_t>(std::max(0, flushed)) * 2);
            }

            const int mode = repeatMode.load();
            if (reachedEnd && mode != 1 && mode != 3) {
                const double durationAtEnd = decoder->getDuration();
                if (durationAtEnd > 0.0) {
                    positionSeconds.store(durationAtEnd);
                }
                if (mode == 0) {
                    naturalEndPending.store(true);
                }
                isPlaying.store(false);
                renderTerminalStopPending.store(true);
            }
        }

        bool chunkSuperseded = false;
        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            chunkSuperseded =
                    chunkDecoderSerial != decoderSerial.load(std::memory_order_relaxed) ||
                    chunkEffectChainGeneration != effectChainGeneration ||
                    seekInProgress.load() ||
                    (!isPlaying.load() && !renderTerminalStopPending.load());
            if (!chunkSuperseded) {
                appendRenderQueue(localBuffer.data(), chunkFrames, channels);
                if (!spatializerTail.empty()) {
                    appendRenderQueue(
                            spatializerTail.data(),
                            static_cast<int>(spatializerTail.size() / 2),
                            2
                    );
                    spatializerTail.clear();
                }
            }
        }
        if (chunkSuperseded) {
            // Decoder swapped or transport invalidated mid-render; drop both
            // the stale frames and any tail rendered alongside them.
            spatializerTail.clear();
            renderWorkerCv.notify_one();
            continue;
        }

        {
            const int64_t fillEndNs = std::chrono::duration_cast<std::chrono::nanoseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()
            ).count();
            const int64_t fillMs = (fillEndNs - fillStartNs) / 1000000L;
            if (fillMs > 30) {
                const int64_t decodeMs = lastFillDecodeNs.load(std::memory_order_relaxed) / 1000000L;
                LOGD(
                        "Render fill slow: %lld ms (decode=%lld) deficit=%d chunk=%d target=%d buffered=%d ch=%d",
                        static_cast<long long>(fillMs),
                        static_cast<long long>(decodeMs),
                        deficitFrames,
                        chunkFrames,
                        effectiveTarget,
                        renderQueueFrames(),
                        channels
                );
            }
        }

        if (!isPlaying.load() && renderTerminalStopPending.load()) {
            renderWorkerCv.notify_all();
            continue;
        }
    }
}
