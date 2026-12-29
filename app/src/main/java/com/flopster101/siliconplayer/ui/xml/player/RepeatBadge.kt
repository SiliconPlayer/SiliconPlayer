package com.flopster101.siliconplayer.ui.xml.player

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.flopster101.siliconplayer.RepeatMode

internal fun bindRepeatBadge(mode: RepeatMode, badge: View, text: TextView, playlistIcon: View) {
    val playlist = mode == RepeatMode.Playlist
    badge.isVisible = mode != RepeatMode.None
    text.isVisible = !playlist
    playlistIcon.isVisible = playlist
    text.text = when (mode) {
        RepeatMode.Track -> "1"
        RepeatMode.Subtune -> "ST"
        RepeatMode.LoopPoint -> "LP"
        RepeatMode.None, RepeatMode.Playlist -> ""
    }
}
