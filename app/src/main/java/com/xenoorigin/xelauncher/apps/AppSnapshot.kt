package com.xenoorigin.xelauncher.apps

import java.io.File

/** The app list of the last run, so Home can show its apps before the system has listed them again. */
interface AppSnapshot {
    fun load(): List<AppEntry>?
    fun save(apps: List<AppEntry>)
}

/** One app per line: key, label, Android category, install time, clone flag (tab-separated). */
class FileAppSnapshot(private val file: File) : AppSnapshot {
    override fun load(): List<AppEntry>? = runCatching {
        if (!file.isFile) return null
        file.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size != 5) return@mapNotNull null
            val key = AppKey.decode(p[0]) ?: return@mapNotNull null
            AppEntry(key, p[1], p[2].toIntOrNull() ?: -1, p[3].toLongOrNull() ?: 0L, p[4] == "1")
        }.takeIf { it.isNotEmpty() }
    }.getOrNull()

    @Synchronized override fun save(apps: List<AppEntry>) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(apps.joinToString("\n") { a ->
                listOf(a.key.encode(), a.label.replace('\t', ' ').replace('\n', ' '), a.androidCategory, a.installedAt, if (a.isClone) 1 else 0).joinToString("\t")
            })
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }
}
