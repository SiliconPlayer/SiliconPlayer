package com.flopster101.siliconplayer.desktop

import java.awt.Component
import java.awt.Window

/**
 * X11 window id for the app window, formatted the way the desktop portal expects it.
 *
 * AWT never exposes the native id, but its peer is an `XBaseWindow` on Linux. Resolving it needs
 * reflective access to the peer and to that internal class, hence the opens flags in the build.
 * When they are unavailable (or this is not X11), the id stays empty and the portal dialog is
 * simply not modal.
 */
internal object DesktopWindowHandle {
    @Volatile
    private var window: Window? = null
    @Volatile
    private var handle: String? = null

    fun install(window: Window) {
        this.window = window
        handle = null
    }

    fun clear() {
        window = null
        handle = null
    }

    fun parentWindow(): String {
        handle?.let { return it }
        val resolved = window?.let(::x11ParentWindow).orEmpty()
        // The peer may not exist yet during startup, so only cache a successful lookup.
        if (resolved.isNotEmpty()) handle = resolved
        return resolved
    }
}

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
