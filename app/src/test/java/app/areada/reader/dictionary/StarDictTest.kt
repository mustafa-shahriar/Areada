package app.areada.reader.dictionary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPOutputStream

class StarDictTest {
    @Test
    fun looksUpWordsCaseInsensitively() {
        val dir = kotlin.io.path.createTempDirectory("stardict").toFile()
        try {
            val dict = File(dir, "test.dict")
            val index = File(dir, "test.idx")

            dict.writeText("A small fruit.", Charsets.UTF_8)
            index.writeBytes(indexEntry("Apple", offset = 0, size = dict.length().toInt()))

            val match = StarDict(index, dict).lookup("apple")

            assertEquals("Apple", match?.word)
            assertEquals("A small fruit.", match?.definition)
            assertNull(StarDict(index, dict).lookup("orange"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun prefersExactCaseEntryWhenIndexContainsCaseVariants() {
        val dir = kotlin.io.path.createTempDirectory("stardict-case-variants").toFile()
        try {
            val dict = File(dir, "test.dict")
            val index = File(dir, "test.idx")
            val shortVariant = "Alternative letter-case form of ecstasy (drug)."
            val fullDefinition = "A feeling of intense happiness and excitement."
            dict.writeText(shortVariant + fullDefinition, Charsets.UTF_8)
            index.writeBytes(
                indexEntry("Ecstasy", 0, shortVariant.toByteArray(Charsets.UTF_8).size) +
                    indexEntry(
                        "ecstasy",
                        shortVariant.toByteArray(Charsets.UTF_8).size,
                        fullDefinition.toByteArray(Charsets.UTF_8).size,
                    ),
            )

            val match = StarDict(index, dict).lookup("ecstasy")

            assertEquals("ecstasy", match?.word)
            assertEquals(fullDefinition, match?.definition)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun looksUpCompressedDictionaryEntriesAtTheirUncompressedOffset() {
        val dir = kotlin.io.path.createTempDirectory("stardict-dz").toFile()
        try {
            val dict = File(dir, "test.dict.dz")
            val index = File(dir, "test.idx")
            val prefix = "A previous entry."
            val definition = "<p><b>Noun</b></p><ol><li>A tree.</li></ol>"
            val dictContents = prefix + definition

            GZIPOutputStream(FileOutputStream(dict)).use { gzip ->
                gzip.write(dictContents.toByteArray(Charsets.UTF_8))
            }
            index.writeBytes(
                indexEntry(
                    word = "tree",
                    offset = prefix.toByteArray(Charsets.UTF_8).size,
                    size = definition.toByteArray(Charsets.UTF_8).size,
                ),
            )

            assertEquals(definition, StarDict(index, dict).lookup("tree")?.definition)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun indexEntry(word: String, offset: Int, size: Int): ByteArray {
        val wordBytes = word.toByteArray(Charsets.UTF_8)
        return ByteArray(wordBytes.size + 9).apply {
            wordBytes.copyInto(this)
            ByteBuffer.wrap(this, wordBytes.size + 1, 8)
                .putInt(offset)
                .putInt(size)
        }
    }
}
