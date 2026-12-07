package cn.izis.izisbridge

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class SgfEncodingTest {
    private val charsets = listOf(
        "Shift_JIS" to "表ゾ",
        "windows-31j" to "表ゾ①",
        "Big5" to "許",
        "GBK" to "乗",
        "GB18030" to "乗 𠀀",
        "EUC-JP" to "日本語",
        "EUC-KR" to "한글",
        "MS949" to "똠",
        "UTF-8" to "한글 表 𠀀",
        "ISO-8859-1" to "café ñ"
    )

    @Test fun trailBytesAreNotEscapesOrBrackets() {
        for ((encoding, glyph, expectedBytes) in listOf(
            Triple("Shift_JIS", "表", byteArrayOf(0x95.toByte(), 0x5c)),
            Triple("Shift_JIS", "ゾ", byteArrayOf(0x83.toByte(), 0x5d)),
            Triple("Big5", "許", byteArrayOf(0xb3.toByte(), 0x5c)),
            Triple("GBK", "乗", byteArrayOf(0x81.toByte(), 0x5c))
        )) {
            val charset = Charset.forName(encoding)
            assertArrayEquals(expectedBytes, glyph.toByteArray(charset))
            for (root in listOf("CA[$encoding]C[$glyph]", "C[$glyph]CA[$encoding]")) {
                val tree = readSgf("(;FF[4]$root;B[aa])".toByteArray(charset)).single()
                assertEquals(2, tree.flow().count())
                assertEquals(glyph, tree["C"])
                assertEquals(listOf(0), tree.children.single().path())
                assertEquals("aa", tree.children.single()["B"])
            }
        }
    }

    @Test fun declaredCharsetsPreserveCommentsEscapesUnknownPropertiesAndBranches() {
        for ((encoding, text) in charsets) {
            assertTree(encoding, text, readSgf(record(encoding, text)).single())
        }
    }

    @Test fun mixedCollectionResetsFramingAndFallbackAtEachTree() {
        val records = charsets.map { (encoding, text) -> record(encoding, text) } + listOf(
            "(;C[示例];B[aa])".toByteArray(), "(;C[café];B[bb])".toByteArray(Charsets.ISO_8859_1)
        )
        val combined = records.fold(byteArrayOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte())) { all, bytes ->
            all + byteArrayOf(10) + bytes
        }
        val roots = readSgf(combined)
        assertEquals(records.size, roots.size)
        charsets.zip(roots).forEach { (entry, root) -> assertTree(entry.first, entry.second, root) }
        assertEquals("示例", roots[10]["C"])
        assertEquals("café", roots[11]["C"])
        assertEquals(listOf("aa", "bb"), roots.takeLast(2).map { it.children.single()["B"] })
    }

    @Test fun rejectsMalformedBytesUnsupportedAndConflictingDeclarations() {
        val malformed = listOf(
            "(;CA[Shift_JIS]C[".toByteArray() + byteArrayOf(0x82.toByte(), 0x20) + "];B[aa])".toByteArray(),
            "(;CA[GB18030]C[".toByteArray() + byteArrayOf(0x81.toByte(), 0x30, 0x81.toByte()) + "])".toByteArray(),
            "(;CA[UTF-8]C[é])".toByteArray(Charsets.ISO_8859_1),
            "(;CA[Shift_JIS]C[表];B[aa]".toByteArray(Charset.forName("Shift_JIS")),
            "(;CA[not-an-encoding]C[text])".toByteArray(),
            "(;CA[UTF-16]C[text])".toByteArray(),
            "(;CA[UTF-8]CA[GBK]C[text])".toByteArray()
        )
        malformed.forEach { bytes ->
            assertThrows(IllegalArgumentException::class.java) { readSgf(bytes) }
        }
    }

    @Test fun publishedJapaneseTextTranscodesWithoutChangingTheParsedGame() {
        val fixture = System.getenv("IZIS_JAPANESE_SGF_TEST_FILE")
        assumeTrue("Set IZIS_JAPANESE_SGF_TEST_FILE to the published UTF-8 kifu.sgf", fixture != null)
        val original = File(fixture!!).readText()
        val expected = readSgf(original).single()
        assertEquals(23, expected.flow().count())
        for (encoding in listOf("Shift_JIS", "windows-31j", "EUC-JP")) {
            val source = original.replaceFirst("CA[UTF-8]", "CA[$encoding]")
            val charset = Charset.forName(encoding)
            assertTrue(charset.newEncoder().canEncode(source))
            val imported = readSgf(source.toByteArray(charset)).single()
            assertEquals(encoding, imported["CA"])
            assertSameTree(expected, imported)
            assertSameTree(expected, readSgf(imported.sgf().toByteArray()).single())
        }
    }

    private fun record(encoding: String, text: String): ByteArray {
        val sgf = """(;FF[4]GM[1]C[$text CA[not-a-declaration\] \$text literal\\ close\]]CA[$encoding]AB[aa][bb]XX[$text\:mark][item]
            |;W[dd](;B[ee]C[branch $text](;W[ff]TR[ff])(;W[gg]))(;B[ii]XX[other]))""".trimMargin()
        val charset = Charset.forName(encoding)
        assertTrue("Fixture must fit $encoding", charset.newEncoder().canEncode(sgf))
        return sgf.toByteArray(charset)
    }

    private fun assertTree(encoding: String, text: String, root: StudyNode) {
        assertEquals(encoding, root["CA"])
        assertEquals("$text CA[not-a-declaration] $text literal\\ close]", root["C"])
        assertEquals(listOf("aa", "bb"), root.values("AB"))
        assertEquals(listOf("$text\\:mark", "item"), root.properties["XX"])
        assertEquals(listOf(emptyList(), listOf(0), listOf(0, 0), listOf(0, 0, 0), listOf(0, 0, 1), listOf(0, 1)),
            root.flow().map(StudyNode::path).toList())
        val fork = root.children.single()
        assertEquals("branch $text", fork.children.first()["C"])
        assertEquals("ff", fork.children.first().children.first()["TR"])
        assertEquals("other", fork.children.last()["XX"])
        val exported = readSgf(root.sgf().toByteArray()).single()
        assertEquals("UTF-8", exported["CA"])
        assertSameTree(root, exported)
    }

    private fun assertSameTree(a: StudyNode, b: StudyNode) {
        fun semanticTree(root: StudyNode) = root.flow().map { it.path() to it.properties.filterKeys { key -> key != "CA" } }.toList()
        assertEquals(semanticTree(a), semanticTree(b))
    }
}
