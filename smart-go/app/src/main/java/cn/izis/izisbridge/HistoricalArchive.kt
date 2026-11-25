package cn.izis.izisbridge

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.FilterInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

internal fun readHistoricalArchive(input: InputStream, cancelled: () -> Unit,
                                   expandedLimit: Long = 512L * 1024 * 1024, memberLimit: Int = 100_000,
                                   game: (ByteArray) -> Unit) {
    var expanded = 0L
    var members = 0
    fun member() { require(++members <= memberLimit) { "Archive contains too many entries" } }
    fun budget(stream: InputStream) = object : FilterInputStream(stream) {
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            cancelled()
            val count = stream.read(bytes, offset, length)
            if (count > 0) {
                expanded += count
                require(expanded <= expandedLimit) { "Archive exceeds the expanded size limit" }
            }
            return count
        }
    }
    val buffered = BufferedInputStream(input)
    buffered.mark(4)
    val first = buffered.read()
    val second = buffered.read()
    buffered.reset()
    when {
        first == 0x50 && second == 0x4b -> ZipInputStream(buffered, Charsets.ISO_8859_1).use { zip ->
            val contents = budget(zip)
            while (true) {
                cancelled()
                val entry = zip.nextEntry ?: break
                member()
                if (!entry.isDirectory && entry.name.endsWith(".sgf", true)) game(contents.readStudyDocument())
                else skipArchiveBytes(contents, Long.MAX_VALUE, cancelled)
                zip.closeEntry()
            }
        }
        first == 0x1f && second == 0x8b -> GZIPInputStream(buffered).use { gzip ->
            val tar = budget(gzip)
            val header = ByteArray(512)
            while (true) {
                cancelled()
                readArchiveBlock(tar, header)
                if (header.all { it == 0.toByte() }) {
                    readArchiveBlock(tar, header)
                    require(header.all { it == 0.toByte() }) { "Invalid tar end marker" }
                    skipArchiveBytes(tar, Long.MAX_VALUE, cancelled)
                    break
                }
                member()
                fun field(start: Int, length: Int) = String(header, start, length, Charsets.ISO_8859_1).substringBefore('\u0000').trim()
                val checksum = header.indices.sumOf { if (it in 148..155) 32 else header[it].toInt() and 255 }
                require(field(148, 8).toIntOrNull(8) == checksum) { "Invalid tar header" }
                val size = field(124, 12).toLongOrNull(8)
                require(size != null && size >= 0) { "Unsupported tar entry size" }
                val type = header[156].toInt()
                if (type in listOf(0, '0'.code) && field(0, 100).endsWith(".sgf", true)) {
                    require(size <= 12 * 1024 * 1024) { "An SGF in the archive exceeds the supported size" }
                    game(ByteArray(size.toInt()).also { readArchiveBlock(tar, it) })
                } else skipArchiveBytes(tar, size, cancelled)
                skipArchiveBytes(tar, (512 - size % 512) % 512, cancelled)
            }
        }
        else -> error("Choose a ZIP or .tar.gz archive. Convert .7z to ZIP first.")
    }
}

private fun readArchiveBlock(input: InputStream, bytes: ByteArray) {
    var read = 0
    while (read < bytes.size) {
        val count = input.read(bytes, read, bytes.size - read)
        require(count > 0) { "The archive ended inside an entry" }
        read += count
    }
}

private fun skipArchiveBytes(input: InputStream, count: Long, cancelled: () -> Unit) {
    val buffer = ByteArray(8192)
    var remaining = count
    while (remaining > 0) {
        cancelled()
        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (read < 0 && count == Long.MAX_VALUE) return
        require(read > 0) { "The archive ended inside an entry" }
        remaining -= read
    }
}
