package com.personal.ordenacapturas

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import java.io.File
import java.text.DateFormat
import java.util.Date

class MoverPrefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("ordena_capturas", Context.MODE_PRIVATE)

    var autoEnabled: Boolean
        get() = sp.getBoolean("auto_enabled", true)
        set(v) = sp.edit().putBoolean("auto_enabled", v).apply()

    var moveRecordings: Boolean
        get() = sp.getBoolean("move_recordings", false)
        set(v) = sp.edit().putBoolean("move_recordings", v).apply()

    var totalMoved: Int
        get() = sp.getInt("total_moved", 0)
        set(v) = sp.edit().putInt("total_moved", v).apply()

    var lastRun: String
        get() = sp.getString("last_run", "Aún no se ha ejecutado") ?: "Aún no se ha ejecutado"
        set(v) = sp.edit().putString("last_run", v).apply()
}

object MoverEngine {

    private val imageExts = setOf("png", "jpg", "jpeg", "webp", "heic", "heif")
    private val videoExts = setOf("mp4", "mkv", "mov", "3gp", "webm")

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun screenshotSources(root: File) = listOf(
        File(root, "DCIM/Screenshots"),
        File(root, "DCIM/Capturas de pantalla")
    )

    private fun recordingSources(root: File) = listOf(
        File(root, "DCIM/ScreenRecorder"),
        File(root, "DCIM/ScreenRecord"),
        File(root, "DCIM/ScreenRecordings")
    )

    fun countPending(context: Context): Int {
        if (!hasStoragePermission(context)) return 0
        val prefs = MoverPrefs(context)
        val root = Environment.getExternalStorageDirectory()
        var count = 0
        for (dir in screenshotSources(root)) {
            count += eligibleFiles(dir, imageExts, forceImmediate = true).size
        }
        if (prefs.moveRecordings) {
            for (dir in recordingSources(root)) {
                count += eligibleFiles(dir, videoExts, forceImmediate = true).size
            }
        }
        return count
    }

    @Synchronized
    fun movePending(context: Context, forceImmediate: Boolean): Int {
        if (!hasStoragePermission(context)) return 0
        val prefs = MoverPrefs(context)
        val root = Environment.getExternalStorageDirectory()
        val toScan = mutableListOf<String>()
        var moved = 0

        val picDest = File(root, "Pictures/Screenshots")
        for (src in screenshotSources(root)) {
            moved += moveFromDir(src, picDest, imageExts, forceImmediate, toScan)
        }

        if (prefs.moveRecordings) {
            val vidDest = File(root, "Movies/ScreenRecordings")
            for (src in recordingSources(root)) {
                moved += moveFromDir(src, vidDest, videoExts, forceImmediate, toScan)
            }
        }

        if (toScan.isNotEmpty()) {
            MediaScannerConnection.scanFile(context.applicationContext, toScan.toTypedArray(), null, null)
        }

        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        if (moved > 0) {
            prefs.totalMoved += moved
            prefs.lastRun = "$time · Se movieron $moved archivo(s)"
        } else if (forceImmediate) {
            prefs.lastRun = "$time · Sin archivos pendientes"
        }
        return moved
    }

    private fun eligibleFiles(dir: File, exts: Set<String>, forceImmediate: Boolean): List<File> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val now = System.currentTimeMillis()
        return dir.listFiles()?.filter { f ->
            f.isFile &&
                !f.name.startsWith(".") &&
                f.length() > 0L &&
                f.extension.lowercase() in exts &&
                (forceImmediate || (now - f.lastModified()) >= 3_000L)
        } ?: emptyList()
    }

    private fun moveFromDir(
        srcDir: File,
        destDir: File,
        exts: Set<String>,
        forceImmediate: Boolean,
        toScan: MutableList<String>
    ): Int {
        val files = eligibleFiles(srcDir, exts, forceImmediate)
        if (files.isEmpty()) return 0
        if (!destDir.exists() && !destDir.mkdirs()) return 0

        var count = 0
        for (file in files) {
            val target = uniqueTarget(destDir, file.name)
            val oldPath = file.absolutePath
            if (moveFile(file, target)) {
                toScan.add(oldPath)
                toScan.add(target.absolutePath)
                count++
            }
        }
        return count
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$i$ext")
            i++
        }
        return candidate
    }

    private fun moveFile(src: File, dst: File): Boolean {
        if (src.renameTo(dst)) return true
        return try {
            src.inputStream().use { input ->
                dst.outputStream().use { output -> input.copyTo(output) }
            }
            if (dst.exists() && dst.length() == src.length()) {
                dst.setLastModified(src.lastModified())
                val deleted = src.delete()
                if (!deleted) dst.delete()
                deleted
            } else {
                dst.delete()
                false
            }
        } catch (_: Exception) {
            dst.delete()
            false
        }
    }
}
