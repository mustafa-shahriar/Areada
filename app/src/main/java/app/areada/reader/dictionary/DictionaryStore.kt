package app.areada.reader.dictionary

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class DictionaryStore(private val context: Context) {
    private val dictionaryDirectory: File =
        File(context.filesDir, "dictionaries").apply { mkdirs() }

    @Volatile
    private var cachedFiles: DictionaryFiles? = null

    @Volatile
    private var cachedDictionary: StarDict? = null

    private val archiveFile: File
        get() = File(dictionaryDirectory, "dictionary.zip")

    fun isImported(): Boolean = archiveFile.isFile

    fun importZip(uri: Uri): DictionaryMatch? {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Unable to open dictionary archive")
        val temporary = File(dictionaryDirectory, "dictionary-import.zip")
        try {
            FileOutputStream(temporary).use { output ->
                input.use { source ->
                    val buffer = ByteArray(8192)
                    var remaining = 512L * 1024 * 1024
                    while (remaining > 0) {
                        val read = source.read(
                            buffer,
                            0,
                            minOf(buffer.size.toLong(), remaining).toInt(),
                        )
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        remaining -= read
                    }
                    if (remaining <= 0 && source.read() >= 0) {
                        throw IllegalArgumentException("Dictionary archive is too large")
                    }
                }
            }
            cachedFiles = null
            cachedDictionary = null
            findDictionaryFiles(temporary)
                ?: throw IllegalArgumentException("No StarDict .ifo, .idx and .dict files found")
            if (archiveFile.exists()) archiveFile.delete()
            if (!temporary.renameTo(archiveFile)) {
                throw IllegalArgumentException("Unable to install dictionary")
            }
            return null
        } finally {
            if (temporary.exists() && temporary != archiveFile) temporary.delete()
        }
    }

    fun removeDictionary() {
        archiveFile.delete()
        cachedFiles = null
        cachedDictionary = null
        File(dictionaryDirectory, "extracted").deleteRecursively()
    }

    fun lookup(word: String): DictionaryMatch? {
        val dictionary = cachedDictionary ?: synchronized(this) {
            cachedDictionary ?: findDictionaryFiles(archiveFile)
                ?.let { files -> StarDict(files.indexFile, files.dictFile) }
                .also { cachedDictionary = it }
        } ?: return null
        return dictionary.lookup(word)
    }

    private fun findDictionaryFiles(archive: File): DictionaryFiles? {
        if (!archive.isFile) return null
        cachedFiles?.let { files ->
            if (files.indexFile.isFile && files.dictFile.isFile) return files
        }
        val tempDir = File(dictionaryDirectory, "extracted").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        try {
            ZipFile(archive).use { zip ->
                var ifoEntry: ZipEntry? = null
                var idxEntry: ZipEntry? = null
                var dictEntry: ZipEntry? = null
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name.replace('\\', '/')
                    if (entry.isDirectory || name.contains("../") || name.startsWith("/")) continue
                    when {
                        name.endsWith(".ifo", ignoreCase = true) && ifoEntry == null -> ifoEntry = entry
                        name.endsWith(".idx", ignoreCase = true) && idxEntry == null -> idxEntry = entry
                        name.endsWith(".dict", ignoreCase = true) && dictEntry == null -> dictEntry = entry
                        name.endsWith(".dict.dz", ignoreCase = true) && dictEntry == null -> dictEntry = entry
                    }
                }
                val ifo = ifoEntry ?: return null
                val idx = idxEntry ?: return null
                val dict = dictEntry ?: return null

                val ifoFile = extract(zip, ifo, tempDir)
                val idxFile = extract(zip, idx, tempDir)
                val dictFile = extract(zip, dict, tempDir)
                if (!ifoFile.isFile || !idxFile.isFile || !dictFile.isFile) return null
                if (dictFile.length() > 512L * 1024 * 1024) return null
                return DictionaryFiles(idxFile, dictFile).also { files ->
                    cachedFiles = files
                }
            }
        } catch (_: Exception) {
            tempDir.deleteRecursively()
            return null
        }
    }

    private fun extract(zip: ZipFile, entry: ZipEntry, directory: File): File {
        val fileName = entry.name.substringAfterLast('/').substringBeforeLast('\\')
        val destination = File(directory, fileName)
        if (entry.size > 512L * 1024 * 1024) throw IllegalArgumentException("Dictionary file is too large")
        zip.getInputStream(entry).use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output, 8192)
            }
        }
        return destination
    }

    private data class DictionaryFiles(
        val indexFile: File,
        val dictFile: File,
    )
}
