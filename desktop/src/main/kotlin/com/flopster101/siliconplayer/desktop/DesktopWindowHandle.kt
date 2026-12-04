package com.flopster101.siliconplayer.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.awt.Component
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.SwingUtilities

internal class ModalBlock(
    val parentWindow: String,
    private val onClose: () -> Unit
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            onClose()
        }
    }
}

/**
 * Tracks the active desktop window, resolves its X11 id for portal `parent_window`, and exposes
 * [isModalBlocked] so the Compose root can dim and block input while an out-of-process portal
 * dialog is open (Swing glass panes sit behind Skiko's heavyweight canvas).
 */
internal object DesktopWindowHandle {
    @Volatile
    private var appWindow: Window? = null
    private val modalDepth = AtomicInteger(0)

    var isModalBlocked by mutableStateOf(false)
        private set

    fun install(window: Window) {
        appWindow = window
    }

    fun clear() {
        appWindow = null
    }

    fun currentWindow(): Window? = appWindow?.takeIf { it.isShowing }

    private fun parentWindow(): String {
        val window = resolveTargetWindow() ?: return ""
        if (SwingUtilities.isEventDispatchThread()) {
            return x11ParentWindow(window)
        }
        var result = ""
        runCatching {
            SwingUtilities.invokeAndWait {
                result = x11ParentWindow(window)
            }
        }
        return result
    }

    fun beginModal(): ModalBlock {
        if (modalDepth.incrementAndGet() > 0) {
            isModalBlocked = true
        }
        val parent = parentWindow()
        return ModalBlock(parent) {
            if (modalDepth.decrementAndGet() <= 0) {
                modalDepth.set(0)
                isModalBlocked = false
            }
        }
    }

    private fun resolveTargetWindow(): Window? {
        val direct = appWindow?.takeIf { it.isShowing }
        if (direct != null) return direct
        return runCatching {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().focusedWindow
                ?: Window.getWindows().lastOrNull { it.isShowing }
        }.getOrNull()
    }
}

/**
 * X11 window id for [window], formatted the way the desktop portal expects it.
 *
 * AWT never exposes the native id, but its peer is an `XBaseWindow` on Linux. Resolving it needs
 * reflective access to the peer and to that internal class, hence the opens flags in the build.
 */
private fun x11ParentWindow(window: Window): String {
    if (!System.getProperty("os.name", "").startsWith("Linux")) return ""
    return runCatching {
        val peerField = Component::class.java.getDeclaredField("peer")
        if (!peerField.trySetAccessible()) return@runCatching ""
        val peer = peerField.get(window) ?: return@runCatching ""
        val getter = Class.forName("sun.awt.X11.XBaseWindow").getMethod("getWindow")
        if (!getter.trySetAccessible()) return@runCatching ""
        val xid = getter.invoke(peer) as? Long ?: return@runCatching ""
        if (xid <= 0) "" else "x11:${xid.toString(16)}"
    }.getOrDefault("")
}
