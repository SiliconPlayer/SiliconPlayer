package com.flopster101.siliconplayer.ui.xml.browser

internal fun isXmlBrowserPathWithinRoot(filePath: String, rootPath: String): Boolean {
    val root = rootPath.trimEnd('/')
    val file = filePath.trimEnd('/')
    if (root.isEmpty()) return file.startsWith('/') || filePath.startsWith('/')
    return file == root || file.startsWith("$root/")
}

internal fun resolveXmlBrowserLocationRoot(
    directoryPath: String,
    locationId: String?,
    storageRoots: List<String>
): String? {
    if (locationId != null && storageRoots.contains(locationId)) return locationId
    return storageRoots.firstOrNull { root -> isXmlBrowserPathWithinRoot(directoryPath, root) }
}

internal fun resolveXmlBrowserUpDirectory(
    currentPath: String,
    rootPath: String
): String? {
    val normalizedCurrent = currentPath.trimEnd('/').ifBlank { "/" }
    val normalizedRoot = rootPath.trimEnd('/').ifBlank { "/" }
    if (normalizedCurrent == normalizedRoot) return null
    val parent = java.io.File(normalizedCurrent).parentFile?.absolutePath
    if (parent == null || !isXmlBrowserPathWithinRoot(parent, normalizedRoot)) {
        return normalizedRoot
    }
    return parent
}
