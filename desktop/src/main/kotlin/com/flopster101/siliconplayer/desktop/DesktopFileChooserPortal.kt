package com.flopster101.siliconplayer.desktop

import com.flopster101.siliconplayer.mpris.DBUS_INTERFACE
import com.flopster101.siliconplayer.mpris.DBUS_PATH
import com.flopster101.siliconplayer.mpris.DBUS_SERVICE
import com.flopster101.siliconplayer.mpris.DbusConnection
import com.flopster101.siliconplayer.mpris.DbusException
import com.flopster101.siliconplayer.mpris.DbusMessage
import com.flopster101.siliconplayer.mpris.DbusSessionBus
import com.flopster101.siliconplayer.mpris.DbusValue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * XDG desktop portal `FileChooser` client.
 *
 * The portal answers on a request object tied to the caller's bus connection, so the connection
 * stays open until the dialog closes. Platforms without a portal report [Result.Unavailable] so the
 * caller can fall back to a dialog of its own.
 */
internal object DesktopFileChooserPortal {
    private const val SERVICE = "org.freedesktop.portal.Desktop"
    private const val PATH = "/org/freedesktop/portal/desktop"
    private const val FILE_CHOOSER = "org.freedesktop.portal.FileChooser"
    private const val REQUEST = "org.freedesktop.portal.Request"
    private const val RESPONSE_TIMEOUT_MS = 600_000L

    private val tokenCounter = AtomicLong()

    /** What a dialog came back with, so a cancel never reads as "no portal here". */
    sealed interface Result {
        data class Picked(val file: File) : Result
        data object Cancelled : Result
        data object Unavailable : Result
    }

    fun openFile(
        title: String,
        filters: List<DesktopFileFilter> = emptyList(),
        currentFolder: File? = null
    ): Result = runDialog(
        member = "OpenFile",
        title = title,
        suggestedName = null,
        filters = filters,
        currentFolder = currentFolder,
        directoriesOnly = false
    )

    fun saveFile(
        title: String,
        suggestedName: String,
        filters: List<DesktopFileFilter> = emptyList(),
        currentFolder: File? = null
    ): Result = runDialog(
        member = "SaveFile",
        title = title,
        suggestedName = suggestedName,
        filters = filters,
        currentFolder = currentFolder,
        directoriesOnly = false
    )

    fun selectFolder(title: String, currentFolder: File? = null): Result = runDialog(
        member = "OpenFile",
        title = title,
        suggestedName = null,
        filters = emptyList(),
        currentFolder = currentFolder,
        directoriesOnly = true
    )

    private fun runDialog(
        member: String,
        title: String,
        suggestedName: String?,
        filters: List<DesktopFileFilter>,
        currentFolder: File?,
        directoriesOnly: Boolean
    ): Result {
        val connection = DbusSessionBus.connectForPortals()?.connection ?: return Result.Unavailable
        val modal = DesktopWindowHandle.beginModal()
        val parentWindow = modal.parentWindow
        return try {
            val handle = requestHandle(
                connection,
                parentWindow,
                member,
                title,
                suggestedName,
                filters,
                currentFolder,
                directoriesOnly
            ) ?: return Result.Unavailable
            val response = connection.waitForSignal(handle, REQUEST, "Response", RESPONSE_TIMEOUT_MS)
                ?: return Result.Cancelled
            when ((response.body.getOrNull(0) as? DbusValue.Uint32Value)?.value?.toInt() ?: 1) {
                0 -> pickedFile(response) ?: Result.Cancelled
                1 -> Result.Cancelled
                else -> Result.Unavailable
            }
        } catch (_: DbusException) {
            Result.Unavailable
        } catch (_: IOException) {
            Result.Unavailable
        } finally {
            runCatching { modal.close() }
            runCatching { connection.close() }
        }
    }

    private fun requestHandle(
        connection: DbusConnection,
        parentWindow: String,
        member: String,
        title: String,
        suggestedName: String?,
        filters: List<DesktopFileFilter>,
        currentFolder: File?,
        directoriesOnly: Boolean
    ): String? {
        // The response arrives as a signal, so the match rule has to be in place first.
        connection.call(
            DBUS_SERVICE,
            DBUS_PATH,
            DBUS_INTERFACE,
            "AddMatch",
            listOf(
                DbusValue.StringValue("type='signal',interface='$REQUEST',member='Response'")
            )
        )
        // Modal without a real parent makes KDE cancel the dialog before it is shown.
        val options = mutableListOf<Pair<String, DbusValue>>(
            "handle_token" to DbusValue.StringValue(nextToken())
        )
        if (parentWindow.isNotEmpty()) {
            options += "modal" to DbusValue.BoolValue(true)
        }
        if (directoriesOnly) {
            options += "directory" to DbusValue.BoolValue(true)
        } else {
            options += "multiple" to DbusValue.BoolValue(false)
            suggestedName?.let { options += "current_name" to DbusValue.StringValue(it) }
            filters.toPortalOption()?.let { options += "filters" to it }
            currentFolder?.let { options += "current_folder" to dbusByteArray(it.absolutePath) }
        }
        val reply = connection.call(
            SERVICE,
            PATH,
            FILE_CHOOSER,
            member,
            listOf(
                DbusValue.StringValue(parentWindow),
                DbusValue.StringValue(title),
                dbusSvArray(options)
            )
        )
        return (reply.firstOrNull() as? DbusValue.ObjectPathValue)?.value
    }

    private fun pickedFile(response: DbusMessage): Result? {
        val results = response.body.getOrNull(1) as? DbusValue.ArrayValue ?: return null
        val uris = results.items
            .filterIsInstance<DbusValue.DictEntryValue>()
            .firstOrNull { it.key == "uris" }
            ?.value as? DbusValue.VariantValue ?: return null
        val uriArray = uris.value as? DbusValue.ArrayValue ?: return null
        val uri = uriArray.items.filterIsInstance<DbusValue.StringValue>().firstOrNull()?.value
            ?: return null
        val path = portalUriToPath(uri) ?: return null
        return Result.Picked(File(path))
    }

    private fun List<DesktopFileFilter>.toPortalOption(): DbusValue? {
        if (isEmpty()) return null
        // a(sa(us)): each filter is a name plus rules, where 0 is a glob and 1 a MIME type.
        val entries = map { filter ->
            DbusValue.StructValue(
                listOf(
                    DbusValue.StringValue(filter.label),
                    DbusValue.ArrayValue(
                        "(us)",
                        filter.globs.map { glob ->
                            DbusValue.StructValue(
                                listOf(DbusValue.Uint32Value(0), DbusValue.StringValue(glob))
                            )
                        }
                    )
                )
            )
        }
        return DbusValue.ArrayValue("(sa(us))", entries)
    }

    private fun dbusSvArray(entries: List<Pair<String, DbusValue>>): DbusValue =
        DbusValue.ArrayValue(
            "{sv}",
            entries.map { (key, value) ->
                DbusValue.DictEntryValue(key, DbusValue.VariantValue(value))
            }
        )

    private fun dbusByteArray(path: String): DbusValue =
        DbusValue.ArrayValue(
            "y",
            (path.toByteArray(Charsets.UTF_8) + 0.toByte()).map { DbusValue.ByteValue(it.toInt() and 0xFF) }
        )

    private fun nextToken(): String =
        "siliconplayer_" + System.nanoTime().toString(36) + "_" + tokenCounter.incrementAndGet()
}

/** Turns a `file://` result into a path, dropping the host the portal leaves in. */
internal fun portalUriToPath(uri: String): String? {
    if (!uri.startsWith("file://")) return null
    return percentDecode("/" + uri.removePrefix("file://").substringAfter('/', ""))
}

internal fun percentDecode(value: String): String {
    if ('%' !in value) return value
    val out = ByteArrayOutputStream(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val hex = value.substring(index + 1, index + 3).toIntOrNull(16)
            if (hex != null) {
                out.write(hex)
                index += 3
                continue
            }
        }
        out.write(char.toString().toByteArray(Charsets.UTF_8))
        index++
    }
    return String(out.toByteArray(), Charsets.UTF_8)
}

/** An extension filter shown in a desktop dialog. */
internal data class DesktopFileFilter(val label: String, val extensions: List<String>) {
    /** The portal matches on glob patterns, so extensions are re-spelled as `*.ext`. */
    val globs: List<String> get() = extensions.map { if (it == "*") "*" else "*.$it" }
}
