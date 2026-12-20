package com.flopster101.siliconplayer

/**
 * Thin JNI bridge to the Rust `silicon_core` library.
 *
 * Store APIs pass plain JSON / primitive arguments; the Rust side owns atomic
 * reads/writes and the SQLite schema.
 */
object SiliconCoreBridge {
    init {
        System.loadLibrary("silicon_core")
        nativeInitJvm()
    }

    @JvmStatic
    private external fun nativeInitJvm()

    @JvmStatic
    external fun smbCall(op: String, args: String): String

    @JvmStatic
    external fun smbRead(handle: Long, offset: Long, buffer: ByteArray, bufferOffset: Int, length: Int): Int

    @JvmStatic
    external fun smbClose(handle: Long)

    @JvmStatic
    external fun httpStart(request: String): Long
    external fun httpResponse(handle: Long): String
    external fun httpRead(handle: Long, buffer: ByteArray, offset: Int, length: Int): Int
    external fun httpClose(handle: Long)

    external fun ioProviderAddresses(): LongArray

    @JvmStatic
    external fun smbConfigure(cacheDir: String, configDir: String)

    @JvmStatic
    external fun smbUpdateCredentials(json: String)

    @JvmStatic
    external fun smbCachedOpen(uri: String, maxPrefetch: Long, rate: Long, avio: Boolean): Long

    @JvmStatic
    external fun smbCachedRead(handle: Long, offset: Long, buffer: ByteArray, length: Int): Int

    @JvmStatic
    external fun smbCachedSize(handle: Long): Long

    @JvmStatic
    external fun smbCachedSourceSize(uri: String): Long

    @JvmStatic
    external fun smbCachedPrefix(handle: Long): Long

    @JvmStatic
    external fun smbCachedClose(handle: Long)

    @JvmStatic
    external fun smbCachedCancelAll()

    @JvmStatic
    external fun coreVersion(): String

    @JvmStatic
    external fun healthCheck(): String

    @JvmStatic
    external fun preferencesOpen(path: String, legacy: String?): String?

    @JvmStatic
    external fun preferencesEdit(path: String, clear: Boolean, changes: String): String?

    @JvmStatic
    external fun settingsLoad(configDir: String): String

    @JvmStatic
    external fun settingsSave(configDir: String, json: String): Boolean

    @JvmStatic
    external fun domainReadText(configDir: String, fileName: String): String?

    @JvmStatic
    external fun domainWriteText(configDir: String, fileName: String, text: String): Boolean

    @JvmStatic
    external fun domainDeleteFile(configDir: String, fileName: String): Boolean

    @JvmStatic
    external fun libraryDedupKey(path: String): String

    @JvmStatic
    external fun libraryCall(dbPath: String, op: String, args: String): String

    @JvmStatic
    external fun libraryOpen(dbPath: String): Boolean

    @JvmStatic
    external fun libraryTrackCount(dbPath: String): Long

    @JvmStatic
    external fun libraryTrackCountForSource(dbPath: String, sourceId: String): Long

    @JvmStatic
    external fun libraryEnabledTrackCount(dbPath: String, dedupe: Boolean): Long

    @JvmStatic
    external fun libraryAllTracksJson(dbPath: String, dedupe: Boolean): String

    @JvmStatic
    external fun libraryAlbumRowsJson(dbPath: String, dedupe: Boolean): String

    @JvmStatic
    external fun libraryArtistRowsJson(dbPath: String, dedupe: Boolean): String

    @JvmStatic
    external fun libraryAllSourcesJson(dbPath: String): String

    @JvmStatic
    external fun libraryUpsertSource(dbPath: String, id: String, enabled: Boolean, lastSyncMs: Long): Boolean

    @JvmStatic
    external fun librarySetSourceEnabled(dbPath: String, id: String, enabled: Boolean): Boolean

    @JvmStatic
    external fun librarySetSourceSynced(dbPath: String, id: String, syncedAtMs: Long): Boolean

    @JvmStatic
    external fun migrationRun(
        configDir: String,
        settingsJson: String,
        libraryPrefsJson: String?,
        libraryDbPath: String?
    ): String

    @JvmStatic
    external fun migrationStatus(configDir: String): String

    @JvmStatic
    external fun playbackRepeatFromStorage(value: String?): String

    @JvmStatic
    external fun playbackRepeatNativeValue(value: String?): Int

    @JvmStatic
    external fun playbackRepeatFlagsForExtension(extension: String?): Int

    @JvmStatic
    external fun playbackRepeatAvailableModesJson(flags: Int, includeSubtune: Boolean, includeTrack: Boolean): String

    @JvmStatic
    external fun playbackRepeatResolveForFlags(preferred: String?, flags: Int, includeSubtune: Boolean, includeTrack: Boolean): String

    @JvmStatic
    external fun playbackRepeatCycle(active: String?, flags: Int, includeSubtune: Boolean, includeTrack: Boolean): String?

    @JvmStatic
    external fun playbackSessionCreate(): Long
    external fun playbackSessionClose(handle: Long)
    external fun playbackSessionChange(handle: Long, change: String): Boolean
    external fun playbackSessionActivate(handle: Long, playlist: String, entry: String?, shuffle: Boolean, reorder: Boolean): String?
    external fun playbackSessionAdjacent(handle: Long, entry: String?, offset: Int, wrap: Boolean): String
    external fun playbackSessionSnapshot(handle: Long): String?
    external fun playbackSessionRetainStopped(handle: Long, keep: Boolean, engine: Boolean): String?
    external fun playbackSessionNavigationEntry(handle: Long, source: String?, subtune: Int): String?
    external fun playbackSessionGeneration(handle: Long, transport: Boolean, advance: Boolean): Long
    external fun playbackRemoteQueueUpdate(current: String): String
    external fun playbackRemoteQueueResolve(source: String?): String

    external fun playbackResolveAdjacentIndex(currentIndex: Int, offset: Int, size: Int, wrap: Boolean): Int

    @JvmStatic
    external fun playbackSubtuneIndex(index: Int, count: Int): Int

    @JvmStatic
    external fun playbackTrackSnapshot(snapshot: String, subtune: String): String

    @JvmStatic
    external fun playbackNowPlayingText(title: String, album: String, count: Int, subtune: String): String

    @JvmStatic
    external fun playbackObserveAndroidEnd(natural: Boolean, playing: Boolean, suppressed: Boolean, sourcePresent: Boolean, overrideConsumed: Boolean, position: Double, duration: Double): Int

    @JvmStatic
    external fun playbackRearmDurationOverride(position: Double, duration: Double): Boolean

    @JvmStatic
    external fun playbackObserveDesktopEnd(natural: Boolean, playing: Boolean, previousPosition: Double, position: Double, duration: Double): Int

    @JvmStatic
    external fun playbackResumePosition(position: Double, duration: Double): Double

    @JvmStatic
    external fun playbackRestoredPlaylistMatches(stored: String?, entry: String, source: String): Boolean

    @JvmStatic
    external fun playbackDecoderOrder(decoders: String): String

    @JvmStatic
    external fun playbackSnapshotPosition(deferred: Double, duration: Double): Double

    @JvmStatic
    external fun playbackShuffleIndices(size: Int): IntArray

    @JvmStatic
    external fun playbackDecoderFallbackMessage(unavailable: String, fallback: String): String

    @JvmStatic
    external fun playbackPreviousAction(restart: Boolean, loaded: Boolean, position: Double, previous: Boolean): Int

    @JvmStatic
    external fun playbackEndAction(mode: String): Int

    @JvmStatic
    external fun playbackSubtuneTransportFlags(loaded: Boolean, index: Int, count: Int, previousSubtune: Boolean, nextSubtune: Boolean, previousTrack: Boolean, nextTrack: Boolean): Int

    @JvmStatic
    external fun playbackSetNextDecoder(decoder: String?)

    @JvmStatic
    external fun playbackTakeNextDecoder(): String?

    @JvmStatic
    external fun playlistParseLibraryStateJson(raw: String?): String

    @JvmStatic
    external fun playlistParseEntriesJson(raw: String?): String

    @JvmStatic
    external fun playlistParseStoredJson(raw: String?): String

    @JvmStatic
    external fun playlistParseIndex(
        indexRaw: String?,
        favoritesRaw: String?,
        fileNamesJson: String,
        fileTextsJson: String
    ): String

    @JvmStatic
    external fun playlistSortEntriesJson(entriesJson: String, sortMode: String): String

    @JvmStatic
    external fun playlistSortPlaylistsJson(playlistsJson: String, sortMode: String): String

    @JvmStatic
    external fun recentsDecodeRecentEntriesJson(
        raw: String?,
        maxItems: Int,
        perSubtuneRows: Boolean
    ): String

    @JvmStatic
    external fun recentsEncodeRecentEntriesJson(
        entriesJson: String,
        maxItems: Int,
        perSubtuneRows: Boolean
    ): String

    @JvmStatic
    external fun recentsDecodePinnedEntriesJson(raw: String?, maxItems: Int): String

    @JvmStatic
    external fun recentsEncodePinnedEntriesJson(entriesJson: String, maxItems: Int): String

    @JvmStatic
    external fun recentsNormalizeSourceIdentity(path: String?): String

    @JvmStatic
    external fun recentsSamePath(a: String?, b: String?): Boolean

    @JvmStatic
    external fun recentsSameRecentTrack(
        aPath: String?,
        aSubtune: Int,
        bPath: String?,
        bSubtune: Int
    ): Boolean

    @JvmStatic
    external fun sourceParseHttpJson(input: String?): String

    @JvmStatic
    external fun sourceBuildHttpId(specJson: String): String

    @JvmStatic
    external fun sourceBuildHttpRequestUri(specJson: String): String

    @JvmStatic
    external fun sourceNormalizeHttpPath(path: String?): String

    @JvmStatic
    external fun sourceNormalizeHttpDirectoryPath(path: String?): String

    @JvmStatic
    external fun sourceParseSmbJson(input: String?): String

    @JvmStatic
    external fun sourceBuildSmbId(specJson: String): String

    @JvmStatic
    external fun sourceBuildSmbRequestUri(specJson: String): String

    @JvmStatic
    external fun sourceNormalizeSmbPathForShare(path: String?): String

    @JvmStatic
    external fun networkNodesDecodeJson(raw: String?): String

    @JvmStatic
    external fun networkNodesEncodeJson(nodesJson: String): String

    @JvmStatic
    external fun networkNodeResolveSourceId(nodeJson: String): String

    @JvmStatic
    external fun networkNodeResolveOpenInput(nodeJson: String): String

    @JvmStatic
    external fun networkNodeResolveHttpRootPath(nodeJson: String): String

    @JvmStatic
    external fun networkNodeResolveDisplaySource(nodeJson: String): String

    @JvmStatic
    external fun networkNodeResolveDisplayTitle(nodeJson: String): String

    @JvmStatic
    external fun credentialsDecodeJson(raw: String?): String

    @JvmStatic
    external fun credentialsRememberSmb(
        modelJson: String,
        specJson: String,
        username: String?,
        password: String?
    ): String

    @JvmStatic
    external fun credentialsRememberHttp(
        modelJson: String,
        specJson: String,
        username: String?,
        password: String?
    ): String

    @JvmStatic
    external fun credentialsApplySmb(modelJson: String, specJson: String): String

    @JvmStatic
    external fun credentialsApplyHttp(modelJson: String, specJson: String): String

    @JvmStatic
    external fun credentialsClear(modelJson: String): String

    @JvmStatic
    external fun networkMergeSourceMetadata(
        nodesJson: String,
        sourceId: String,
        title: String?,
        artist: String?
    ): String

    @JvmStatic
    external fun sessionDecodeSnapshotJson(raw: String?): String

    @JvmStatic
    external fun sessionEncodeSnapshotJson(snapshotJson: String): String

    @JvmStatic
    external fun sessionHasValidPosition(positionSeconds: Double, durationSeconds: Double): Boolean

    @JvmStatic
    external fun portingBuildExport(
        configVersion: Int,
        appVersion: String,
        appPlatform: String,
        generatedAt: Long,
        catalogJson: String,
        valuesJson: String,
        selectionJson: String
    ): String

    @JvmStatic
    external fun portingPrepareImport(catalogJson: String, text: String): String

    @JvmStatic
    external fun portingApplyImport(
        catalogJson: String,
        text: String,
        selectionJson: String
    ): String

    @JvmStatic
    external fun portingDynamicKey(key: String): String

    @JvmStatic
    external fun portingAudioResetKeys(coresJson: String, allKeysJson: String): String

    @JvmStatic
    external fun effectsParseDescriptorsJson(json: String): String

    @JvmStatic
    external fun effectsDefaultDescriptorsJson(): String

    @JvmStatic
    external fun effectsChainFromJson(json: String): String

    @JvmStatic
    external fun effectsSynthesizeChainFromLegacy(settingsJson: String, forceMono: Boolean): String

    @JvmStatic
    external fun effectsNormalizeDsp(field: String, value: Int): Int

    @JvmStatic
    external fun effectsSpatializerFromJson(json: String): String

    @JvmStatic
    external fun effectsSpatializerWithPreset(json: String, preset: String): String

    @JvmStatic
    external fun effectsSpatializerToJson(json: String): String

    @JvmStatic
    external fun corePrefsPlanPush(key: String, valueJson: String, extra: String): String

    @JvmStatic
    external fun corePrefsUnknownDurationTargets(): String

    @JvmStatic
    external fun corePrefsVgmChipKeys(): String

    @JvmStatic
    external fun corePrefsValueSpec(key: String): String

    @JvmStatic
    external fun portingParseDocument(text: String): String

    @JvmStatic
    external fun exportFfmpegMetadataArguments(metadataJson: String): String

    @JvmStatic
    external fun exportParseFfmpegArgumentList(raw: String): String

    @JvmStatic
    external fun exportEasyFfmpegOutputArguments(codec: String, bitrateBps: Int): String

    @JvmStatic
    external fun exportParseFfmpegEncoderNames(output: String): String

    @JvmStatic
    external fun exportAvailableVideoCodecs(encodersJson: String): String

    @JvmStatic
    external fun exportAvailableVideoAudioCodecs(encodersJson: String): String

    @JvmStatic
    external fun exportResolveVideoEncoder(codec: String, encodersJson: String): String

    @JvmStatic
    external fun exportResolveVideoAudioEncoder(codec: String, encodersJson: String): String

    @JvmStatic
    external fun exportVideoEncoderPresetArguments(encoder: String): String

    @JvmStatic
    external fun exportBuildFfmpegVideoArguments(paramsJson: String): String

    @JvmStatic
    external fun exportEndFadeGain(progress: Double, curve: String): Float

    @JvmStatic
    external fun exportVideoExportFadeGain(
        frameIndex: Long,
        totalFrames: Long,
        fadeFrames: Long,
        curve: String
    ): Float

    @JvmStatic
    external fun exportAudioExportFadeFrames(fadeDurationMs: Int, sampleRateHz: Int): Long

    @JvmStatic
    external fun exportApplyAudioExportFade(
        samples: FloatArray,
        frameOffset: Long,
        frameCount: Int,
        totalFrames: Long,
        fadeDurationMs: Int,
        curve: String,
        sampleRateHz: Int
    ): String?

    @JvmStatic
    external fun exportParseAudioExportTime(raw: String): Double

    @JvmStatic
    external fun exportAudioExportEstimatedRemainingSeconds(
        renderedFrames: Long,
        totalFrames: Long,
        elapsedSeconds: Double
    ): Double

    @JvmStatic
    external fun exportFormatAudioExportByteRate(bytes: Long, elapsedSeconds: Double): String

    @JvmStatic
    external fun exportModelCall(op: String, argsJson: String): String

    @JvmStatic
    external fun playlistCreatePackage(indexJson: String, entriesJson: String): String?

    @JvmStatic
    external fun playlistParsePackage(bytesBase64: String): String

    @JvmStatic
    external fun playlistSanitizeFileName(title: String): String

    @JvmStatic
    external fun playlistSuggestedExportFileName(title: String, extension: String): String

    @JvmStatic
    external fun archiveParseSourceId(sourceId: String?): String

    @JvmStatic
    external fun archiveBuildSourceId(archivePath: String, entryPath: String): String

    @JvmStatic
    external fun archiveParseLogicalPath(path: String?): String

    @JvmStatic
    external fun archiveBuildDirectoryPath(archivePath: String, directoryPath: String?): String

    @JvmStatic
    external fun archiveIsSupported(path: String): Boolean

    @JvmStatic
    external fun archiveSha1Hex(value: String): String

    @JvmStatic
    external fun archiveEnsureMounted(cacheDir: String, archiveFile: String): String?

    @JvmStatic
    external fun archiveReadEntrySizes(archiveFile: String, relativeDirectory: String): String

    @JvmStatic
    external fun archiveClearMountCache(cacheDir: String): String

    @JvmStatic
    external fun archiveEnforceMountCacheLimits(
        cacheDir: String,
        maxMounts: Int,
        maxBytes: Long,
        maxAgeDays: Int
    ): String

    @JvmStatic
    external fun archiveExtractEntry(
        archiveFile: String,
        mountDir: String,
        entryPath: String,
        outputFile: String,
        maxEntryBytes: Long
    ): String?

    @JvmStatic
    external fun cachePolicyCall(op: String, argsJson: String): String

    @JvmStatic
    external fun httpBrowserCall(op: String, argsJson: String): String
}
