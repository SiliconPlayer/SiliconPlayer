package com.flopster101.siliconplayer.ui.visualization.gl

import android.content.Context
import android.content.SharedPreferences
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.downloads.downloadFileTo
import com.flopster101.siliconplayer.downloads.extractZipTo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProjectMPack(
    val id: String,
    val label: String,
    val description: String,
    val url: String,
    val sizeLabel: String,
    val requiresTextures: Boolean = false
)

object ProjectMPresetDownloader {
    const val PREF_DOWNLOAD_PROMPT_DISMISSED = "visualization_projectm_download_prompt_dismissed"

    val PACKS = listOf(
        ProjectMPack(
            id = "downloaded_milkdrop_original",
            label = "MilkDrop Original",
            description = "Original Winamp presets + textures (recommended)",
            url = "https://github.com/projectM-visualizer/presets-milkdrop-original/archive/refs/heads/master.zip",
            sizeLabel = "~2 MB + 80 MB textures",
            requiresTextures = true
        ),
        ProjectMPack(
            id = "downloaded_textures",
            label = "MilkDrop Textures",
            description = "Texture pack required by most presets",
            url = "https://github.com/projectM-visualizer/presets-milkdrop-texture-pack/archive/refs/heads/master.zip",
            sizeLabel = "~80 MB",
            requiresTextures = false
        ),
        ProjectMPack(
            id = "downloaded_cream_of_the_crop",
            label = "Cream of the Crop",
            description = "9.8k curated presets by ISOSCELES",
            url = "https://github.com/projectM-visualizer/presets-cream-of-the-crop/archive/refs/heads/master.zip",
            sizeLabel = "~40 MB",
            requiresTextures = true
        ),
        ProjectMPack(
            id = "downloaded_projectm_classic",
            label = "Classic projectM",
            description = "4k presets from projectM < 3.1.12",
            url = "https://github.com/projectM-visualizer/presets-projectm-classic/archive/refs/heads/master.zip",
            sizeLabel = "~15 MB",
            requiresTextures = true
        ),
        ProjectMPack(
            id = "downloaded_en_d",
            label = "En D",
            description = "~50 presets by En D",
            url = "https://github.com/projectM-visualizer/presets-en-d/archive/refs/heads/master.zip",
            sizeLabel = "~1 MB",
            requiresTextures = true
        )
    )

    fun downloadedDir(context: Context, packId: String): File =
        File(context.filesDir, "projectm_packs/$packId")

    fun isDownloaded(context: Context, packId: String): Boolean {
        val dir = downloadedDir(context, packId)
        if (!dir.isDirectory) return false
        // Consider downloaded if contains at least one file
        return dir.listFiles()?.isNotEmpty() == true
    }

    fun downloadedPacks(context: Context): List<ProjectMPack> =
        PACKS.filter { isDownloaded(context, it.id) }

    fun isAnyDownloaded(context: Context): Boolean =
        PACKS.any { isDownloaded(context, it.id) }

    suspend fun download(
        context: Context,
        pack: ProjectMPack,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = downloadedDir(context, pack.id)
        val tmpZip = File(context.cacheDir, "${pack.id}.zip.tmp")
        val tmpDir = File(context.cacheDir, "${pack.id}.extract.tmp")
        try {
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            tmpDir.mkdirs()
            val fetched = downloadFileTo(pack.url, tmpZip) { progress ->
                onProgress(progress.downloadedBytes, progress.totalBytes)
            }
            if (fetched.isFailure) return@withContext Result.failure(fetched.exceptionOrNull()!!)

            extractZipTo(tmpZip, tmpDir)
            tmpZip.delete()

            if (dir.exists()) dir.deleteRecursively()
            dir.parentFile?.mkdirs()
            if (!tmpDir.renameTo(dir)) {
                dir.mkdirs()
                tmpDir.copyRecursively(dir, overwrite = true)
                tmpDir.deleteRecursively()
            }
            Result.success(dir)
        } catch (error: Throwable) {
            runCatching { tmpZip.delete() }
            runCatching { tmpDir.deleteRecursively() }
            Result.failure(error)
        }
    }

    fun remove(context: Context, packId: String) {
        try {
            val dir = downloadedDir(context, packId)
            if (dir.exists()) dir.deleteRecursively()
        } catch (_: Throwable) {}
    }

    fun ensureTexturesForPack(context: Context, packId: String) {
        if (!isDownloaded(context, "downloaded_textures")) return
        val texDir = downloadedDir(context, "downloaded_textures")
        val packDir = downloadedDir(context, packId)
        if (!packDir.isDirectory || !texDir.isDirectory) return
        // Merge textures into pack dir if missing (avoid re-copy)
        texDir.listFiles()?.forEach { src ->
            val dest = File(packDir, src.name)
            if (!dest.exists()) {
                try {
                    if (src.isDirectory) src.copyRecursively(dest, overwrite = false)
                    else src.copyTo(dest)
                } catch (_: Throwable) {}
            }
        }
    }
}
