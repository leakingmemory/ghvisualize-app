package org.radiotube.ghvisualize.shared.dropbox

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A folder as a blob store, laid out like the desktop's `DirStore` (keys
 * are relative paths), so the two can share one for tests or through a
 * sync tool.
 */
class DirBlobStore(private val root: File) : BlobStore {
    private fun file(key: String): File {
        if (key.isEmpty() || key.startsWith('/') || key.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            throw IOException("invalid object key \"$key\"")
        }
        return File(root, key)
    }

    override fun put(key: String, data: ByteArray) {
        val f = file(key)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, ".${f.name}.${System.nanoTime()}.tmp")
        tmp.writeBytes(data)
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun get(key: String): ByteArray? = file(key).takeIf { it.isFile }?.readBytes()

    override fun list(prefix: String): List<String> {
        // Prefixes here always end at a folder ("<p>/to-<id>/").
        val dirKey = prefix.trimEnd('/')
        val dir = File(root, dirKey)
        val names = dir.list() ?: return emptyList()
        return names.filter { !it.startsWith('.') }.map { "$dirKey/$it" }.sorted()
    }

    override fun delete(key: String) {
        file(key).delete()
    }
}
