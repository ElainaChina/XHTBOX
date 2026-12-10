package io.github.sadami3066.sora.localmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 功能一 F1-B：token 字节流跨块解码，不允许出现替换字符。 */
class Utf8AssemblerTest {

    @Test
    fun joinsSplitMultibyteCharacter() {
        val bytes = "小海兔".toByteArray()
        val assembler = Utf8Assembler()
        val first = assembler.feed(bytes.copyOfRange(0, 1))
        val second = assembler.feed(bytes.copyOfRange(1, bytes.size))

        assertEquals("", first)
        assertEquals("小海兔", second)
        assertEquals("", assembler.flush())
    }

    @Test
    fun splitsEveryByteAndStillDecodes() {
        val text = "海兔🐰emoji"
        val bytes = text.toByteArray()
        val assembler = Utf8Assembler()
        val output = buildString {
            for (byte in bytes) append(assembler.feed(byteArrayOf(byte)))
            append(assembler.flush())
        }

        assertEquals(text, output)
        assertTrue(!output.contains('\uFFFD'))
    }

    @Test
    fun flushDrainsPendingBytes() {
        val bytes = "海".toByteArray()
        val assembler = Utf8Assembler()
        assembler.feed(bytes.copyOfRange(0, 2))
        assertEquals(1, assembler.flush().length)
        assertEquals("", assembler.flush())
    }

    @Test
    fun plainAsciiPassesThrough() {
        val assembler = Utf8Assembler()
        assertEquals("hello", assembler.feed("hello".toByteArray()))
    }
}
