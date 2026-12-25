package com.example.data

import android.content.Context
import com.example.core.CacheOptimizePolicy
import com.example.core.SafeUtils
import com.example.engine.GeckoEngineManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

/**
 * Measures and removes only unnecessary browser cache files (app cache dirs,
 * safe Gecko temp caches, and in-memory video buffer metadata).
 * Never deletes bookmarks, history, passwords, cookies, downloads, or shortcuts.
 */
object CacheOptimizer {

    private const val TAG = "CacheOptimizer"

    suspend fun measureUnnecessaryCacheBytes(context: Context): Long = withContext(Dispatchers.IO) {
        SafeUtils.safeCall(TAG, 0L) {
            val targets = collectSafeCacheRoots(context)
            var total = 0L
            targets.forEach { root ->
                total += directorySizeSafe(root)
            }
            total
        }
    }

    suspend fun cleanUnnecessaryCacheOnExit(context: Context): Long = withContext(Dispatchers.IO) {
        SafeUtils.safeCall(TAG, 0L) {
            val before = measureUnnecessaryCacheBytes(context)
            GeckoEngineManager.clearBrowsingData(
                clearCookies = false,
                clearCache = true,
                clearSiteData = false,
                onDone = {}
            )
            if (!com.example.media.MediaPlaybackBridge.mediaInfo.value.isPlaying) {
                GeckoEngineManager.sessionVideoBufferCache.clearSession()
            }
            val targets = collectSafeCacheRoots(context)
            targets.forEach { root ->
                clearChildrenSafely(root)
            }
            val after = measureUnnecessaryCacheBytes(context)
            (before - after).coerceAtLeast(0L)
        }
    }

    suspend fun cleanUnnecessaryCacheAnimated(
        context: Context,
        onProgress: suspend (progress: Float, statusText: String) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        val before = measureUnnecessaryCacheBytes(context)
        onProgress(0.18f, "Scanning temporary cache...")
        delay(220L)

        onProgress(0.45f, "Clearing web image & shader cache...")
        SafeUtils.safeRun(TAG) {
            GeckoEngineManager.clearBrowsingData(
                clearCookies = false,
                clearCache = true,
                clearSiteData = false,
                onDone = {}
            )
            GeckoEngineManager.sessionVideoBufferCache.clearSession()
        }
        delay(260L)

        onProgress(0.78f, "Removing unnecessary temp files...")
        SafeUtils.safeRun(TAG) {
            val targets = collectSafeCacheRoots(context)
            targets.forEach { root ->
                clearChildrenSafely(root)
            }
        }
        delay(280L)

        val after = measureUnnecessaryCacheBytes(context)
        val freed = (before - after).coerceAtLeast(0L)
        onProgress(1.0f, "Optimised! Freed ${CacheOptimizePolicy.formatBytesCompact(freed)}")
        freed
    }

    private fun collectSafeCacheRoots(context: Context): List<File> {
        val roots = mutableListOf<File>()
        context.cacheDir?.let { roots.add(it) }
        SafeUtils.safeRun(TAG) {
            context.externalCacheDir?.let { roots.add(it) }
        }
        // Only inspect explicitly safe cache subdirectory names inside filesDir/mozilla profiles.
        val mozillaDir = File(context.filesDir, "mozilla")
        if (mozillaDir.exists() && mozillaDir.isDirectory) {
            mozillaDir.listFiles()?.forEach { profileDir ->
                if (profileDir.isDirectory) {
                    profileDir.listFiles()?.forEach { child ->
                        if (child.isDirectory &&
                            CacheOptimizePolicy.isSafeCacheDirectoryName(child.name) &&
                            !CacheOptimizePolicy.isProtectedPath(child.absolutePath)
                        ) {
                            roots.add(child)
                        }
                    }
                }
            }
        }
        return roots.distinctBy { it.absolutePath }
    }

    private fun directorySizeSafe(dir: File): Long {
        if (!dir.exists() || CacheOptimizePolicy.isProtectedPath(dir.absolutePath)) return 0L
        if (Files.isSymbolicLink(dir.toPath())) return 0L
        if (dir.isFile) return dir.length().coerceAtLeast(0L)
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (Files.isSymbolicLink(child.toPath())) continue
                if (CacheOptimizePolicy.isProtectedPath(child.absolutePath)) continue
                if (child.isDirectory) {
                    stack.add(child)
                } else {
                    sum += child.length().coerceAtLeast(0L)
                }
            }
        }
        return sum
    }

    private fun clearChildrenSafely(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        if (CacheOptimizePolicy.isProtectedPath(dir.absolutePath)) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (Files.isSymbolicLink(child.toPath())) continue
            if (CacheOptimizePolicy.isProtectedPath(child.absolutePath)) continue
            SafeUtils.safeRun(TAG) {
                if (child.isDirectory) {
                    clearChildrenSafely(child)
                    child.delete()
                } else {
                    child.delete()
                }
            }
        }
    }
}
