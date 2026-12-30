package com.flopster101.siliconplayer.ui.xml.shell

internal fun shouldDrawXmlPlayerBackground(
    playerExpanded: Boolean,
    collapseDragInProgress: Boolean
): Boolean = !playerExpanded || collapseDragInProgress
