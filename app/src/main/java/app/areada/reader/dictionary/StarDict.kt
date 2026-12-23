package app.areada.reader.dictionary

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream

data class DictionaryMatch(
    val word: String,
    val definition: String,
)

private data class IndexEntry(
    val word: String,
    val offset: Long,
    val size: Long,
)

class StarDict(
    private val indexFile: File,
    private val dictFile: File,
) {
    private val entries: List<IndexEntry> = parseIndex(indexFile)

    fun lookup(word: String): DictionaryMatch? {
        val needle = normalizeWord(word)
        if (needle.isEmpty()) return null

        val matchingEntries = findMatchingEntries(needle) ?: return null
        val entry = matchingEntries.firstOrNull { it.word == word.trim() }
            ?: matchingEntries.first()
        return DictionaryMatch(entry.word, readDefinition(entry))
    }

    private fun findMatchingEntries(needle: String): List<IndexEntry>? {
        val start = findBound(needle, afterEqual = false)
        if (start == entries.size || normalizeWord(entries[start].word) != needle) return null
        val end = findBound(needle, afterEqual = true)
        return entries.subList(start, end)
    }

    private fun findBound(needle: String, afterEqual: Boolean): Int {
        var low = 0
        var high = entries.size
        while (low < high) {
            val middle = (low + high).ushr(1)
            val comparison = normalizeWord(entries[middle].word).compareTo(needle)
            if (comparison < 0 || (afterEqual && comparison == 0)) {
                low = middle + 1
            } else {
                high = middle
            }
        }
        return low
    }

    private fun readDefinition(entry: IndexEntry): String {
        val bytes = when {
            dictFile.name.endsWith(".dz", ignoreCase = true) -> readCompressedDefinition(entry)
            else -> readDirectDefinition(entry)
        }
        return bytes.trim().ifBlank { entry.word }
    }

    private fun readDirectDefinition(entry: IndexEntry): String {
        FileInputStream(dictFile).use { input ->
            if (skipFully(input, entry.offset) != entry.offset) return ""
            val initialSize = entry.size.toInt().let { if (it < 0) 8192 else it }
            val output = ByteArrayOutputStream(initialSize)
            var remaining = entry.size
            val buffer = ByteArray(8192)
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
            return String(output.toByteArray(), Charsets.UTF_8)
        }
    }

    private fun readCompressedDefinition(entry: IndexEntry): String {
        GZIPInputStream(BufferedInputStream(FileInputStream(dictFile))).use { compressed ->
            val skipped = skipFully(compressed, entry.offset)
            if (skipped != entry.offset) return ""
            val buffer = ByteArray(entry.size.toInt().coerceAtLeast(0).coerceAtMost(16 * 1024 * 1024))
            val output = ByteArrayOutputStream(buffer.size)
            var remaining = entry.size
            while (remaining > 0) {
                val requested = minOf(buffer.size.toLong(), remaining).toInt()
                val read = compressed.read(buffer, 0, requested)
                if (read < 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
            return String(output.toByteArray(), Charsets.UTF_8)
        }
    }

    companion object {
        private fun parseIndex(file: File): List<IndexEntry> {
            val bytes = file.readBytes()
            val entries = mutableListOf<IndexEntry>()
            var position = 0
            while (position < bytes.size) {
                var wordEnd = position
                while (wordEnd < bytes.size && bytes[wordEnd] != 0.toByte()) {
                    wordEnd++
                }
                if (wordEnd < 0) break
                if (wordEnd == bytes.size) break
                if (wordEnd + 9 > bytes.size) break

                val word = String(bytes, position, wordEnd - position, Charsets.UTF_8)
                val offset = readUnsignedInt(bytes, wordEnd + 1)
                val size = readUnsignedInt(bytes, wordEnd + 5)
                entries += IndexEntry(word, offset, size)
                position = wordEnd + 9
            }
            return entries.sortedBy { normalizeWord(it.word) }
        }

        private fun readUnsignedInt(bytes: ByteArray, offset: Int): Long =
            ((bytes[offset].toLong() and 0xffL) shl 24) or
                ((bytes[offset + 1].toLong() and 0xffL) shl 16) or
                ((bytes[offset + 2].toLong() and 0xffL) shl 8) or
                (bytes[offset + 3].toLong() and 0xffL)

        private fun normalizeWord(word: String): String =
            word.trim().lowercase(Locale.US)

        private fun skipFully(stream: InputStream, count: Long): Long {
            var remaining = count
            val buffer = ByteArray(8192)
            while (remaining > 0) {
                val read = stream.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                if (read < 0) break
                remaining -= read
            }
            return count - remaining
        }
    }
}
