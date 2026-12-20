package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.LinkedHashMap
import java.util.Locale

private const val NETWORK_CREDENTIALS_STORE_VERSION = 1
private const val NETWORK_CREDENTIALS_FILE_NAME = "credentials.json"
private const val NETWORK_CREDENTIALS_HTTP_ROOT_SCOPE = "/"

internal fun networkCredentialsFile(configDir: File): File =
    File(configDir, NETWORK_CREDENTIALS_FILE_NAME)

private data class StoredNetworkCredential(
    val username: String?,
    val password: String?
)

internal object NetworkCredentialStore {
    private val lock = Any()
    private var loaded = false
    private var modelJson: String = """{"version":1,"smb":[],"http":[]}"""

    fun transportCredentials(): String = synchronized(lock) {
        ensureLoadedLocked()
        modelJson
    }

    fun remember(spec: SmbSourceSpec, username: String? = spec.username, password: String? = spec.password) {
        synchronized(lock) {
            ensureLoadedLocked()
            modelJson = SiliconCoreBridge.credentialsRememberSmb(
                modelJson,
                smbSpecToJson(spec),
                username?.trim().takeUnless { it.isNullOrBlank() },
                password?.trim().takeUnless { it.isNullOrBlank() }
            )
            persistLocked()
        }
    }

    fun remember(spec: HttpSourceSpec, username: String? = spec.username, password: String? = spec.password) {
        synchronized(lock) {
            ensureLoadedLocked()
            modelJson = SiliconCoreBridge.credentialsRememberHttp(
                modelJson,
                httpSpecToJson(spec),
                username?.trim().takeUnless { it.isNullOrBlank() },
                password?.trim().takeUnless { it.isNullOrBlank() }
            )
            persistLocked()
        }
    }

    fun applyTo(spec: SmbSourceSpec): SmbSourceSpec {
        val result = synchronized(lock) {
            ensureLoadedLocked()
            SiliconCoreBridge.credentialsApplySmb(modelJson, smbSpecToJson(spec))
        }
        return runCatching {
            val json = JSONObject(result)
            spec.copy(
                host = json.optString("host", spec.host),
                share = json.optString("share", spec.share),
                path = json.optNullableString("path"),
                username = json.optNullableString("username"),
                password = json.optNullableString("password")
            )
        }.getOrElse { spec }
    }

    fun applyTo(spec: HttpSourceSpec): HttpSourceSpec {
        val result = synchronized(lock) {
            ensureLoadedLocked()
            SiliconCoreBridge.credentialsApplyHttp(modelJson, httpSpecToJson(spec))
        }
        return runCatching {
            val json = JSONObject(result)
            spec.copy(
                scheme = json.optString("scheme", spec.scheme),
                host = json.optString("host", spec.host),
                port = json.optInt("port", -1).takeIf { it > 0 },
                path = json.optString("path", spec.path),
                query = json.optNullableString("query"),
                username = json.optNullableString("username"),
                password = json.optNullableString("password")
            )
        }.getOrElse { spec }
    }

    fun resolvedCredentialPair(spec: SmbSourceSpec): Pair<String?, String?>? {
        val resolved = applyTo(spec)
        return credentialPair(resolved.username, resolved.password)
    }

    fun resolvedCredentialPair(spec: HttpSourceSpec): Pair<String?, String?>? {
        val resolved = applyTo(spec)
        return credentialPair(resolved.username, resolved.password)
    }

    private fun credentialPair(username: String?, password: String?): Pair<String?, String?>? {
        val normalizedUsername = username?.trim().takeUnless { it.isNullOrBlank() }
        val normalizedPassword = password?.trim().takeUnless { it.isNullOrBlank() }
        if (normalizedUsername == null && normalizedPassword == null) return null
        return normalizedUsername to normalizedPassword
    }

    fun clearAll() {
        synchronized(lock) {
            ensureLoadedLocked()
            modelJson = SiliconCoreBridge.credentialsClear(modelJson)
            persistLocked()
            // persistLocked rotates the previous credentials into the backup
            // file, so drop both to leave no plaintext behind.
            configDirProvider?.invoke()?.let { deleteStoreFile(networkCredentialsFile(it)) }
        }
    }

    fun rememberFromInput(input: String?) {
        val normalizedInput = input?.trim().takeUnless { it.isNullOrBlank() } ?: return
        parseSmbSourceSpecFromInput(normalizedInput)?.let { spec ->
            rememberIfPresent(spec)
            return
        }
        parseHttpSourceSpecFromInput(normalizedInput)?.let(::rememberIfPresent)
    }

    private fun rememberIfPresent(spec: SmbSourceSpec) {
        if (spec.username.isNullOrBlank() && spec.password.isNullOrBlank()) return
        remember(spec)
    }

    private fun rememberIfPresent(spec: HttpSourceSpec) {
        if (spec.username.isNullOrBlank() && spec.password.isNullOrBlank()) return
        remember(spec)
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        val legacyKey = AppPreferenceKeys.NETWORK_CREDENTIALS_JSON
        val file = configDirProvider?.invoke()?.let { File(it, NETWORK_CREDENTIALS_FILE_NAME) }
        val fileRaw = file?.let { firstParsableJson(readCandidateTexts(it), isObject = true) }
        if (fileRaw != null) {
            modelJson = SiliconCoreBridge.credentialsDecodeJson(fileRaw)
            clearLegacyDomainKey(legacyPrefsOrNull(), legacyKey)
        } else {
            val legacyRaw = legacyPrefsOrNull()?.getString(legacyKey, null)
            if (!legacyRaw.isNullOrBlank()) {
                modelJson = SiliconCoreBridge.credentialsDecodeJson(legacyRaw)
                if (file != null) {
                    writeTextAtomic(file, modelJson)
                    restrictToOwnerLocked(file)
                    clearLegacyDomainKey(legacyPrefsOrNull(), legacyKey)
                }
            } else {
                modelJson = SiliconCoreBridge.credentialsDecodeJson(null)
            }
        }
        SiliconCoreBridge.smbUpdateCredentials(modelJson)
        loaded = true
    }

    private fun legacyPrefsOrNull(): AppPreferences? =
        runCatching { preferencesProvider?.invoke() }.getOrNull()

    private fun persistLocked() {
        SiliconCoreBridge.smbUpdateCredentials(modelJson)
        val file = configDirProvider?.invoke()?.let { File(it, NETWORK_CREDENTIALS_FILE_NAME) }
        if (file != null) {
            writeTextAtomic(file, modelJson)
            restrictToOwnerLocked(file)
        } else {
            prefs().edit().putString(AppPreferenceKeys.NETWORK_CREDENTIALS_JSON, modelJson).apply()
        }
    }

    // Temp and backup copies hold the same secrets as the file itself.
    private fun restrictToOwnerLocked(file: File) {
        listOf(file, File(file.parentFile, "${file.name}.tmp"), File(file.parentFile, "${file.name}.bak"))
            .forEach { sibling ->
                runCatching {
                    sibling.setReadable(false, false)
                    sibling.setReadable(true, true)
                    sibling.setWritable(false, false)
                    sibling.setWritable(true, true)
                    sibling.setExecutable(false, false)
                }
            }
    }

    @Volatile
    var preferencesProvider: (() -> AppPreferences)? = null

    @Volatile
    var configDirProvider: (() -> File)? = null

    private fun prefs(): AppPreferences {
        return preferencesProvider?.invoke()
            ?: error("NetworkCredentialStore preferencesProvider not initialized")
    }
}

internal fun rememberEmbeddedNetworkCredentials(input: String?) {
    NetworkCredentialStore.rememberFromInput(input)
}

internal fun resolveCredentialedSmbSpec(
    input: String,
    credentialHint: String? = null
): SmbSourceSpec? {
    val parsed = parseSmbSourceSpecFromInput(input) ?: return null
    rememberEmbeddedNetworkCredentials(input)
    rememberEmbeddedNetworkCredentials(credentialHint)
    val hinted = credentialHint
        ?.let(::parseSmbSourceSpecFromInput)
        ?.takeIf { hint ->
            hint.host.equals(parsed.host, ignoreCase = true) &&
                hint.share.equals(parsed.share, ignoreCase = true)
        }
    val mergedHint = mergeCredentials(
        existingUsername = parsed.username,
        existingPassword = parsed.password,
        stored = hinted?.let {
            StoredNetworkCredential(
                username = it.username,
                password = it.password
            )
        }
    )
    return NetworkCredentialStore.applyTo(
        parsed.copy(
            username = mergedHint.first,
            password = mergedHint.second
        )
    )
}

internal fun resolveCredentialedHttpSpec(
    input: String,
    credentialHint: String? = null
): HttpSourceSpec? {
    val parsed = parseHttpSourceSpecFromInput(input) ?: return null
    rememberEmbeddedNetworkCredentials(input)
    rememberEmbeddedNetworkCredentials(credentialHint)
    val hinted = credentialHint
        ?.let(::parseHttpSourceSpecFromInput)
        ?.takeIf { hint ->
            hint.scheme.equals(parsed.scheme, ignoreCase = true) &&
                hint.host.equals(parsed.host, ignoreCase = true) &&
                (hint.port ?: -1) == (parsed.port ?: -1)
        }
    val mergedHint = mergeCredentials(
        existingUsername = parsed.username,
        existingPassword = parsed.password,
        stored = hinted?.let {
            StoredNetworkCredential(
                username = it.username,
                password = it.password
            )
        }
    )
    return NetworkCredentialStore.applyTo(
        parsed.copy(
            username = mergedHint.first,
            password = mergedHint.second
        )
    )
}

private fun mergeCredentials(
    existingUsername: String?,
    existingPassword: String?,
    stored: StoredNetworkCredential?
): Pair<String?, String?> {
    val normalizedExistingUsername = existingUsername?.trim().takeUnless { it.isNullOrBlank() }
    val normalizedExistingPassword = existingPassword?.trim().takeUnless { it.isNullOrBlank() }
    val normalizedStoredUsername = stored?.username?.trim().takeUnless { it.isNullOrBlank() }
    val normalizedStoredPassword = stored?.password?.trim().takeUnless { it.isNullOrBlank() }

    if (normalizedStoredUsername == null && normalizedStoredPassword == null) {
        return normalizedExistingUsername to normalizedExistingPassword
    }
    if (normalizedExistingUsername == null && normalizedExistingPassword == null) {
        return normalizedStoredUsername to normalizedStoredPassword
    }
    if (
        normalizedExistingUsername != null &&
        normalizedStoredUsername != null &&
        !normalizedExistingUsername.equals(normalizedStoredUsername, ignoreCase = true)
    ) {
        return normalizedExistingUsername to normalizedExistingPassword
    }
    return (normalizedExistingUsername ?: normalizedStoredUsername) to
        (normalizedExistingPassword ?: normalizedStoredPassword)
}

private fun smbExactKey(spec: SmbSourceSpec): String {
    return "${spec.host.trim().lowercase(Locale.ROOT)}|${spec.share.trim().lowercase(Locale.ROOT)}"
}

private fun smbHostKey(spec: SmbSourceSpec): String {
    return "${spec.host.trim().lowercase(Locale.ROOT)}|"
}

private fun httpAuthorityKey(spec: HttpSourceSpec): String {
    return "${spec.scheme.trim().lowercase(Locale.ROOT)}|${spec.host.trim().lowercase(Locale.ROOT)}|${spec.port ?: -1}"
}

private fun httpDirectoryScope(spec: HttpSourceSpec): String {
    val normalizedPath = normalizeHttpPath(spec.path)
    return if (normalizedPath.endsWith("/")) {
        normalizeHttpDirectoryPath(normalizedPath)
    } else {
        val parent = normalizedPath.substringBeforeLast('/', missingDelimiterValue = "")
        normalizeHttpDirectoryPath(if (parent.isBlank()) "/" else parent)
    }
}

private fun httpScopeMatches(targetScope: String, candidateScope: String): Boolean {
    if (candidateScope == NETWORK_CREDENTIALS_HTTP_ROOT_SCOPE) return true
    return targetScope == candidateScope || targetScope.startsWith(candidateScope)
}
