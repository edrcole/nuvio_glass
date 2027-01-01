package com.nuvio.tv.myfiles

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.livetv.record.SmbClient
import com.nuvio.tv.livetv.record.SmbConfig
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Something in a folder. */
internal data class Entry(val name: String, val folder: Boolean, val size: Long, val modified: Long)

/** Bytes of a file, read from anywhere in it. */
internal interface FileBytes : AutoCloseable {
    val length: Long
    fun seek(at: Long)
    fun read(into: ByteArray, count: Int): Int
}

/** Reads one folder that was added, wherever it is. Nothing here writes, renames or deletes. */
internal interface FileSpot {
    /** What is in the folder [path]; fails when it can't be reached. */
    fun list(path: String): List<Entry>
    fun open(path: String): FileBytes
}

internal class DriveSpot(private val root: File) : FileSpot {
    override fun list(path: String): List<Entry> =
        (at(path).listFiles() ?: throw IOException("The folder can't be read"))
            .map { Entry(it.name, it.isDirectory, it.length(), it.lastModified()) }

    fun at(path: String): File = if (path.isEmpty()) root else File(root, path)

    override fun open(path: String): FileBytes {
        val file = RandomAccessFile(at(path), "r")
        return object : FileBytes {
            override val length = file.length()
            override fun seek(at: Long) = file.seek(at)
            override fun read(into: ByteArray, count: Int) = file.read(into, 0, count)
            override fun close() = file.close()
        }
    }
}

internal class ShareSpot(private val config: SmbConfig, private val root: String) : FileSpot {
    private fun full(path: String) = listOf(root.trim('/'), path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")

    override fun list(path: String): List<Entry> =
        SmbClient.raw(config, full(path), folder = true).listFiles().orEmpty().map {
            val folder = it.isDirectory
            Entry(it.name.trimEnd('/'), folder, if (folder) 0L else it.length(), it.lastModified())
        }

    override fun open(path: String): FileBytes {
        val where = full(path)
        val file = SmbClient.raw(config, where, folder = false).openRandomAccess("r")
        return object : FileBytes {
            override val length = file.length()
            override fun seek(at: Long) = file.seek(at)
            override fun read(into: ByteArray, count: Int) = file.read(into, 0, count)
            override fun close() = file.close()
        }
    }
}

/** The drives this app may read, on every Android version. */
internal object FileDrives {
    /** Before Android 11 the ordinary storage permission is enough to read a drive. */
    val asksPermission: Boolean get() = Build.VERSION.SDK_INT < 30

    fun hasAccess(context: Context): Boolean =
        if (!asksPermission) DriveFolders.hasAccess()
        else context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun list(context: Context): List<DriveFolders.Drive> {
        if (!asksPermission) return DriveFolders.drives(context)
        @Suppress("DEPRECATION") val own = Environment.getExternalStorageDirectory()
        val drives = LinkedHashMap<String, File>()
        // The app's own folder on each drive tells where the drive is.
        runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty().filterNotNull().forEach { f ->
            val root = File(f.absolutePath.substringBefore("/Android/"))
            if (root != own) drives[root.name] = root
        }
        // Drives Android gives the app no folder on.
        File("/storage").listFiles().orEmpty().forEach { f ->
            if (f.name != "emulated" && f.name != "self" && f.isDirectory && f.canRead()) drives.putIfAbsent(f.name, f)
        }
        return drives.map { (id, root) -> DriveFolders.Drive(id, id, root, false) } +
            DriveFolders.Drive(DriveFolders.PRIMARY, DriveFolders.PRIMARY, own, true)
    }
}
