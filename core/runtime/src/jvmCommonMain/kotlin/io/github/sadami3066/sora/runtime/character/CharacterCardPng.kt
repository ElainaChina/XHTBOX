package io.github.sadami3066.sora.runtime.character

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32

/**
 * PNG / APNG 元数据读写（F6-01 / M1）。
 *
 * 约定与 AIRI `packages/ccc` 一致：角色卡以 base64(JSON) 写进 `tEXt` 块，键名 `ccv3`；
 * 读取时优先 `ccv3`，其次兼容 SillyTavern 的 `chara`。APNG 只读不写（保留 `acTL`，不做帧合成）。
 *
 * 说明：Android 的 Bitmap 重新编码会丢掉所有 `tEXt`，所以这里直接改字节流，不经过 Bitmap。
 */
object CharacterCardPng {
    const val KEY_CCV3 = "ccv3"
    const val KEY_CHARA = "chara"

    private val SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private const val CHUNK_IHDR = "IHDR"
    private const val CHUNK_TEXT = "tEXt"
    private const val CHUNK_ACTL = "acTL"

    fun isPng(bytes: ByteArray): Boolean {
        if (bytes.size < SIGNATURE.size + 12) return false
        return SIGNATURE.indices.all { bytes[it] == SIGNATURE[it] }
    }

    fun isApng(bytes: ByteArray): Boolean = readChunks(bytes).any { it.type == CHUNK_ACTL }

    /** 读出全部 `tEXt` 键值；遇到结构异常返回空表，不抛异常。 */
    fun readTextChunks(bytes: ByteArray): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        readChunks(bytes).filter { it.type == CHUNK_TEXT }.forEach { chunk ->
            val separator = chunk.data.indexOf(0.toByte())
            if (separator <= 0) return@forEach
            val keyword = chunk.data.copyOfRange(0, separator).toString(Charsets.ISO_8859_1)
            val text = chunk.data.copyOfRange(separator + 1, chunk.data.size).toString(Charsets.ISO_8859_1)
            result[keyword] = text
        }
        return result
    }

    /** 从 PNG 取卡；没有卡元数据返回 null，有但坏掉返回 [CharacterCardParseResult.Failure]。 */
    fun extractCard(bytes: ByteArray): CharacterCardParseResult? {
        if (!isPng(bytes)) return CharacterCardParseResult.Failure("不是有效的 PNG 文件")
        val chunks = readTextChunks(bytes)
        val payload = chunks[KEY_CCV3] ?: chunks[KEY_CHARA] ?: return null
        val decoded = runCatching { Base64.getMimeDecoder().decode(payload.trim()) }
            .getOrElse { return CharacterCardParseResult.Failure("卡片元数据不是合法的 base64") }
        val text = runCatching { decoded.toString(Charsets.UTF_8) }
            .getOrElse { return CharacterCardParseResult.Failure("卡片元数据不是 UTF-8 文本") }
        return CharacterCardCodec.parse(text)
    }

    /** 把卡写进 PNG 的 `ccv3` 块（覆盖同名键），其余块与像素数据原样保留。 */
    fun embedCard(bytes: ByteArray, card: CharacterCardV3): ByteArray =
        embedText(bytes, KEY_CCV3, Base64.getEncoder().encodeToString(CharacterCardCodec.encode(card).toByteArray()))

    /** 通用 `tEXt` 写入：删除同名旧块，把新块插到 IHDR 之后。 */
    fun embedText(bytes: ByteArray, keyword: String, text: String): ByteArray {
        require(keyword.isNotEmpty() && keyword.length <= 79)
        require(!keyword.contains('\u0000'))
        val chunks = readChunks(bytes)
        val ihdr = chunks.firstOrNull { it.type == CHUNK_IHDR }
            ?: throw IllegalArgumentException("PNG 缺少 IHDR")
        val out = ByteArrayOutputStream(bytes.size + text.length + 64)
        out.write(SIGNATURE)
        out.write(ihdr.encode())
        out.write(encodeTextChunk(keyword, text))
        chunks.filter { it.type != CHUNK_IHDR && !(it.type == CHUNK_TEXT && it.keyword == keyword) }
            .forEach { out.write(it.encode()) }
        return out.toByteArray()
    }

    private fun encodeTextChunk(keyword: String, text: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(keyword.toByteArray(Charsets.ISO_8859_1))
        body.write(0)
        body.write(text.toByteArray(Charsets.ISO_8859_1))
        val data = body.toByteArray()
        return buildChunk(CHUNK_TEXT, data)
    }

    private fun buildChunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream(12 + data.size)
        out.write(intToBytes(data.size))
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        out.write(intToBytes(crc.value.toInt()))
        return out.toByteArray()
    }

    private fun intToBytes(value: Int): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun readChunks(bytes: ByteArray): List<Chunk> {
        if (!isPng(bytes)) return emptyList()
        val chunks = mutableListOf<Chunk>()
        var offset = SIGNATURE.size
        while (offset + 8 <= bytes.size) {
            val length = readInt(bytes, offset)
            if (length < 0 || offset + 12 + length > bytes.size) break
            val type = bytes.copyOfRange(offset + 4, offset + 8).toString(Charsets.US_ASCII)
            val data = bytes.copyOfRange(offset + 8, offset + 8 + length)
            val raw = bytes.copyOfRange(offset, offset + 12 + length)
            chunks += Chunk(type, data, raw)
            offset += 12 + length
            if (type == "IEND") break
        }
        return chunks
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private class Chunk(val type: String, val data: ByteArray, private val raw: ByteArray) {
        val keyword: String? get() = run {
            val separator = data.indexOf(0.toByte())
            if (separator <= 0) null else data.copyOfRange(0, separator).toString(Charsets.ISO_8859_1)
        }

        fun encode(): ByteArray = raw
    }
}