#include "AudioEngine.h"
#include "decoders/DecoderRegistry.h"

#define SP_LOG_MODULE "AudioEngine"
#include "SiliconLog.h"
#include <algorithm>
#include <chrono>
#include <cerrno>
#include <thread>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <unistd.h>

namespace {
    // Destroys a decoder off the caller: teardown can wedge on emulator
    // state (a UADE instance fed foreign content), and the UI must never
    // wait on it. The decoder is already detached from the engine (moved
    // out under decoderMutex), so only its own thread touches it here.
    void destroyDecoderInBackground(std::unique_ptr<AudioDecoder> doomed) {
        if (!doomed) return;
        std::thread([owned = std::move(doomed)]() mutable {
            pthread_setname_np(pthread_self(), "sp_decoder_close");
            owned->close();
            owned.reset();
        }).detach();
    }
    constexpr int kStartupPrefillDeadlineMs = 220;
    constexpr int kStartupPrefillPollIntervalMs = 2;
    // A fresh stream must not present its first non-zero sample at full scale:
    // the prepended preroll ends at an arbitrary phase, and the step into the
    // signal clicks. Short enough to leave the track's own attack intact.
    constexpr int kStreamStartFadeMs = 20;
    constexpr float kStreamStartFadeDb = 6.0f;

    pid_t currentThreadId() {
#ifdef SYS_gettid
        return static_cast<pid_t>(syscall(SYS_gettid));
#else
        return getpid();
#endif
    }

    void promoteThreadForAudio(const char* role, int targetNice) {
        const pid_t tid = currentThreadId();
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
}

bool AudioEngine::start() {
    if (decoderOpenCount.load(std::memory_order_acquire) > 0 &&
        installedLoadGeneration.load(std::memory_order_relaxed) != loadGeneration.load(std::memory_order_relaxed)) {
        // Play pressed while the live decoder is still inbound: start when
        // it lands. A stuck abandoned probe with a newer decoder already
        // installed falls through and starts now instead of deferring
        // behind a thread that may never return.
        startRequestedDuringLoad.store(true, std::memory_order_relaxed);
        return true;
    }
    std::unique_lock<std::mutex> lifecycleLock(lifecycleMutex, std::try_to_lock);
    if (!lifecycleLock.owns_lock()) {
        if (decoderOpenCount.load(std::memory_order_acquire) > 0) {
            startRequestedDuringLoad.store(true, std::memory_order_relaxed);
            return true;
        }
        lifecycleLock = std::unique_lock<std::mutex>(lifecycleMutex);
    }
    {
        std::lock_guard<std::mutex> lock(decoderMutex);
        if (!decoder) {
            // Nothing is loaded (a failed open already tore the stream down,
            // or nothing was ever opened): starting the device would only feed
            // silence and log render-queue underruns indefinitely.
            return false;
        }
    }
    recoverStreamIfNeededLocked();

    bool streamFreshlyCreatedForStart = false;

    if (refreshPausedStreamOnNextStart.exchange(false, std::memory_order_relaxed) &&
        outputStreamReady.load(std::memory_order_relaxed) &&
        !streamNeedsRebuild.load(std::memory_order_relaxed)) {
        // Reopen the paused output stream so route/sample-rate changes that
        // happened while idle are applied before the first resumed callback.
        closeStream();
        createStream();
    }

    if (!outputStreamReady.load(std::memory_order_relaxed) || streamNeedsRebuild.load()) {
        closeStream();
        createStream();
        streamNeedsRebuild.store(false);
        // Fresh device just created below; the disconnected check underneath
        // would otherwise destroy and recreate it a second time per switch.
        streamFreshlyCreatedForStart = true;
    }
    if (outputStreamReady.load(std::memory_order_relaxed)) {
        if (!streamFreshlyCreatedForStart && isStreamDisconnectedOrClosed()) {
            closeStream();
            createStream();
        }
        bool needChannelReopen = false;
        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            if (decoder) {
                const int desiredChannels = resolveOutputStreamChannelsForTrackLocked();
                if (streamChannelCount != desiredChannels) {
                    needChannelReopen = true;
                }
            }
        }
        if (needChannelReopen) {
            closeStream();
            createStream();
        }

        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            if (decoder) {
                const int desiredRate = resolveOutputSampleRateForCore(decoder->getName());
                const int desiredDecodeChannels = resolveDecoderOutputChannelsForTrackLocked();
                decoder->setOutputSampleRate(desiredRate);
                decoder->setOutputChannelCount(desiredDecodeChannels);
                decoderRenderSampleRate = decoder->getRenderSampleRate();
                resetResamplerStateLocked();
                metadataCacheDirty.store(true, std::memory_order_release);
                const double durationNow = decoder->getDuration();
                const bool loopPointRepeatMode = repeatMode.load() == 2;
                if (durationNow > 0.0 &&
                    !loopPointRepeatMode &&
                    positionSeconds.load() >= (durationNow - 0.01)) {
                    decoder->seek(0.0);
                    positionSeconds.store(0.0);
                    resetResamplerStateLocked();
                    sharedAbsoluteInputPositionBaseSeconds = 0.0;
                }
            }
            outputLimiterGain = 1.0f;
            pauseResumeFadeTotalFrames = 0;
            pauseResumeFadeProcessedFrames = 0;
            pauseResumeFadeFromGain = 1.0f;
            pauseResumeFadeToGain = 1.0f;
            pauseResumeFadeOutStopPending = false;
        }

        if (isPlaying.load(std::memory_order_relaxed) && !isStreamDisconnectedOrClosed()) {
            // Track switch under a live stream: the device never stopped and
            // the queue already holds (or is filling with) the new track's
            // head. Clearing and prefilling here would discard rendered frames
            // the decoder already consumed and stall the running callbacks
            // into underruns, truncating the song start.
            renderWorkerCv.notify_all();
            return true;
        }

        // Prime render queue before starting callback-driven playback.
        // This avoids audible startup gaps for decoders that need a short warmup
        // (notably SID cores) and reduces first-second underruns.
        primeRenderQueueForStreamStart();

        if (!requestStreamStart()) {
            closeStream();
            createStream();
            if (!outputStreamReady.load(std::memory_order_relaxed)) {
                isPlaying = false;
                playbackStreamStarted.store(false, std::memory_order_release);
                return false;
            }
            if (!requestStreamStart()) {
                isPlaying = false;
                playbackStreamStarted.store(false, std::memory_order_release);
                return false;
            }
        }
        streamStartupPrerollPending = false;
        playbackStreamStarted.store(true, std::memory_order_release);
        lastAudibleStreamStartNs.store(
                std::chrono::duration_cast<std::chrono::nanoseconds>(
                        std::chrono::steady_clock::now().time_since_epoch()).count(),
                std::memory_order_relaxed);
        renderWorkerCv.notify_all();
        return true;
    }
    return false;
}

// Every path that hands the queue to a (re)starting output stream comes
// through here: the backend pulls a burst before pacing settles, so the queue
// must already cover it or the first callbacks underrun. Must run with the
// caller holding lifecycleMutex.
void AudioEngine::primeRenderQueueForStreamStart() {
    playbackStreamStarted.store(false, std::memory_order_release);
    // No clearRenderQueue: post-setUrl the queue already holds the new
    // track's fresh head, and every stale case clears at its own source.
    isPlaying = true;
    naturalEndPending.store(false);
    clearTransportStallState();
    if (!pendingResumeFadeOnStart.load(std::memory_order_relaxed)) {
        pendingResumeFadeDurationMs.store(kStreamStartFadeMs, std::memory_order_relaxed);
        pendingResumeFadeAttenuationDb.store(kStreamStartFadeDb, std::memory_order_relaxed);
        pendingResumeFadeOnStart.store(true, std::memory_order_relaxed);
    }
    const int startupChunkFrames = std::max(256, renderWorkerChunkFrames.load(std::memory_order_relaxed));
    const int burstFrames = getStreamBurstFrames();
    const int burstPeriods = getStreamBurstPeriods();
    // Cover the startup burst: the framework pulls a full device buffer
    // as fast as callbacks return before real-time pacing settles.
    // Anything short of that opens an audible hole ~200 ms in.
    const int burstCoverFrames =
            (burstFrames > 0 && burstPeriods > 0) ? burstFrames * burstPeriods : 0;
    const int startupBaseTargetFrames = std::max({
            startupChunkFrames * 2,
            std::min(renderWorkerTargetFrames.load(std::memory_order_relaxed), 4096),
            burstCoverFrames
    });
    int startupPrerollFrames = 0;
    if (streamStartupPrerollPending && !isBitPerfectModeEnabled()) {
        const int prerollFrames = burstFrames > 0 ? burstFrames : startupChunkFrames;
        startupPrerollFrames = std::clamp(prerollFrames, 128, 2048);
        const size_t ch = streamChannelCount > 0 ? static_cast<size_t>(streamChannelCount) : 2u;
        // Prepend, never append: queued frames are the song head and the
        // silence must absorb the backend wake-up cut ahead of them.
        prependRenderQueueSilence(startupPrerollFrames, static_cast<int>(ch));
        LOGD("Applying one-time startup preroll: %d frames (ch=%zu)", startupPrerollFrames, ch);
    }
    const int startupTargetFrames = startupBaseTargetFrames + startupPrerollFrames;
    // Let the worker overfill past its steady/scope-capped targets, or
    // the prefill below stalls to the deadline without covering the burst.
    renderQueueRecoveryBoostUntilNs.store(
            std::chrono::duration_cast<std::chrono::nanoseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()).count() + 2500000000LL,
            std::memory_order_relaxed);
    renderWorkerCv.notify_one();
    const auto prefillDeadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(kStartupPrefillDeadlineMs);
    while (renderQueueFrames() < startupTargetFrames &&
           std::chrono::steady_clock::now() < prefillDeadline) {
        std::this_thread::sleep_for(std::chrono::milliseconds(kStartupPrefillPollIntervalMs));
        renderWorkerCv.notify_one();
    }
    LOGD("Track start prefill: queued=%d target=%d preroll=%d hitDeadline=%d",
         renderQueueFrames(), startupTargetFrames, startupPrerollFrames,
         renderQueueFrames() < startupTargetFrames ? 1 : 0);
    if (renderQueueFrames() >= startupTargetFrames) {
        // The cushion the burst needs is already queued, so drop the 4x
        // multiplier now instead of overfilling for the rest of its window:
        // a deep queue saturates the channel scope's delay estimate, which
        // then pins the rendered window until the queue drains back.
        renderQueueRecoveryBoostUntilNs.store(0, std::memory_order_relaxed);
    }
}

void AudioEngine::setFastTrackSwitchStartupHint(bool enabled) {
    fastTrackSwitchStartupHint.store(enabled, std::memory_order_relaxed);
}

void AudioEngine::setOutputShadowMuted(bool muted) {
    outputShadowMuted.store(muted, std::memory_order_relaxed);
}

void AudioEngine::setChannelScopeVisualizerActive(bool active) {
    const bool previous = channelScopeVisualizerActive.exchange(active, std::memory_order_relaxed);
    if (previous != active) {
        LOGD("Channel scope visualizer %s", active ? "mounted" : "unmounted");
    }
}

void AudioEngine::silenceForAbortDuringLoad() {
    playbackStreamStarted.store(false, std::memory_order_release);
    pendingPauseFadeRequest.store(false, std::memory_order_relaxed);
    pendingResumeFadeOnStart.store(false, std::memory_order_relaxed);
    refreshPausedStreamOnNextStart.store(true, std::memory_order_relaxed);
    isPlaying.store(false);
    naturalEndPending.store(false);
    clearRenderQueue();
    renderWorkerCv.notify_all();
    {
        std::lock_guard<std::mutex> lock(seekWorkerMutex);
        seekAbortRequested.store(true);
        seekRequestPending = false;
    }
    seekWorkerCv.notify_one();
}

void AudioEngine::stop() {
    if (decoderOpenCount.load(std::memory_order_acquire) > 0) {
        // A decoder open is in flight: flag it for teardown when it lands.
        // Probes never hold lifecycleMutex anymore, so the lock below stays
        // brief; a stuck open parks only its own loader thread.
        abortLoadGeneration.store(
                loadGeneration.load(std::memory_order_relaxed),
                std::memory_order_relaxed);
        startRequestedDuringLoad.store(false, std::memory_order_relaxed);
        {
            std::lock_guard<std::mutex> abortLock(openAbortMutex);
            openAbortFlag.store(true, std::memory_order_relaxed);
        }
        silenceForAbortDuringLoad();
    }
    std::unique_lock<std::mutex> lifecycleLock(lifecycleMutex, std::try_to_lock);
    if (!lifecycleLock.owns_lock()) {
        lifecycleLock = std::unique_lock<std::mutex>(lifecycleMutex);
    }
    playbackStreamStarted.store(false, std::memory_order_release);
    pendingPauseFadeRequest.store(false, std::memory_order_relaxed);
    pendingResumeFadeOnStart.store(false, std::memory_order_relaxed);
    refreshPausedStreamOnNextStart.store(true, std::memory_order_relaxed);
    clearTransportStallState();
    const bool wasSeeking = seekInProgress.load();
    if (wasSeeking) {
        decoderSerial.fetch_add(1);
        {
            std::lock_guard<std::mutex> lock(seekWorkerMutex);
            seekAbortRequested.store(true);
            seekRequestPending = false;
        }
        stopStreamAfterSeek.store(true);
        seekWorkerCv.notify_one();
        isPlaying.store(false);
        naturalEndPending.store(false);
        clearRenderQueue();
        renderWorkerCv.notify_all();
        return;
    }

    if (outputStreamReady.load(std::memory_order_relaxed)) {
        resumeAfterRebuild.store(false);
        requestStreamStop();
        isPlaying = false;
        naturalEndPending.store(false);
        // Invalidate an in-flight render before a rapid stop/start can make it
        // eligible to append again; the worker also rejects stopped chunks.
        decoderSerial.fetch_add(1);
        clearRenderQueue();
        renderWorkerCv.notify_all();
    }
}

bool AudioEngine::startWithPauseResumeFade(int durationMs, float attenuationDb) {
    if (isPlaying.load()) {
        return true;
    }
    pendingResumeFadeDurationMs.store(durationMs, std::memory_order_relaxed);
    pendingResumeFadeAttenuationDb.store(attenuationDb, std::memory_order_relaxed);
    pendingResumeFadeOnStart.store(true, std::memory_order_relaxed);
    return start();
}

void AudioEngine::stopWithPauseResumeFade(int durationMs, float attenuationDb) {
    if (!isPlaying.load() || seekInProgress.load()) {
        stop();
        return;
    }
    refreshPausedStreamOnNextStart.store(true, std::memory_order_relaxed);
    pendingPauseFadeDurationMs.store(durationMs, std::memory_order_relaxed);
    pendingPauseFadeAttenuationDb.store(attenuationDb, std::memory_order_relaxed);
    pendingPauseFadeRequest.store(true, std::memory_order_relaxed);
    renderWorkerCv.notify_all();
}

void AudioEngine::setOfflineRenderMode(bool enabled) {
    offlineRenderMode.store(enabled, std::memory_order_relaxed);
    std::lock_guard<std::mutex> lock(decoderMutex);
    // ChannelScopeSharedState.cpp compiles into every decoder plugin, so the
    // gate lives on the state instance instead of a cross-.so static.
    if (decoder) {
        if (const auto state = decoder->getChannelScopeSharedState()) {
            state->setCaptureGateBypass(enabled);
        }
    }
}

void AudioEngine::releaseCurrentDecoder() {
    if (decoderOpenCount.load(std::memory_order_acquire) > 0) {
        // An open is in flight: flag it so it discards instead of
        // installing, then run the normal teardown below.
        abortLoadGeneration.store(
                loadGeneration.load(std::memory_order_relaxed),
                std::memory_order_relaxed);
        startRequestedDuringLoad.store(false, std::memory_order_relaxed);
        {
            std::lock_guard<std::mutex> abortLock(openAbortMutex);
            openAbortFlag.store(true, std::memory_order_relaxed);
        }
        silenceForAbortDuringLoad();
    }
    std::lock_guard<std::mutex> lifecycleLock(lifecycleMutex);
    if (seekInProgress.load()) {
        decoderSerial.fetch_add(1);
        {
            std::lock_guard<std::mutex> lock(seekWorkerMutex);
            seekAbortRequested.store(true);
            seekRequestPending = false;
        }
        {
            std::lock_guard<std::mutex> abortLock(openAbortMutex);
            openAbortFlag.store(true, std::memory_order_relaxed);
        }
        stopStreamAfterSeek.store(true);
        seekWorkerCv.notify_one();
        while (seekInProgress.load()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
        }
    }

    if (outputStreamReady.load(std::memory_order_relaxed)) {
        resumeAfterRebuild.store(false);
        requestStreamStop();
    }
    isPlaying.store(false);
    naturalEndPending.store(false);
    clearTransportStallState();
    clearRenderQueue();
    renderWorkerCv.notify_all();

    std::lock_guard<std::mutex> lock(decoderMutex);
    resetScopeStateCacheLocked();
    if (decoder) {
        decoder->setOpenAbortFlag(nullptr);
    }
    destroyDecoderInBackground(std::move(decoder));
    refreshMetadataCacheLocked();
    clearDecoderInfoCaches();
    cachedDurationSeconds.store(0.0);
    resetResamplerStateLocked();
    effectChain.reset();
    outputLimiterGain = 1.0f;
    decoderRenderSampleRate = streamSampleRate;
    positionSeconds.store(0.0);
    sharedAbsoluteInputPositionBaseSeconds = 0.0;
    outputClockSeconds = 0.0;
    timelineSmoothedSeconds = 0.0;
    timelineSmootherInitialized = false;
}

bool AudioEngine::isEnginePlaying() const {
    return isPlaying.load();
}

// Tears down the output stream after a decoder failure. The caller must hold
// lifecycleMutex. Mirrors the teardown in stop()/releaseCurrentDecoder() so a
// failed open never leaves the device running with nothing to feed it.
void AudioEngine::stopOutputStreamLocked() {
    if (outputStreamReady.load(std::memory_order_relaxed)) {
        resumeAfterRebuild.store(false);
        requestStreamStop();
    }
    isPlaying.store(false);
    naturalEndPending.store(false);
    clearRenderQueue();
    renderWorkerCv.notify_all();
}

void AudioEngine::setUrl(const char* url, const char* forcedDecoder) {
    const uint64_t myGeneration = loadGeneration.fetch_add(1, std::memory_order_relaxed) + 1;
    clearTransportStallState();
    clearDecoderFallbackEvent();
    clearDecoderNoticeEvent();
    decoderOpenCount.fetch_add(1, std::memory_order_release);
    {
        std::lock_guard<std::mutex> abortLock(openAbortMutex);
        openAbortFlag.store(true, std::memory_order_relaxed);
    }
    std::unique_lock<std::mutex> lifecycleLock(lifecycleMutex);
    LOGD("URL set to: %s", url);
    std::string previousDecoderName;

    // Ensure background seek work is fully quiesced before replacing decoder.
    // This prevents worker-thread reads from racing decoder teardown.
    if (seekInProgress.load()) {
        {
            std::lock_guard<std::mutex> lock(seekWorkerMutex);
            seekAbortRequested.store(true);
            seekRequestPending = false;
        }
        seekWorkerCv.notify_one();
        while (seekInProgress.load()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(1));
        }
    }

    // Bump the serial and drop the queued audio under decoderMutex, the same
    // lock the render worker appends under: otherwise a chunk that started on
    // the old decoder can append its frames after the clear, and the previous
    // song plays into the new one.
    {
        std::lock_guard<std::mutex> lock(decoderMutex);
        decoderSerial.fetch_add(1);
        clearRenderQueue();

        // Drop any previously loaded decoder first. If opening the new source
        // fails, playback should not continue from stale decoder state.
        if (decoder) {
            previousDecoderName = decoder->getName();
        }
        resetScopeStateCacheLocked();
        if (decoder) {
            decoder->setOpenAbortFlag(nullptr);
        }
        destroyDecoderInBackground(std::move(decoder));
        refreshMetadataCacheLocked();
        clearDecoderInfoCaches();
        cachedDurationSeconds.store(0.0);
        resetResamplerStateLocked();
        effectChain.reset();
        outputLimiterGain = 1.0f;
        decoderRenderSampleRate = streamSampleRate;
        positionSeconds.store(0.0);
        sharedAbsoluteInputPositionBaseSeconds = 0.0;
        outputClockSeconds = 0.0;
        timelineSmoothedSeconds = 0.0;
        timelineSmootherInitialized = false;
        naturalEndPending.store(false);
    }
    {
        std::lock_guard<std::mutex> lock(seekWorkerMutex);
        seekAbortRequested.store(false);
        seekRequestPending = false;
        seekInProgress.store(false);
        stopStreamAfterSeek.store(false);
    }

    std::unique_ptr<AudioDecoder> newDecoder;
    std::string failedDecoderName;
    if (forcedDecoder && forcedDecoder[0] != '\0' &&
        DecoderRegistry::getInstance().isDecoderEnabled(forcedDecoder)) {
        newDecoder = DecoderRegistry::getInstance().createDecoderByName(forcedDecoder);
        if (!newDecoder) {
            failedDecoderName = forcedDecoder;
        }
    } else if (forcedDecoder && forcedDecoder[0] != '\0') {
        failedDecoderName = forcedDecoder;
    }
    if (!newDecoder) {
        newDecoder = DecoderRegistry::getInstance().createDecoder(url, &failedDecoderName);
    }
    if (newDecoder) {
        const std::string newDecoderName = newDecoder->getName();
        fastTrackSwitchStartupHint.store(false, std::memory_order_relaxed);

        const int targetRate = resolveOutputSampleRateForCore(newDecoder->getName());
        std::unordered_map<std::string, std::string> optionsForDecoder;
        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            const auto optionsIt = coreOptions.find(newDecoder->getName());
            if (optionsIt != coreOptions.end()) {
                optionsForDecoder = optionsIt->second;
            }
        }

        newDecoder->setOutputSampleRate(targetRate);
        if (!optionsForDecoder.empty()) {
            for (const auto& [name, value] : optionsForDecoder) {
                newDecoder->setOption(name.c_str(), value.c_str());
            }
        }
        {
            std::lock_guard<std::mutex> abortLock(openAbortMutex);
            if (abortLoadGeneration.load(std::memory_order_relaxed) >= myGeneration) {
                // Stop landed while queued on the mutex: never start an open
                // the post-open check would only discard. Clearing the flag
                // below would wipe the stop's abort stamp and grind out the
                // full network timeout before the queued stop can finish.
                startRequestedDuringLoad.store(false, std::memory_order_relaxed);
                if (loadGeneration.load(std::memory_order_relaxed) == myGeneration) {
                    stopOutputStreamLocked();
                }
                destroyDecoderInBackground(std::move(newDecoder));
                decoderOpenCount.fetch_sub(1, std::memory_order_release);
                return;
            }
            openAbortFlag.store(false, std::memory_order_relaxed);
            newDecoder->setOpenAbortFlag(&openAbortFlag);
        }
        // The abort flag stays armed for the decoder's lifetime: reads
        // (e.g. the seek-skip loop on a stalled stream) consult the same
        // interrupt callback. Unregistered when the decoder is torn down.
        // Probes can grind without bound (foreign content in UADE, dead
        // network reads): never hold lifecycleMutex across one. A stuck
        // open parks only its own loader thread; stop, release, start and
        // newer loads proceed, and this generation discards if it returns.
        lifecycleLock.unlock();
        const bool opened = newDecoder->open(url);
        lifecycleLock.lock();
        // Only the newest generation may tear the stream down or install:
        // an older one landing late must only drop its own decoder.
        const bool superseded = loadGeneration.load(std::memory_order_relaxed) != myGeneration;
        const bool abortStamped = abortLoadGeneration.load(std::memory_order_relaxed) >= myGeneration;
        if (!opened) {
            LOGE("Failed to open file: %s", url);
            startRequestedDuringLoad.store(false, std::memory_order_relaxed);
            if (!superseded) {
                stopOutputStreamLocked();
            }
            destroyDecoderInBackground(std::move(newDecoder));
            decoderOpenCount.fetch_sub(1, std::memory_order_release);
            return;
        }
        if (abortStamped || superseded) {
            // Stopped, released, or replaced while the open was stalled:
            // drop the fresh decoder instead of installing it.
            startRequestedDuringLoad.store(false, std::memory_order_relaxed);
            destroyDecoderInBackground(std::move(newDecoder));
            if (!superseded) {
                stopOutputStreamLocked();
            }
            decoderOpenCount.fetch_sub(1, std::memory_order_release);
            return;
        }
        installedLoadGeneration.store(myGeneration, std::memory_order_relaxed);
        std::lock_guard<std::mutex> lock(decoderMutex);
        decoderRenderSampleRate = newDecoder->getRenderSampleRate();
        newDecoder->setRepeatMode(repeatMode.load());
        decoder = std::move(newDecoder);
        if (!failedDecoderName.empty() && failedDecoderName != newDecoderName) {
            noteDecoderFallback(failedDecoderName, newDecoderName);
        }
        ++decoderInstallGeneration;
        if (offlineRenderMode.load(std::memory_order_relaxed)) {
            if (const auto state = decoder->getChannelScopeSharedState()) {
                state->setCaptureGateBypass(true);
            }
        }
        const int desiredDecodeChannels = resolveDecoderOutputChannelsForTrackLocked();
        decoder->setOutputChannelCount(desiredDecodeChannels);
        // Re-read under the lock: a setCoreOption landing mid-open targets this
        // instance, and the pre-open snapshot no longer holds it.
        const auto optionsIt = coreOptions.find(decoder->getName());
        if (optionsIt != coreOptions.end()) {
            for (const auto& [name, value] : optionsIt->second) {
                decoder->setOption(name.c_str(), value.c_str());
            }
        }
        if (const std::string notice = decoder->takeStartupNotice(); !notice.empty()) {
            noteDecoderNotice(notice, decoder->getName());
        }
        cachedDurationSeconds.store(decoder->getDuration());
        refreshMetadataCacheLocked();
        clearDecoderInfoCaches();
        resetResamplerStateLocked();
        positionSeconds.store(0.0);
        sharedAbsoluteInputPositionBaseSeconds = 0.0;
        outputClockSeconds = 0.0;
        timelineSmoothedSeconds = 0.0;
        timelineSmootherInitialized = false;
        naturalEndPending.store(false);
        renderWorkerCv.notify_one();
    } else {
        fastTrackSwitchStartupHint.store(false, std::memory_order_relaxed);
        LOGE("Failed to create decoder for file: %s", url);
        if (loadGeneration.load(std::memory_order_relaxed) == myGeneration) {
            stopOutputStreamLocked();
        }
    }
    const bool shouldStart = startRequestedDuringLoad.exchange(false, std::memory_order_relaxed);
    const bool loadAborted = abortLoadGeneration.load(std::memory_order_relaxed) >= myGeneration;
    if (loadAborted && loadGeneration.load(std::memory_order_relaxed) == myGeneration) {
        // Stop/release landed after the install: run its deferred teardown,
        // unless a newer generation owns the engine now.
        stopOutputStreamLocked();
    }
    decoderOpenCount.fetch_sub(1, std::memory_order_release);
    lifecycleLock.unlock();
    if (shouldStart && !loadAborted) {
        // Play was pressed while this open held the mutex.
        start();
    }
}

void AudioEngine::restart() {
    stop();
    start();
}

double AudioEngine::getDurationSeconds() {
    const_cast<AudioEngine*>(this)->recoverStreamIfNeeded();
    if (seekInProgress.load()) {
        return cachedDurationSeconds.load();
    }
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        // Avoid blocking real-time audio callback. Return last known value.
        return cachedDurationSeconds.load();
    }
    if (!decoder) {
        return 0.0;
    }
    const double duration = decoder->getDuration();
    cachedDurationSeconds.store(duration);
    return duration;
}

double AudioEngine::getPositionSeconds() {
    recoverStreamIfNeeded();
    return positionSeconds.load();
}

bool AudioEngine::isSeekInProgress() const {
    return seekInProgress.load();
}

void AudioEngine::seekToSeconds(double seconds) {
    const double normalizedTarget = std::max(0.0, seconds);

    // Block new fills before clearing. Chunks already rendering are rejected
    // by both the serial check and seekInProgress at append time, so no stale
    // audio can be queued after the clear.
    {
        std::lock_guard<std::mutex> lock(seekWorkerMutex);
        seekAbortRequested.store(true);
        seekRequestPending = false;
        seekInProgress.store(true);
    }
    const uint64_t targetDecoderSerial = decoderSerial.fetch_add(1) + 1;
    seekWorkerCv.notify_one();
    renderWorkerCv.notify_one();
    clearRenderQueue();

    positionSeconds.store(normalizedTarget);
    naturalEndPending.store(false);
    clearTransportStallState();
    {
        std::lock_guard<std::mutex> lock(seekWorkerMutex);
        seekAbortRequested.store(false);
        seekRequestSeconds = normalizedTarget;
        seekRequestDecoderSerial = targetDecoderSerial;
        seekRequestPending = true;
    }
    seekWorkerCv.notify_one();
    renderWorkerCv.notify_one();
}

double AudioEngine::runAsyncSeekLocked(double targetSeconds) {
    if (!decoder) {
        return 0.0;
    }

    const int capabilities = decoder->getPlaybackCapabilities();
    if ((capabilities & AudioDecoder::PLAYBACK_CAP_SEEK) == 0) {
        const double position = decoder->getPlaybackPositionSeconds();
        return position >= 0.0 ? position : 0.0;
    }
    const double clampedTarget = std::max(0.0, targetSeconds);

    // Prefer direct/random-access seek when a decoder can do it reliably.
    // We still execute it on the async seek worker to keep UI interactions non-blocking.
    if ((capabilities & (AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK |
            AudioDecoder::PLAYBACK_CAP_ASYNC_DIRECT_SEEK)) != 0) {
        decoder->seek(clampedTarget);
        const double decoderPosition = decoder->getPlaybackPositionSeconds();
        return decoderPosition >= 0.0 ? decoderPosition : clampedTarget;
    }

    decoder->seek(0.0);
    const int channels = std::max(1, decoder->getChannelCount());
    int decoderRate = decoderRenderSampleRate > 0 ? decoderRenderSampleRate : decoder->getRenderSampleRate();
    if (decoderRate <= 0) {
        decoderRate = 48000;
    }

    const int64_t targetFrames = static_cast<int64_t>(std::llround(clampedTarget * decoderRate));
    int64_t skippedFrames = 0;
    constexpr int kAsyncSeekChunkFrames = 4096;

    while (skippedFrames < targetFrames) {
        {
            std::lock_guard<std::mutex> seekLock(seekWorkerMutex);
            if (seekRequestPending || seekWorkerStop || seekAbortRequested.load()) {
                break;
            }
        }
        const int framesToRead = static_cast<int>(std::min<int64_t>(kAsyncSeekChunkFrames, targetFrames - skippedFrames));
        const size_t neededSamples = static_cast<size_t>(framesToRead) * channels;
        if (asyncSeekDiscardBuffer.size() < neededSamples) {
            asyncSeekDiscardBuffer.resize(neededSamples);
        }
        const int framesRead = decoder->read(asyncSeekDiscardBuffer.data(), framesToRead);
        if (framesRead <= 0) {
            break;
        }
        skippedFrames += framesRead;
    }

    const double decoderPosition = decoder->getPlaybackPositionSeconds();
    if (decoderPosition >= 0.0) {
        return decoderPosition;
    }
    return static_cast<double>(skippedFrames) / static_cast<double>(decoderRate);
}

void AudioEngine::seekWorkerLoop() {
    pthread_setname_np(pthread_self(), "sp_seek");
    // Keep seek worker responsive but below render worker importance.
    promoteThreadForAudio("seek-worker", -8);

    for (;;) {
        double targetSeconds = 0.0;
        uint64_t targetDecoderSerial = 0;
        {
            std::unique_lock<std::mutex> lock(seekWorkerMutex);
            seekWorkerCv.wait(lock, [this]() { return seekWorkerStop || seekRequestPending; });
            if (seekWorkerStop) {
                break;
            }
            targetSeconds = seekRequestSeconds;
            targetDecoderSerial = seekRequestDecoderSerial;
            seekRequestPending = false;
        }

        {
            std::lock_guard<std::mutex> lock(decoderMutex);
            if (decoder && targetDecoderSerial == decoderSerial.load() && !seekAbortRequested.load()) {
                double resolvedPosition = runAsyncSeekLocked(targetSeconds);
                if (!seekAbortRequested.load() &&
                    targetDecoderSerial == decoderSerial.load()) {
                    const double duration = decoder->getDuration();
                    if (duration > 0.0 && repeatMode.load() != 2) {
                        resolvedPosition = std::clamp(resolvedPosition, 0.0, duration);
                    } else if (resolvedPosition < 0.0) {
                        resolvedPosition = 0.0;
                    }
                    cachedDurationSeconds.store(duration);
                    resetResamplerStateLocked();
                    positionSeconds.store(resolvedPosition);
                    sharedAbsoluteInputPositionBaseSeconds = resolvedPosition;
                    outputClockSeconds = resolvedPosition;
                    timelineSmoothedSeconds = resolvedPosition;
                    timelineSmootherInitialized = false;
                    naturalEndPending.store(false);
                }
            }
        }

        if (stopStreamAfterSeek.exchange(false) && outputStreamReady.load(std::memory_order_relaxed)) {
            resumeAfterRebuild.store(false);
            requestStreamStop();
        }

        {
            std::lock_guard<std::mutex> lock(seekWorkerMutex);
            if (!seekRequestPending) {
                seekInProgress.store(false);
                seekAbortRequested.store(false);
            }
        }
        renderWorkerCv.notify_one();
    }
}

void AudioEngine::setLooping(bool enabled) {
    setRepeatMode(enabled ? 1 : 0);
}

void AudioEngine::setRepeatMode(int mode) {
    const int normalized = (mode >= 0 && mode <= 3) ? mode : 0;
    const int previousMode = repeatMode.exchange(normalized);
    bool shouldStopForTerminalState = false;
    {
        std::lock_guard<std::mutex> lock(decoderMutex);
        if (decoder) {
            decoder->setRepeatMode(normalized);

            // If we are leaving LP mode while already at/after track end, apply the
            // newly selected repeat semantics immediately instead of waiting for a
            // future decoder terminal event that may not occur promptly.
            if (previousMode == 2 && normalized != 2) {
                const double durationNow = decoder->getDuration();
                const double currentPosition = positionSeconds.load();
                const double decoderPosition = decoder->getPlaybackPositionSeconds();
                const int playbackCaps = decoder->getPlaybackCapabilities();
                const bool hasDirectSeek = (playbackCaps & AudioDecoder::PLAYBACK_CAP_DIRECT_SEEK) != 0;
                const bool hasReliableDuration =
                        (playbackCaps & AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION) != 0;
                const bool uiAtOrPastEnd = durationNow > 0.0 && currentPosition >= (durationNow - 0.01);
                const bool decoderAtOrPastEnd =
                        durationNow > 0.0 &&
                        decoderPosition >= 0.0 &&
                        decoderPosition >= (durationNow - 0.01);
                const bool requireDecoderConfirmation = hasDirectSeek && hasReliableDuration;
                const bool atOrPastEnd = requireDecoderConfirmation
                        ? (uiAtOrPastEnd && decoderAtOrPastEnd)
                        : uiAtOrPastEnd;
                if (atOrPastEnd) {
                    if (normalized == 1) {
                        const int subtuneCount = std::max(1, decoder->getSubtuneCount());
                        if (subtuneCount > 1) {
                            const int currentIndex = std::clamp(decoder->getCurrentSubtuneIndex(), 0, subtuneCount - 1);
                            const int nextIndex = (currentIndex + 1) % subtuneCount;
                            if (!decoder->selectSubtune(nextIndex)) {
                                decoder->seek(0.0);
                            }
                        } else {
                            decoder->seek(0.0);
                        }
                        resetResamplerStateLocked();
                        positionSeconds.store(0.0);
                        sharedAbsoluteInputPositionBaseSeconds = 0.0;
                        outputClockSeconds = 0.0;
                        timelineSmoothedSeconds = 0.0;
                        timelineSmootherInitialized = false;
                        naturalEndPending.store(false);
                    } else if (normalized == 3) {
                        decoder->seek(0.0);
                        resetResamplerStateLocked();
                        positionSeconds.store(0.0);
                        sharedAbsoluteInputPositionBaseSeconds = 0.0;
                        outputClockSeconds = 0.0;
                        timelineSmoothedSeconds = 0.0;
                        timelineSmootherInitialized = false;
                        naturalEndPending.store(false);
                    } else if (normalized == 0) {
                        shouldStopForTerminalState = true;
                        naturalEndPending.store(true);
                    }
                }
            }
        }
    }

    if (shouldStopForTerminalState) {
        if (outputStreamReady.load(std::memory_order_relaxed)) {
            requestStreamStop();
        }
        isPlaying.store(false);
    }
}

int AudioEngine::getRepeatModeCapabilities() {
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataRepeatCaps;
    }
    if (!decoder) {
        return AudioDecoder::REPEAT_CAP_TRACK;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataRepeatCaps;
}

int AudioEngine::getPlaybackCapabilities() {
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock()) {
        std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
        return cachedMetadataPlaybackCaps;
    }
    if (!decoder) {
        return AudioDecoder::PLAYBACK_CAP_SEEK |
               AudioDecoder::PLAYBACK_CAP_RELIABLE_DURATION |
               AudioDecoder::PLAYBACK_CAP_LIVE_REPEAT_MODE;
    }
    refreshMetadataCacheLocked();
    std::lock_guard<std::mutex> cacheLock(metadataCacheMutex);
    return cachedMetadataPlaybackCaps;
}

int AudioEngine::getTimelineMode() {
    std::unique_lock<std::mutex> lock(decoderMutex, std::try_to_lock);
    if (!lock.owns_lock() || !decoder) {
        return static_cast<int>(AudioDecoder::TimelineMode::Unknown);
    }
    return static_cast<int>(decoder->getTimelineMode());
}
