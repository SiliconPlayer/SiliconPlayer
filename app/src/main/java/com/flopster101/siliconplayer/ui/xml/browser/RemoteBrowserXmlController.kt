package com.flopster101.siliconplayer.ui.xml.browser

import android.content.Context
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.DecoderArtworkHint
import com.flopster101.siliconplayer.buildDecoderExtensionArtworkHintMap
import com.flopster101.siliconplayer.FilePreviewKind
import com.flopster101.siliconplayer.HttpAuthenticationFailureReason
import com.flopster101.siliconplayer.HttpBrowserEntry
import com.flopster101.siliconplayer.HttpBrowserListLocation
import com.flopster101.siliconplayer.HttpBrowserListingAdapter
import com.flopster101.siliconplayer.HttpSourceSpec
import com.flopster101.siliconplayer.NativeBridge
import com.flopster101.siliconplayer.NetworkCredentialStore
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.RemoteDownloadResult
import com.flopster101.siliconplayer.RemoteLoadUiState
import com.flopster101.siliconplayer.RemotePlayableSourceIdsHolder
import com.flopster101.siliconplayer.SmbAuthenticationFailureReason
import com.flopster101.siliconplayer.SmbBrowserEntry
import com.flopster101.siliconplayer.SmbBrowserListLocation
import com.flopster101.siliconplayer.SmbBrowserListingAdapter
import com.flopster101.siliconplayer.SmbSourceSpec
import com.flopster101.siliconplayer.buildHttpDisplayUri
import com.flopster101.siliconplayer.buildHttpRequestUri
import com.flopster101.siliconplayer.buildHttpSourceId
import com.flopster101.siliconplayer.buildSmbDisplayUri
import com.flopster101.siliconplayer.buildSmbEntrySourceSpec
import com.flopster101.siliconplayer.buildSmbRequestUri
import com.flopster101.siliconplayer.buildSmbSourceId
import com.flopster101.siliconplayer.decodePercentEncodedForDisplay
import com.flopster101.siliconplayer.downloadRemoteUrlToCache
import com.flopster101.siliconplayer.downloadSmbSourceToCache
import com.flopster101.siliconplayer.fileMatchesSupportedExtensions
import com.flopster101.siliconplayer.formatByteCount
import com.flopster101.siliconplayer.httpAuthenticationFailureMessage
import com.flopster101.siliconplayer.isSupportedPlaylistFileName
import com.flopster101.siliconplayer.joinSmbRelativePath
import com.flopster101.siliconplayer.normalizeHttpDirectoryPath
import com.flopster101.siliconplayer.normalizeSmbPathForShare
import com.flopster101.siliconplayer.parseHttpSourceSpecFromInput
import com.flopster101.siliconplayer.parseSmbSourceSpecFromInput
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.readNetworkNodes
import com.flopster101.siliconplayer.readPlaylistLibraryState
import com.flopster101.siliconplayer.resolveCredentialedHttpSpec
import com.flopster101.siliconplayer.resolveCredentialedSmbSpec
import com.flopster101.siliconplayer.resolveHttpAuthenticationFailureReason
import com.flopster101.siliconplayer.resolveSmbAuthenticationFailureReason
import com.flopster101.siliconplayer.resolveSmbDisplayHost
import com.flopster101.siliconplayer.smbAuthenticationFailureMessage
import com.flopster101.siliconplayer.stripUrlFragment
import com.flopster101.siliconplayer.ui.screens.BrowserArchiveCapability
import com.flopster101.siliconplayer.ui.screens.BrowserInfoEntry
import com.flopster101.siliconplayer.ui.screens.BrowserRemoteEntryVisualKind
import com.flopster101.siliconplayer.ui.screens.browserArchiveCapabilityForName
import com.flopster101.siliconplayer.ui.screens.browserPreviewKindForName
import com.flopster101.siliconplayer.ui.screens.browserRemoteEntryVisualKind
import com.flopster101.siliconplayer.ui.screens.buildBrowserInfoFields
import com.flopster101.siliconplayer.ui.screens.formatFileSize
import com.flopster101.siliconplayer.ui.screens.inferBrowserFormatLabel
import com.flopster101.siliconplayer.ui.screens.matchesBrowserSearchQuery
import com.flopster101.siliconplayer.ui.screens.readTextPreviewContent
import com.flopster101.siliconplayer.ui.screens.shouldShowRemoteBrowserEntry
import com.flopster101.siliconplayer.ui.xml.common.SiliconPopupMenu
import com.flopster101.siliconplayer.ui.xml.dialogs.FloatingRemoteDownloadProgressHandle
import com.flopster101.siliconplayer.ui.xml.dialogs.TrackInfoXmlDialog
import com.flopster101.siliconplayer.ui.xml.dialogs.showFloatingRemoteDownloadProgressDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class RemoteBrowserXmlController(
    private val activity: AppCompatActivity,
    private val fragmentProvider: () -> FileBrowserXmlFragment?,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onOpenRemoteSource(input: String, forceCaching: Boolean, title: String?, forcedDecoderName: String? = null)
        fun onPlayWith(name: String, onSelectCore: (String) -> Unit)
        fun onAddToPlaylist(sourceId: String, title: String)
        fun onToggleFavorite(sourceId: String, title: String)
        fun onPinHome(sourceId: String, isFolder: Boolean, title: String?)
        fun onOpenCachedArchive(archiveFile: File)
        fun onOpenCachedPlaylist(playlistFile: File)
        fun currentActiveSourceId(): String?
        fun onExitRemoteBrowser() {}
    }

    enum class Mode { NONE, SMB, HTTP }

    var mode: Mode = Mode.NONE
        private set

    val isActive: Boolean get() = mode != Mode.NONE

    private val smbAdapter = SmbBrowserListingAdapter()
    private val httpAdapter = HttpBrowserListingAdapter()

    private var activeJob: Job? = null
    private var downloadJob: Job? = null
    private var remoteDownloadProgressHandle: FloatingRemoteDownloadProgressHandle? = null
    private var loadSequence = 0
    private var searchQuery = ""
    private var sourceNodeId: Long? = null

    private var smbSpec: SmbSourceSpec? = null
    private var smbShare = ""
    private var smbSubPath = ""
    private var smbAllowHostShareNav = true
    private var smbEntries: List<SmbBrowserEntry> = emptyList()
    private val smbCache = HashMap<String, List<SmbBrowserEntry>>()

    private var httpSpec: HttpSourceSpec? = null
    private var httpRootPath = "/"
    private var httpEntries: List<HttpBrowserEntry> = emptyList()
    private val httpCache = HashMap<String, List<HttpBrowserEntry>>()

    private var sessionUsername: String? = null
    private var sessionPassword: String? = null
    private var authDialog: AlertDialog? = null
    private val loadingLogLines = ArrayList<String>()
    private var loadingLoadedCount = 0
    private var httpPartialEntries: List<HttpBrowserEntry> = emptyList()
    private var hasLoadedCurrentKey: String? = null
    private var activeLoadKey: String? = null
    private var lastLoadFailed = false

    private val supportedExtensions: Set<String> by lazy {
        runCatching {
            NativeBridge.getSupportedExtensions()
                .asSequence()
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotBlank() }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private val decoderHints: Map<String, DecoderArtworkHint> by lazy {
        runCatching { buildDecoderExtensionArtworkHintMap() }.getOrDefault(emptyMap())
    }

    private data class RemoteRow(
        val key: String,
        val name: String,
        val isDirectory: Boolean,
        val isShare: Boolean,
        val sizeBytes: Long?,
        val sourceId: String,
        val requestUri: String,
        val smbEntrySpec: SmbSourceSpec? = null,
        val httpEntry: HttpBrowserEntry? = null
    )

    private var currentRows: List<RemoteRow> = emptyList()

    fun clearMode() {
        cancelJobs()
        mode = Mode.NONE
        searchQuery = ""
        currentRows = emptyList()
        loadingLogLines.clear()
        loadingLoadedCount = 0
        httpPartialEntries = emptyList()
        hasLoadedCurrentKey = null
        activeLoadKey = null
        fragmentProvider()?.setRemoteMode(null)
    }

    fun ensureLoaded() {
        if (!isActive) return
        val key = when (mode) {
            Mode.SMB -> smbCacheKey()
            Mode.HTTP -> httpCacheKey()
            Mode.NONE -> return
        }
        if (activeJob?.isActive == true && activeLoadKey == key) return
        if (hasLoadedCurrentKey == key) return
        loadCurrent(forceReload = false, transition = BrowserTransitionDirection.NONE)
    }

    private fun appendLoadingLog(message: String) {
        val lineNumber = loadingLogLines.size + 1
        loadingLogLines += "[${lineNumber.toString().padStart(2, '0')}] $message"
        val maxLines = 80
        while (loadingLogLines.size > maxLines) {
            loadingLogLines.removeAt(0)
        }
    }

    private fun showLoadedHttpEntriesNow() {
        if (mode != Mode.HTTP) return
        val partialSnapshot = httpPartialEntries
        activeJob?.cancel()
        activeJob = null
        activeLoadKey = null
        loadSequence += 1
        httpEntries = partialSnapshot
        hasLoadedCurrentKey = httpCacheKey()
        loadingLoadedCount = 0
        httpPartialEntries = emptyList()
        updateHttpPlayableQueue(partialSnapshot)
        submitCurrent(restoreScroll = false, transition = BrowserTransitionDirection.NONE)
    }

    private fun cancelHttpLoadAndGoBack() {
        activeJob?.cancel()
        activeJob = null
        activeLoadKey = null
        loadSequence += 1
        loadingLoadedCount = 0
        httpPartialEntries = emptyList()
        if (!navigateUp()) {
            callbacks.onExitRemoteBrowser()
        }
    }

    fun openSmb(input: String, sourceNodeId: Long?, allowHostShareNavigation: Boolean = true): Boolean {
        val parsed = resolveCredentialedSmbSpec(input) ?: parseSmbSourceSpecFromInput(input) ?: return false
        val creds = NetworkCredentialStore.resolvedCredentialPair(parsed)
        cancelJobs()
        mode = Mode.SMB
        this.sourceNodeId = sourceNodeId
        sessionUsername = parsed.username ?: creds?.first
        sessionPassword = parsed.password ?: creds?.second
        smbSpec = parsed.copy(username = sessionUsername, password = sessionPassword)
        smbShare = parsed.share.trim()
        smbSubPath = if (smbShare.isBlank()) "" else normalizeSmbPathForShare(parsed.path).orEmpty()
        smbAllowHostShareNav = allowHostShareNavigation || smbShare.isBlank()
        smbEntries = emptyList()
        smbCache.clear()
        searchQuery = ""
        fragmentProvider()?.resetSearchState()
        applyHeader()
        loadCurrent(forceReload = false, transition = BrowserTransitionDirection.FORWARD)
        return true
    }

    fun openHttp(input: String, sourceNodeId: Long?, rootPath: String?): Boolean {
        val parsed = resolveCredentialedHttpSpec(input) ?: parseHttpSourceSpecFromInput(input) ?: return false
        val creds = NetworkCredentialStore.resolvedCredentialPair(parsed)
        cancelJobs()
        mode = Mode.HTTP
        this.sourceNodeId = sourceNodeId
        sessionUsername = parsed.username ?: creds?.first
        sessionPassword = parsed.password ?: creds?.second
        httpRootPath = rootPath?.trim()?.takeUnless { it.isBlank() }?.let(::normalizeHttpDirectoryPath) ?: "/"
        httpSpec = parsed.copy(
            path = normalizeHttpDirectoryPath(parsed.path),
            username = sessionUsername,
            password = sessionPassword
        )
        httpEntries = emptyList()
        httpCache.clear()
        searchQuery = ""
        fragmentProvider()?.resetSearchState()
        applyHeader()
        loadCurrent(forceReload = false, transition = BrowserTransitionDirection.FORWARD)
        return true
    }

    fun applyHeader() {
        val fragment = fragmentProvider() ?: return
        when (mode) {
            Mode.SMB -> {
                val spec = smbSpec ?: return
                fragment.setRemoteMode(
                    RemoteBrowserHeader(
                        isSmb = true,
                        hostLabel = spec.host,
                        iconRes = R.drawable.ic_smb_share
                    )
                )
            }
            Mode.HTTP -> {
                val spec = httpSpec ?: return
                fragment.setRemoteMode(
                    RemoteBrowserHeader(
                        isSmb = false,
                        hostLabel = spec.host,
                        iconRes = R.drawable.ic_world_code
                    )
                )
            }
            Mode.NONE -> fragment.setRemoteMode(null)
        }
    }

    fun onRefresh() {
        if (!isActive) return
        loadCurrent(
            forceReload = true,
            transition = BrowserTransitionDirection.NONE,
            showLoadingView = lastLoadFailed,
            exitSelection = false
        )
    }

    fun onSearchQueryChanged(query: String) {
        if (!isActive) return
        searchQuery = query
        submitCurrent(restoreScroll = false, transition = BrowserTransitionDirection.NONE)
    }

    fun navigateUp(): Boolean {
        return when (mode) {
            Mode.SMB -> {
                if (smbSubPath.isNotBlank()) {
                    smbSubPath = smbSubPath.substringBeforeLast('/', missingDelimiterValue = "")
                    loadCurrent(forceReload = false, transition = BrowserTransitionDirection.BACKWARD)
                    true
                } else if (smbAllowHostShareNav && smbShare.isNotBlank()) {
                    smbShare = ""
                    smbSubPath = ""
                    loadCurrent(forceReload = false, transition = BrowserTransitionDirection.BACKWARD)
                    true
                } else {
                    false
                }
            }
            Mode.HTTP -> {
                val spec = httpSpec ?: return false
                val current = normalizeHttpDirectoryPath(spec.path)
                if (!canNavigateUpHttp(current, httpRootPath)) return false
                val rawParent = current.trimEnd('/').substringBeforeLast('/', missingDelimiterValue = "").trim()
                val parent = if (rawParent.isBlank()) "/" else normalizeHttpDirectoryPath(rawParent)
                val clamped = if (parent.length < httpRootPath.length) httpRootPath else parent
                httpSpec = spec.copy(path = clamped, query = null)
                loadCurrent(forceReload = false, transition = BrowserTransitionDirection.BACKWARD)
                true
            }
            Mode.NONE -> false
        }
    }

    fun loadCurrent(
        forceReload: Boolean = false,
        transition: BrowserTransitionDirection = BrowserTransitionDirection.NONE,
        showLoadingView: Boolean = true,
        exitSelection: Boolean = true
    ) {
        val fragment = fragmentProvider() ?: return
        if (!fragment.isAdded || fragment.view == null) return
        applyHeader()
        when (mode) {
            Mode.SMB -> loadSmb(fragment, forceReload, transition, showLoadingView, exitSelection)
            Mode.HTTP -> loadHttp(fragment, forceReload, transition, showLoadingView, exitSelection)
            Mode.NONE -> Unit
        }
    }

    private fun currentSmbCredsSpec(): SmbSourceSpec? {
        return smbSpec?.copy(share = "", path = null, username = sessionUsername, password = sessionPassword)
    }

    private fun currentSmbDisplayPath(): String {
        val base = currentSmbCredsSpec() ?: return ""
        return buildString {
            append("smb://")
            append(base.host)
            if (smbShare.isNotBlank()) {
                append('/')
                append(decodePercentEncodedForDisplay(smbShare) ?: smbShare)
                val sub = normalizeSmbPathForShare(smbSubPath).orEmpty()
                if (sub.isNotBlank()) {
                    append('/')
                    append(sub.split('/').joinToString("/") { decodePercentEncodedForDisplay(it) ?: it })
                }
            }
        }
    }

    private fun currentHttpDisplayPath(): String {
        val spec = httpSpec?.copy(username = sessionUsername, password = sessionPassword) ?: return ""
        val raw = buildHttpDisplayUri(spec)
        return decodePercentEncodedForDisplay(raw) ?: raw
    }

    private fun smbCacheKey(): String {
        val creds = currentSmbCredsSpec() ?: return ""
        return buildSmbSourceId(
            creds.copy(
                share = smbShare,
                path = if (smbShare.isBlank()) null else normalizeSmbPathForShare(smbSubPath)
            )
        )
    }

    private fun httpCacheKey(): String {
        val spec = httpSpec?.copy(username = sessionUsername, password = sessionPassword) ?: return ""
        return buildHttpRequestUri(spec.copy(path = normalizeHttpDirectoryPath(spec.path)))
    }

    private fun loadSmb(
        fragment: FileBrowserXmlFragment,
        forceReload: Boolean,
        transition: BrowserTransitionDirection,
        showLoadingView: Boolean,
        exitSelection: Boolean
    ) {
        val creds = currentSmbCredsSpec() ?: return
        val share = smbShare
        val subPath = if (share.isBlank()) null else normalizeSmbPathForShare(smbSubPath)
        val displayPath = currentSmbDisplayPath()
        val cacheKey = smbCacheKey()
        val canUp = smbSubPath.isNotBlank() || (smbAllowHostShareNav && share.isNotBlank())

        if (!forceReload) {
            smbCache[cacheKey]?.let { cached ->
                activeJob?.cancel()
                activeLoadKey = null
                hasLoadedCurrentKey = cacheKey
                lastLoadFailed = false
                smbEntries = cached
                updateSmbPlayableQueue(cached, creds, share, subPath)
                submitCurrent(restoreScroll = transition == BrowserTransitionDirection.BACKWARD, transition = transition)
                return
            }
        }

        activeJob?.cancel()
        val seq = ++loadSequence
        activeLoadKey = cacheKey
        hasLoadedCurrentKey = null
        loadingLogLines.clear()
        appendLoadingLog("Connecting to smb://${creds.host}")
        if (share.isBlank()) {
            appendLoadingLog("Enumerating host shares")
        } else {
            appendLoadingLog("Opening share '$share'")
            appendLoadingLog(
                if (subPath.isNullOrBlank()) {
                    "Listing share root directory"
                } else {
                    "Listing '$subPath'"
                }
            )
        }
        val sharePicker = share.isBlank()
        if (showLoadingView) {
            if (exitSelection) fragment.exitSelectionMode()
            fragment.showRemoteLoading(
                pathKey = cacheKey,
                title = "File Browser",
                displayPath = displayPath,
                pathIconRes = R.drawable.ic_smb_share,
                cardTitle = if (sharePicker) "Loading SMB shares..." else "Loading SMB directory...",
                cardSubtitle = if (sharePicker) "Fetching available shares from host" else "Fetching folder entries",
                logLines = loadingLogLines,
                waitingLine = "[00] Waiting for SMB response...",
                exitSelection = exitSelection
            )
        } else {
            fragment.beginDirectoryLoad(
                pathKey = cacheKey,
                title = "File Browser",
                showLoadingView = false,
                exitSelection = exitSelection,
                displayPath = displayPath,
                storageLabelOverride = "File Browser",
                pathIconRes = R.drawable.ic_smb_share,
                transition = transition,
                showParentEntry = canUp,
                parentKeyOverride = PARENT_KEY
            )
        }

        activeJob = activity.lifecycleScope.launch {
            val result = smbAdapter.list(
                SmbBrowserListLocation(
                    spec = creds.copy(share = share),
                    pathInsideShare = subPath,
                    listHostShares = share.isBlank()
                )
            ).map { it.entries }
            if (seq != loadSequence || mode != Mode.SMB) return@launch
            activeLoadKey = null
            result.onSuccess { resolved ->
                smbEntries = resolved
                smbCache[cacheKey] = resolved
                hasLoadedCurrentKey = cacheKey
                lastLoadFailed = false
                val folders = resolved.count { it.isDirectory }
                val files = resolved.size - folders
                appendLoadingLog("Found ${resolved.size} entries")
                appendLoadingLog("$folders folders, $files files")
                appendLoadingLog("Load finished")
                updateSmbPlayableQueue(resolved, creds, share, subPath)
                submitCurrent(restoreScroll = false, transition = BrowserTransitionDirection.NONE)
            }.onFailure { throwable ->
                if (throwable is CancellationException) return@onFailure
                smbEntries = emptyList()
                lastLoadFailed = true
                RemotePlayableSourceIdsHolder.current = emptyList()
                appendLoadingLog(
                    "Load failed: ${throwable.message ?: throwable.javaClass.simpleName ?: "Unknown error"}"
                )
                val authReason = resolveSmbAuthenticationFailureReason(throwable)?.let { reason ->
                    if (
                        (reason == SmbAuthenticationFailureReason.Unknown ||
                            reason == SmbAuthenticationFailureReason.WrongPassword ||
                            reason == SmbAuthenticationFailureReason.WrongCredentials) &&
                        sessionUsername.isNullOrBlank() &&
                        sessionPassword.isNullOrBlank()
                    ) {
                        SmbAuthenticationFailureReason.AuthenticationRequired
                    } else reason
                }
                val errorTitle = if (sharePicker) "Unable to list SMB shares" else "Unable to open SMB directory"
                val parentHandler: (() -> Unit)? = if (canUp) ({ navigateUp(); Unit }) else null
                if (authReason != null) {
                    val message = smbAuthenticationFailureMessage(authReason)
                    fragmentProvider()?.showError(
                        message = message,
                        titleOverride = errorTitle,
                        showParentRow = canUp,
                        onParentClick = parentHandler
                    )
                    showAuthPrompt(isSmb = true, errorMessage = message) { user, pass, remember ->
                        sessionUsername = user
                        sessionPassword = pass
                        if (remember) {
                            NetworkCredentialStore.remember(
                                creds.copy(share = share, username = user, password = pass),
                                user,
                                pass
                            )
                        }
                        loadCurrent(forceReload = true, transition = BrowserTransitionDirection.NONE)
                    }
                } else {
                    fragmentProvider()?.showError(
                        message = throwable.message ?: if (share.isBlank()) "Unable to list SMB shares" else "Unable to list SMB directory",
                        titleOverride = errorTitle,
                        showParentRow = canUp,
                        onParentClick = parentHandler
                    )
                }
            }
        }
    }

    private fun loadHttp(
        fragment: FileBrowserXmlFragment,
        forceReload: Boolean,
        transition: BrowserTransitionDirection,
        showLoadingView: Boolean,
        exitSelection: Boolean
    ) {
        val spec = httpSpec?.copy(username = sessionUsername, password = sessionPassword) ?: return
        val displayPath = currentHttpDisplayPath()
        val cacheKey = httpCacheKey()
        val canUp = canNavigateUpHttp(normalizeHttpDirectoryPath(spec.path), httpRootPath)

        if (!forceReload) {
            httpCache[cacheKey]?.let { cached ->
                activeJob?.cancel()
                activeLoadKey = null
                hasLoadedCurrentKey = cacheKey
                lastLoadFailed = false
                httpEntries = cached
                updateHttpPlayableQueue(cached)
                submitCurrent(restoreScroll = transition == BrowserTransitionDirection.BACKWARD, transition = transition)
                return
            }
        }

        val protocolLabel = if (spec.scheme.equals("https", ignoreCase = true)) "HTTPS" else "HTTP"
        activeJob?.cancel()
        val seq = ++loadSequence
        activeLoadKey = cacheKey
        hasLoadedCurrentKey = null
        loadingLoadedCount = 0
        httpPartialEntries = emptyList()
        loadingLogLines.clear()
        appendLoadingLog("Connecting to $displayPath")
        appendLoadingLog("Listing directory page")

        if (showLoadingView) {
            fragment.showRemoteLoading(
                pathKey = cacheKey,
                title = "File Browser",
                displayPath = displayPath,
                pathIconRes = R.drawable.ic_world_code,
                cardTitle = "Loading $protocolLabel directory...",
                cardSubtitle = "Fetching folder entries",
                logLines = loadingLogLines,
                waitingLine = "[00] Waiting for $protocolLabel response...",
                exitSelection = exitSelection,
                showActions = true,
                showNowEnabled = false,
                onShowNow = { showLoadedHttpEntriesNow() },
                onCancel = { cancelHttpLoadAndGoBack() }
            )
        } else {
            fragment.beginDirectoryLoad(
                pathKey = cacheKey,
                title = "File Browser",
                showLoadingView = false,
                exitSelection = exitSelection,
                displayPath = displayPath,
                storageLabelOverride = "File Browser",
                pathIconRes = R.drawable.ic_world_code,
                transition = transition,
                showParentEntry = canUp,
                parentKeyOverride = PARENT_KEY
            )
        }

        activeJob = activity.lifecycleScope.launch {
            var lastLoggedCount = 0
            val result = httpAdapter.list(
                location = HttpBrowserListLocation(spec),
                onProgress = { loadedCount, partialEntries ->
                    if (seq != loadSequence || mode != Mode.HTTP) return@list
                    loadingLoadedCount = loadedCount
                    httpPartialEntries = partialEntries
                    if (loadedCount > 0 && (loadedCount - lastLoggedCount) >= 50) {
                        appendLoadingLog("Loaded $loadedCount entries...")
                        lastLoggedCount = loadedCount
                    }
                    fragmentProvider()?.updateRemoteLoading(
                        cardSubtitle = if (loadedCount > 0) "$loadedCount entries loaded so far" else "Fetching folder entries",
                        logLines = loadingLogLines,
                        waitingLine = "[00] Waiting for $protocolLabel response...",
                        showNowEnabled = loadedCount > 0
                    )
                }
            )
            if (seq != loadSequence || mode != Mode.HTTP) return@launch
            activeLoadKey = null
            loadingLoadedCount = 0
            httpPartialEntries = emptyList()
            result.onSuccess { listing ->
                val resolvedSpec = listing.metadata.copy(username = sessionUsername, password = sessionPassword)
                httpSpec = resolvedSpec
                httpEntries = listing.entries
                val resolvedKey = buildHttpRequestUri(resolvedSpec.copy(path = normalizeHttpDirectoryPath(resolvedSpec.path)))
                httpCache[resolvedKey] = listing.entries
                hasLoadedCurrentKey = resolvedKey
                lastLoadFailed = false
                val folders = listing.entries.count { it.isDirectory }
                val files = listing.entries.size - folders
                appendLoadingLog("Found ${listing.entries.size} entries")
                appendLoadingLog("$folders folders, $files files")
                appendLoadingLog("Load finished")
                updateHttpPlayableQueue(listing.entries)
                submitCurrent(restoreScroll = false, transition = BrowserTransitionDirection.NONE)
            }.onFailure { throwable ->
                if (throwable is CancellationException) return@onFailure
                httpEntries = emptyList()
                lastLoadFailed = true
                RemotePlayableSourceIdsHolder.current = emptyList()
                appendLoadingLog(
                    "Load failed: ${throwable.message ?: throwable.javaClass.simpleName ?: "Unknown error"}"
                )
                val authReason = resolveHttpAuthenticationFailureReason(throwable)?.let { reason ->
                    if (
                        reason == HttpAuthenticationFailureReason.Unknown &&
                        sessionUsername.isNullOrBlank() &&
                        sessionPassword.isNullOrBlank()
                    ) {
                        HttpAuthenticationFailureReason.AuthenticationRequired
                    } else reason
                }
                val parentHandler: (() -> Unit)? = if (canUp) ({ navigateUp(); Unit }) else null
                if (authReason != null) {
                    val message = httpAuthenticationFailureMessage(authReason)
                    fragmentProvider()?.showError(
                        message = message,
                        titleOverride = "Unable to open HTTP directory",
                        showParentRow = canUp,
                        onParentClick = parentHandler
                    )
                    showAuthPrompt(isSmb = false, errorMessage = message) { user, pass, remember ->
                        sessionUsername = user
                        sessionPassword = pass
                        if (remember) {
                            NetworkCredentialStore.remember(
                                spec.copy(username = user, password = pass),
                                user,
                                pass
                            )
                        }
                        loadCurrent(forceReload = true, transition = BrowserTransitionDirection.NONE)
                    }
                } else {
                    fragmentProvider()?.showError(
                        message = throwable.message ?: "Unable to list HTTP directory",
                        titleOverride = "Unable to open HTTP directory",
                        showParentRow = canUp,
                        onParentClick = parentHandler
                    )
                }
            }
        }
    }

    private fun showAuthPrompt(
        isSmb: Boolean,
        errorMessage: String,
        onConfirm: (username: String?, password: String?, remember: Boolean) -> Unit
    ) {
        authDialog?.dismiss()
        authDialog = NetworkSourceXmlDialogs.showAuthDialog(
            context = activity,
            title = if (isSmb) "SMB authentication required" else "HTTP authentication required",
            errorMessage = errorMessage,
            initialUsername = sessionUsername.orEmpty(),
            allowRemember = true,
            initialRemember = true,
            onConfirm = onConfirm
        )
    }

    private fun updateSmbPlayableQueue(
        entries: List<SmbBrowserEntry>,
        creds: SmbSourceSpec,
        share: String,
        pathInsideShare: String?
    ) {
        if (share.isBlank()) {
            RemotePlayableSourceIdsHolder.current = emptyList()
            return
        }
        val showHidden = prefs().getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_HIDDEN_FILES_AND_FOLDERS,
            AppDefaults.Browser.showHiddenFilesAndFolders
        )
        RemotePlayableSourceIdsHolder.current = entries
            .asSequence()
            .filter { entry ->
                !entry.isDirectory &&
                    (showHidden || (!entry.isHidden && !entry.name.startsWith("."))) &&
                    browserArchiveCapabilityForName(entry.name) == BrowserArchiveCapability.None &&
                    fileMatchesSupportedExtensions(File(entry.name), supportedExtensions)
            }
            .map { entry ->
                val targetPath = joinSmbRelativePath(pathInsideShare.orEmpty(), entry.name)
                buildSmbRequestUri(buildSmbEntrySourceSpec(creds.copy(share = share), targetPath))
            }
            .toList()
    }

    private fun updateHttpPlayableQueue(entries: List<HttpBrowserEntry>) {
        val showHidden = prefs().getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_HIDDEN_FILES_AND_FOLDERS,
            AppDefaults.Browser.showHiddenFilesAndFolders
        )
        RemotePlayableSourceIdsHolder.current = entries
            .asSequence()
            .filter { entry ->
                !entry.isDirectory &&
                    (showHidden || !entry.name.startsWith(".")) &&
                    browserArchiveCapabilityForName(entry.name) == BrowserArchiveCapability.None &&
                    fileMatchesSupportedExtensions(File(entry.name), supportedExtensions)
            }
            .map { it.requestUrl }
            .toList()
    }

    private fun submitCurrent(restoreScroll: Boolean, transition: BrowserTransitionDirection) {
        val fragment = fragmentProvider() ?: return
        if (!fragment.isAdded || fragment.view == null) return
        val prefs = prefs()
        val showUnsupported = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_UNSUPPORTED_FILES,
            AppDefaults.Browser.showUnsupportedFiles
        )
        val showPreview = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_PREVIEW_FILES,
            AppDefaults.Browser.showPreviewFiles
        )
        val showHidden = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_HIDDEN_FILES_AND_FOLDERS,
            AppDefaults.Browser.showHiddenFilesAndFolders
        )
        val showChip = prefs.getBoolean(
            AppPreferenceKeys.BROWSER_SHOW_FILE_ICON_CHIP_BACKGROUND,
            AppDefaults.Browser.showFileIconChipBackground
        )
        val favorites = readPlaylistLibraryState(prefs).favorites.map { it.source }.toHashSet()
        val activeSource = callbacks.currentActiveSourceId()
        val query = searchQuery.trim()

        val rows: List<RemoteRow>
        val canUp: Boolean
        val displayPath: String
        val pathKey: String
        val pathIconRes: Int

        when (mode) {
            Mode.SMB -> {
                val creds = currentSmbCredsSpec() ?: return
                val sharePicker = smbShare.isBlank()
                val basePath = if (sharePicker) "" else normalizeSmbPathForShare(smbSubPath).orEmpty()
                rows = smbEntries
                    .filter { entry ->
                        shouldShowRemoteBrowserEntry(
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            supportedExtensions = supportedExtensions,
                            showUnsupportedFiles = showUnsupported,
                            showPreviewFiles = showPreview,
                            showHiddenFilesAndFolders = showHidden,
                            isHiddenHint = entry.isHidden
                        )
                    }
                    .filter { query.isEmpty() || matchesBrowserSearchQuery(it.name, query) }
                    .map { entry ->
                        val spec = if (sharePicker) {
                            creds.copy(share = entry.name, path = null)
                        } else {
                            buildSmbEntrySourceSpec(creds.copy(share = smbShare), joinSmbRelativePath(basePath, entry.name))
                        }
                        val sourceId = buildSmbSourceId(spec)
                        RemoteRow(
                            key = if (sharePicker) "share:${entry.name}" else "entry:${joinSmbRelativePath(basePath, entry.name)}:${entry.isDirectory}",
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            isShare = sharePicker,
                            sizeBytes = if (entry.isDirectory || sharePicker) null else entry.sizeBytes,
                            sourceId = sourceId,
                            requestUri = buildSmbRequestUri(spec),
                            smbEntrySpec = spec
                        )
                    }
                canUp = smbSubPath.isNotBlank() || (smbAllowHostShareNav && smbShare.isNotBlank())
                displayPath = currentSmbDisplayPath()
                pathKey = smbCacheKey()
                pathIconRes = R.drawable.ic_smb_share
            }
            Mode.HTTP -> {
                rows = httpEntries
                    .filter { entry ->
                        shouldShowRemoteBrowserEntry(
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            supportedExtensions = supportedExtensions,
                            showUnsupportedFiles = showUnsupported,
                            showPreviewFiles = showPreview,
                            showHiddenFilesAndFolders = showHidden
                        )
                    }
                    .filter { query.isEmpty() || matchesBrowserSearchQuery(it.name, query) }
                    .map { entry ->
                        RemoteRow(
                            key = entry.sourceId,
                            name = entry.name,
                            isDirectory = entry.isDirectory,
                            isShare = false,
                            sizeBytes = null,
                            sourceId = entry.sourceId,
                            requestUri = appendHttpDisplayNameFragment(entry.requestUrl, entry.name),
                            httpEntry = entry
                        )
                    }
                val spec = httpSpec ?: return
                canUp = canNavigateUpHttp(normalizeHttpDirectoryPath(spec.path), httpRootPath)
                displayPath = currentHttpDisplayPath()
                pathKey = httpCacheKey()
                pathIconRes = R.drawable.ic_world_code
            }
            Mode.NONE -> return
        }
        currentRows = rows

        val uiItems = buildList {
            if (canUp) {
                add(
                    BrowserEntryUiItem(
                        key = PARENT_KEY,
                        title = "..",
                        subtitle = "Parent directory",
                        kind = BrowserEntryKind.PARENT_DIRECTORY,
                        isRemote = true
                    )
                )
            }
            if (query.isNotEmpty() && rows.isEmpty()) {
                add(
                    BrowserEntryUiItem(
                        key = "search-empty",
                        title = "No results",
                        subtitle = "No entries match \"$query\"",
                        kind = BrowserEntryKind.SEARCH_EMPTY,
                        isRemote = true
                    )
                )
            }
            rows.forEach { row ->
                val visualKind = if (row.isShare) {
                    BrowserRemoteEntryVisualKind.Directory
                } else {
                    browserRemoteEntryVisualKind(
                        name = row.name,
                        isDirectory = row.isDirectory,
                        supportedExtensions = supportedExtensions,
                        decoderExtensionArtworkHints = decoderHints
                    )
                }
                val kind = when {
                    row.isShare -> BrowserEntryKind.SMB_SHARE
                    row.isDirectory -> BrowserEntryKind.DIRECTORY
                    visualKind == BrowserRemoteEntryVisualKind.ArchiveFile -> BrowserEntryKind.ARCHIVE
                    visualKind == BrowserRemoteEntryVisualKind.TrackedFile -> BrowserEntryKind.TRACKED
                    visualKind == BrowserRemoteEntryVisualKind.GameFile -> BrowserEntryKind.GAME
                    visualKind == BrowserRemoteEntryVisualKind.TextFile -> BrowserEntryKind.PREVIEW_TEXT
                    visualKind == BrowserRemoteEntryVisualKind.ImageFile -> BrowserEntryKind.PREVIEW_IMAGE
                    visualKind == BrowserRemoteEntryVisualKind.AudioFile ||
                        visualKind == BrowserRemoteEntryVisualKind.VideoFile -> BrowserEntryKind.AUDIO
                    else -> BrowserEntryKind.UNSUPPORTED
                }
                val subtitle = when {
                    row.isShare -> "Share"
                    row.isDirectory -> "Folder"
                    browserArchiveCapabilityForName(row.name) != BrowserArchiveCapability.None -> {
                        if (row.sizeBytes != null) "Archive \u2022 ${formatFileSize(row.sizeBytes)}" else "Archive"
                    }
                    else -> {
                        val format = inferBrowserFormatLabel(row.name)
                        if (row.sizeBytes != null) "$format \u2022 ${formatFileSize(row.sizeBytes)}" else format
                    }
                }
                add(
                    BrowserEntryUiItem(
                        key = row.key,
                        title = row.name,
                        subtitle = subtitle,
                        kind = kind,
                        isPlaying = !row.isDirectory && !row.isShare && activeSource == row.sourceId,
                        isFavorite = favorites.contains(row.sourceId),
                        isRemote = true
                    )
                )
            }
        }

        fragment.submitDirectory(
            pathKey = pathKey,
            title = "File Browser",
            entries = uiItems,
            restoreScroll = restoreScroll,
            transition = transition,
            forceAppearAnimation = false,
            showFileIconChipBackground = showChip,
            displayPath = displayPath,
            storageLabelOverride = "File Browser",
            pathIconRes = pathIconRes
        )
    }

    private fun rowFor(item: BrowserEntryUiItem): RemoteRow? = currentRows.firstOrNull { it.key == item.key }

    fun onOpenOrPlay(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        if (item.kind == BrowserEntryKind.PARENT_DIRECTORY) {
            return navigateUp()
        }
        val row = rowFor(item) ?: return true
        when {
            row.isShare -> {
                smbShare = row.name
                smbSubPath = ""
                loadCurrent(forceReload = false, transition = BrowserTransitionDirection.FORWARD)
            }
            row.isDirectory -> {
                if (mode == Mode.SMB) {
                    val base = normalizeSmbPathForShare(smbSubPath).orEmpty()
                    smbSubPath = joinSmbRelativePath(base, row.name)
                    loadCurrent(forceReload = false, transition = BrowserTransitionDirection.FORWARD)
                } else {
                    val parsed = row.httpEntry?.let { parseHttpSourceSpecFromInput(it.requestUrl) } ?: return true
                    httpSpec = parsed.copy(
                        path = normalizeHttpDirectoryPath(parsed.path),
                        username = sessionUsername,
                        password = sessionPassword
                    )
                    loadCurrent(forceReload = false, transition = BrowserTransitionDirection.FORWARD)
                }
            }
            isSupportedPlaylistFileName(row.name) -> downloadAndRun(row) { file ->
                callbacks.onOpenCachedPlaylist(file)
            }
            browserPreviewKindForName(row.name) == FilePreviewKind.Text -> downloadAndRun(row) { file ->
                val content = withContext(Dispatchers.IO) { readTextPreviewContent(file) }
                if (content != null) {
                    fragmentProvider()?.openTextPreviewContent(row.name, content)
                } else {
                    toast("Unable to preview text file")
                }
            }
            browserPreviewKindForName(row.name) == FilePreviewKind.Image -> downloadAndRun(row) { file ->
                fragmentProvider()?.openImagePreviewFile(row.name, file)
            }
            browserArchiveCapabilityForName(row.name) == BrowserArchiveCapability.Browsable -> {
                downloadAndRun(row, cancelToast = "Archive open cancelled") { file ->
                    callbacks.onOpenCachedArchive(file)
                }
            }
            browserArchiveCapabilityForName(row.name) == BrowserArchiveCapability.KnownUnsupported -> {
                toast("Archive format not supported yet")
            }
            item.kind == BrowserEntryKind.UNSUPPORTED -> {
                callbacks.onPlayWith(row.name) { core ->
                    callbacks.onOpenRemoteSource(row.requestUri, false, row.name, core)
                }
            }
            else -> callbacks.onOpenRemoteSource(row.requestUri, false, row.name)
        }
        return true
    }

    fun onShowEntryMenu(item: BrowserEntryUiItem, anchor: View): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        val treatAsContainer = row.isShare || row.isDirectory
        val isUnsupported = item.kind == BrowserEntryKind.UNSUPPORTED
        val isArchive = browserArchiveCapabilityForName(row.name) != BrowserArchiveCapability.None
        val isPreview = browserPreviewKindForName(row.name) != null
        val isPlaylist = isSupportedPlaylistFileName(row.name)
        val isTrack = !treatAsContainer && !isArchive && !isPreview && !isPlaylist

        val entries = buildList<SiliconPopupMenu.Entry> {
            add(
                SiliconPopupMenu.Entry.Action(
                    label = when {
                        treatAsContainer -> "Open"
                        isUnsupported -> "Play with..."
                        else -> "Play"
                    },
                    iconRes = when {
                        treatAsContainer -> R.drawable.ic_folder_open
                        isUnsupported -> R.drawable.ic_tune
                        else -> R.drawable.ic_play_arrow
                    }
                ) {
                    if (isUnsupported) {
                        callbacks.onPlayWith(row.name) { core ->
                            callbacks.onOpenRemoteSource(row.requestUri, false, row.name, core)
                        }
                    } else {
                        onOpenOrPlay(item)
                    }
                }
            )
            if (!treatAsContainer && !isUnsupported && !isPlaylist) {
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Play with...",
                        iconRes = R.drawable.ic_tune
                    ) {
                        callbacks.onPlayWith(row.name) { core ->
                            callbacks.onOpenRemoteSource(row.requestUri, false, row.name, core)
                        }
                    }
                )
            }
            if (isTrack) {
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Add to playlist...",
                        iconRes = R.drawable.ic_playlist_add
                    ) {
                        callbacks.onAddToPlaylist(row.sourceId, row.name)
                    }
                )
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (item.isFavorite) "Remove from favorites" else "Add to favorites",
                        iconRes = if (item.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        tintIconPrimary = true
                    ) {
                        callbacks.onToggleFavorite(row.sourceId, row.name)
                    }
                )
            }
            if (!row.isShare) {
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = if (treatAsContainer) "Pin folder to home" else "Pin file to home",
                        iconRes = R.drawable.ic_home
                    ) {
                        callbacks.onPinHome(row.sourceId, treatAsContainer, if (treatAsContainer) row.name else null)
                    }
                )
                add(
                    SiliconPopupMenu.Entry.Action(
                        label = "Details",
                        iconRes = R.drawable.ic_info
                    ) {
                        showInfoForRows(listOf(row))
                    }
                )
            }
            add(
                SiliconPopupMenu.Entry.Action(
                    label = "Select",
                    iconRes = R.drawable.ic_check_circle
                ) {
                    fragmentProvider()?.enterSelectionModeForExternal(item)
                }
            )
        }
        SiliconPopupMenu.show(anchor, entries)
        return true
    }

    fun onShowSelectionActions(items: List<BrowserEntryUiItem>, anchor: View): Boolean {
        if (!isActive) return false
        val rows = items.mapNotNull(::rowFor)
        val fileRows = rows.filter { !it.isDirectory && !it.isShare }
        val playableRows = fileRows.filter { browserArchiveCapabilityForName(it.name) == BrowserArchiveCapability.None }
        val singlePlayable = playableRows.singleOrNull()
        val singleAny = rows.singleOrNull()

        val entries = listOf(
            SiliconPopupMenu.Entry.Action(
                label = "Play",
                iconRes = R.drawable.ic_play_arrow,
                enabled = singlePlayable != null
            ) {
                singlePlayable?.let {
                    fragmentProvider()?.exitSelectionMode()
                    callbacks.onOpenRemoteSource(it.requestUri, false, it.name)
                }
            },
            SiliconPopupMenu.Entry.Action(
                label = "Play as cached",
                iconRes = R.drawable.ic_save,
                enabled = singlePlayable != null
            ) {
                singlePlayable?.let {
                    fragmentProvider()?.exitSelectionMode()
                    callbacks.onOpenRemoteSource(it.requestUri, true, it.name)
                }
            },
            SiliconPopupMenu.Entry.Action(
                label = if (fileRows.size == 1) "Download file" else "Download files",
                iconRes = R.drawable.ic_link,
                enabled = fileRows.isNotEmpty()
            ) {
                downloadForExport(fileRows)
            },
            SiliconPopupMenu.Entry.Action(
                label = singleAny?.let {
                    if (it.isDirectory || it.isShare) "Pin folder to home" else "Pin file to home"
                } ?: "Pin to home",
                iconRes = R.drawable.ic_home,
                enabled = singleAny != null
            ) {
                singleAny?.let { row ->
                    val isFolder = row.isDirectory || row.isShare
                    callbacks.onPinHome(row.sourceId, isFolder, if (isFolder) row.name else null)
                }
            },
            SiliconPopupMenu.Entry.Action(
                label = "Info",
                iconRes = R.drawable.ic_info,
                enabled = rows.isNotEmpty()
            ) {
                showInfoForRows(rows)
            }
        )
        SiliconPopupMenu.show(anchor, entries, minWidthDp = 180)
        return true
    }

    fun onToggleFavorite(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        if (!row.isDirectory && !row.isShare) {
            callbacks.onToggleFavorite(row.sourceId, row.name)
        }
        return true
    }

    fun onPinHome(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        val isFolder = row.isDirectory || row.isShare
        callbacks.onPinHome(row.sourceId, isFolder, if (isFolder) row.name else null)
        return true
    }

    fun onDetails(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        showInfoForRows(listOf(row))
        return true
    }

    fun onAddToPlaylist(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        if (!row.isDirectory && !row.isShare) callbacks.onAddToPlaylist(row.sourceId, row.name)
        return true
    }

    fun onPlayWith(item: BrowserEntryUiItem): Boolean {
        if (!isActive) return false
        val row = rowFor(item) ?: return true
        callbacks.onPlayWith(row.name) { core ->
            callbacks.onOpenRemoteSource(row.requestUri, false, row.name, core)
        }
        return true
    }

    fun updateFavoriteState(sourceId: String, isFavorite: Boolean) {
        if (!isActive) return
        val row = currentRows.firstOrNull { it.sourceId == sourceId } ?: return
        fragmentProvider()?.updateFavoriteState(row.key, isFavorite)
    }

    private fun showInfoForRows(rows: List<RemoteRow>) {
        if (rows.isEmpty()) return
        val networkNodes = runCatching { readNetworkNodes(prefs()) }.getOrDefault(emptyList())
        val infoEntries = rows.map { row ->
            BrowserInfoEntry(
                name = row.name,
                isDirectory = row.isDirectory || row.isShare,
                sizeBytes = row.sizeBytes
            )
        }
        val pathLabel: String
        val hostLabel: String
        when (mode) {
            Mode.SMB -> {
                val creds = currentSmbCredsSpec() ?: return
                val displayHost = resolveSmbDisplayHost(creds.host, networkNodes)
                pathLabel = if (rows.size == 1) {
                    val row = rows.single()
                    val spec = row.smbEntrySpec ?: creds.copy(share = smbShare, path = normalizeSmbPathForShare(smbSubPath))
                    buildSmbDisplayUri(spec, networkNodes)
                } else {
                    buildSmbDisplayUri(
                        creds.copy(share = smbShare, path = normalizeSmbPathForShare(smbSubPath)),
                        networkNodes
                    )
                }
                hostLabel = buildString {
                    append(displayHost)
                    if (smbShare.isNotBlank()) {
                        append('/')
                        append(decodePercentEncodedForDisplay(smbShare) ?: smbShare)
                    }
                }
            }
            Mode.HTTP -> {
                val spec = httpSpec ?: return
                pathLabel = currentHttpDisplayPath()
                hostLabel = spec.host
            }
            Mode.NONE -> return
        }
        val fields = buildBrowserInfoFields(
            entries = infoEntries,
            path = pathLabel,
            storageOrHostLabel = "Host",
            storageOrHost = hostLabel
        )
        TrackInfoXmlDialog.show(
            context = activity,
            sections = listOf(TrackInfoXmlDialog.InfoSection("Details", fields.map { it.label to it.value })),
            title = "Info"
        )
    }

    private fun dismissRemoteDownloadProgress(handle: FloatingRemoteDownloadProgressHandle? = null) {
        if (handle == null) {
            remoteDownloadProgressHandle?.dialog?.dismiss()
            remoteDownloadProgressHandle = null
            return
        }
        if (remoteDownloadProgressHandle === handle) {
            handle.dialog.dismiss()
            remoteDownloadProgressHandle = null
        }
    }

    private suspend fun downloadRemoteRow(
        row: RemoteRow,
        index: Int,
        total: Int,
        handle: FloatingRemoteDownloadProgressHandle
    ): RemoteDownloadResult {
        fun update(state: RemoteLoadUiState?) {
            if (remoteDownloadProgressHandle === handle) {
                handle.update(index, total, row.name, state, ::formatByteCount, ::decodePercentEncodedForDisplay)
            }
        }
        update(null)
        val onStatus: suspend (RemoteLoadUiState) -> Unit = { state -> update(state) }
        return when (mode) {
            Mode.SMB -> {
                val spec = row.smbEntrySpec
                if (spec == null) RemoteDownloadResult(file = null, errorMessage = "Unable to download file")
                else downloadSmbSourceToCache(activity, row.sourceId, spec, onStatus)
            }
            Mode.HTTP -> {
                val entry = row.httpEntry
                if (entry == null) RemoteDownloadResult(file = null, errorMessage = "Unable to download file")
                else downloadRemoteUrlToCache(
                    activity,
                    row.sourceId,
                    stripUrlFragment(entry.requestUrl),
                    onStatus
                )
            }
            Mode.NONE -> RemoteDownloadResult(file = null, errorMessage = "Unable to download file")
        }
    }

    private fun downloadAndRun(
        row: RemoteRow,
        cancelToast: String? = null,
        onReady: suspend (File) -> Unit
    ) {
        downloadJob?.cancel()
        dismissRemoteDownloadProgress()
        downloadJob = activity.lifecycleScope.launch {
            val handle = showFloatingRemoteDownloadProgressDialog(activity) { downloadJob?.cancel() }
            remoteDownloadProgressHandle = handle
            try {
                val result = downloadRemoteRow(row, 1, 1, handle)
                dismissRemoteDownloadProgress(handle)
                if (result.cancelled) {
                    cancelToast?.let(::toast)
                    return@launch
                }
                val file = result.file
                if (file != null && file.exists()) {
                    onReady(file)
                } else {
                    toast(result.errorMessage ?: "Download failed")
                }
            } catch (cancelled: CancellationException) {
                dismissRemoteDownloadProgress(handle)
                cancelToast?.let(::toast)
                throw cancelled
            } catch (_: Exception) {
                dismissRemoteDownloadProgress(handle)
                toast("Unable to download file")
            } finally {
                dismissRemoteDownloadProgress(handle)
            }
        }
    }

    private fun downloadForExport(rows: List<RemoteRow>) {
        if (rows.isEmpty()) return
        downloadJob?.cancel()
        dismissRemoteDownloadProgress()
        downloadJob = activity.lifecycleScope.launch {
            val handle = showFloatingRemoteDownloadProgressDialog(activity) { downloadJob?.cancel() }
            remoteDownloadProgressHandle = handle
            try {
                val downloaded = mutableListOf<File>()
                for ((index, row) in rows.withIndex()) {
                    val result = downloadRemoteRow(row, index + 1, rows.size, handle)
                    if (result.cancelled) {
                        dismissRemoteDownloadProgress(handle)
                        toast("Download cancelled")
                        return@launch
                    }
                    result.file?.takeIf { it.exists() }?.let(downloaded::add)
                }
                dismissRemoteDownloadProgress(handle)
                if (downloaded.isEmpty()) {
                    toast("Unable to download selected file(s)")
                } else {
                    fragmentProvider()?.launchExportFiles(downloaded)
                }
            } catch (cancelled: CancellationException) {
                dismissRemoteDownloadProgress(handle)
                toast("Download cancelled")
                throw cancelled
            } catch (_: Exception) {
                dismissRemoteDownloadProgress(handle)
                toast("Download failed")
            } finally {
                dismissRemoteDownloadProgress(handle)
            }
        }
    }

    private fun canNavigateUpHttp(currentPath: String, rootPath: String): Boolean {
        val normCurrent = normalizeHttpDirectoryPath(currentPath)
        val normRoot = normalizeHttpDirectoryPath(rootPath)
        return normCurrent != normRoot && normCurrent.startsWith(normRoot)
    }

    private fun appendHttpDisplayNameFragment(sourceUrl: String, displayName: String): String {
        val cleaned = sourceUrl.substringBefore('#')
        val encoded = displayName.trim().takeIf { it.isNotEmpty() } ?: return cleaned
        return "$cleaned#name=$encoded"
    }

    private fun cancelJobs() {
        activeJob?.cancel()
        activeJob = null
        activeLoadKey = null
        hasLoadedCurrentKey = null
        lastLoadFailed = false
        downloadJob?.cancel()
        downloadJob = null
        dismissRemoteDownloadProgress()
        authDialog?.dismiss()
        authDialog = null
        loadSequence += 1
    }

    private fun prefs() = activity.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)

    private fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val PARENT_KEY = "__remote_parent__"
    }
}
