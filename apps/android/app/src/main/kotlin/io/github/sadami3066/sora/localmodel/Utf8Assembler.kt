package io.github.sadami3066.sora.localmodel

/**
 * 增量 UTF-8 组装器。
 *
 * llama.cpp 的 token 可能把一个多字节汉字/emoji 切成多个 token，
 * 原生层按字节回调，这里只解码“完整前缀”，把不完整尾字节留到下一次，
 * 避免出现替换字符。
 */
internal class Utf8Assembler {

    private var pending: ByteArray = ByteArray(0)

    /** 喂入一段字节，返回本次可安全解码出的文本（可能为空）。 */
    fun feed(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val all = pending + bytes
        val cut = completePrefixLength(all)
        pending = all.copyOfRange(cut, all.size)
        if (cut == 0) return ""
        return String(all, 0, cut, Charsets.UTF_8)
    }

    /** 结束时调用：把残余字节按 UTF-8 宽松解码（不丢内容）。 */
    fun flush(): String {
        if (pending.isEmpty()) return ""
        val text = String(pending, Charsets.UTF_8)
        pending = ByteArray(0)
        return text
    }

    private fun completePrefixLength(bytes: ByteArray): Int {
        var index = bytes.size - 1
        var continuation = 0
        while (index >= 0 && continuation < 4) {
            val value = bytes[index].toInt() and 0xFF
            if (value and 0xC0 == 0x80) {
                index--
                continuation++
                continue
            }
            val needed = when {
                value and 0x80 == 0 -> 1
                value and 0xE0 == 0xC0 -> 2
                value and 0xF0 == 0xE0 -> 3
                value and 0xF8 == 0xF0 -> 4
                else -> 1
            }
            val available = bytes.size - index
            return if (available < needed) index else bytes.size
        }
        return bytes.size
    }
}
