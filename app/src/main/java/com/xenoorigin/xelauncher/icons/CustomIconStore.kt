package com.xenoorigin.xelauncher.icons

import android.graphics.Bitmap
import com.xenoorigin.xelauncher.apps.AppKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.MessageDigest

/** Pictures the user picked as app icons, one PNG per app. Lookups never touch the disk. */
class CustomIconStore(private val dir: File) {
    /** AppKey.encode() -> version of its picture. Kept in the index, so a new picture is still new after a restart. */
    private val versions = HashMap<String, String>()
    private val _files = MutableStateFlow(load())
    /** AppKey.encode() -> file; changes whenever an icon is set or cleared. */
    val files: StateFlow<Map<String, File>> = _files.asStateFlow()

    private fun name(key: String) = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } + ".png"

    /** Index lines: key, file name and (since 2.3.5) the picture's version, tab-separated. */
    private fun load(): Map<String, File> {
        val index = File(dir, "index.txt")
        if (!index.exists()) return emptyMap()
        return index.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 2) return@mapNotNull null
            val k = parts.dropLast(if (parts.size >= 3) 2 else 1).joinToString("\t")
            val f = File(dir, if (parts.size >= 3) parts[parts.size - 2] else parts.last())
            if (k.isEmpty() || !f.exists()) return@mapNotNull null
            // Older indexes have no version: the file's own time still changes with each new picture.
            versions[k] = if (parts.size >= 3) parts.last() else "t${f.lastModified()}"
            k to f
        }.toMap()
    }

    private fun saveIndex(map: Map<String, File>) {
        dir.mkdirs()
        File(dir, "index.txt").writeText(map.entries.joinToString("\n") { "${it.key}\t${it.value.name}\t${versions[it.key] ?: "0"}" })
    }

    fun get(key: AppKey): File? = _files.value[key.encode()]

    /** Changes every time the picture for [key] changes, also across restarts (part of the icon cache key; no disk access). */
    fun version(key: AppKey): String? = _files.value[key.encode()]?.let { versions[key.encode()] ?: "0" }

    /** Stores [picture] (any size) as the icon for [key], centre-cropped to a 256 px square. */
    fun set(key: AppKey, picture: Bitmap) {
        dir.mkdirs()
        val k = key.encode()
        val f = File(dir, name(k))
        f.outputStream().use { IconProcessor.square(picture, 256).compress(Bitmap.CompressFormat.PNG, 100, it) }
        var v = System.currentTimeMillis().toString()
        if (v == versions[k]) v += "b"
        versions[k] = v
        val next = _files.value + (k to f)
        saveIndex(next); _files.value = next
    }

    fun clear(key: AppKey) {
        _files.value[key.encode()]?.delete()
        versions.remove(key.encode())
        val next = _files.value - key.encode()
        saveIndex(next); _files.value = next
    }
}
