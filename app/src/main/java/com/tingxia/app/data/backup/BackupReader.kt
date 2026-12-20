package com.tingxia.app.data.backup

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Content providers may report available() == 0 for streams of any size. */
object BackupReader {
    fun readUtf8(input: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size().toLong() + count <= maxBytes) { "备份文件过大" }
            output.write(buffer, 0, count)
        }
        return output.toString("UTF-8")
    }

    /** Wraps [input] to enforce [maxBytes] on the fly without buffering the whole payload. */
    fun boundedInputStream(input: InputStream, maxBytes: Long): InputStream {
        require(maxBytes >= 0L) { "备份大小上限无效" }
        return object : FilterInputStream(input) {
            private var totalRead = 0L

            override fun read(): Int {
                val value = super.read()
                if (value >= 0) {
                    totalRead++
                    require(totalRead <= maxBytes) { "备份文件过大" }
                }
                return value
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val count = super.read(b, off, len)
                if (count > 0) {
                    totalRead += count
                    require(totalRead <= maxBytes) { "备份文件过大" }
                }
                return count
            }
        }
    }

    /** Wraps [output] to enforce [maxBytes] during streaming serialization. */
    fun boundedOutputStream(output: OutputStream, maxBytes: Long): OutputStream {
        require(maxBytes >= 0L) { "备份大小上限无效" }
        return object : FilterOutputStream(output) {
            private var totalWritten = 0L

            override fun write(b: Int) {
                totalWritten++
                require(totalWritten <= maxBytes) { "备份文件过大" }
                out.write(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                totalWritten += len
                require(totalWritten <= maxBytes) { "备份文件过大" }
                out.write(b, off, len)
            }
        }
    }
}
