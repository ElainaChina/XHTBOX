package io.github.sadami3066.sora.data.relay

import java.io.File
import java.util.Base64
import java.util.LinkedHashMap

/**
 * Normalizes bot and user avatars to compact data URLs (`<= 192px`, `<= 48KB`).
 * Prevents raw device filesystem paths from crossing Relay wires or host Web DTOs.
 */
object AvatarCodec {
    const val MAX_AVATAR_PX = 192
    const val MAX_AVATAR_DATA_URL_CHARS = 48_000
    private const val MAX_CACHE_ENTRIES = 64

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun normalizeToDataUrl(raw: String?): String? {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (clean.startsWith("data:image/")) {
            return normalizeDataUrl(clean)
        }
        val file = File(clean)
        if (!file.isFile) return null
        val key = "${file.absolutePath}:${file.lastModified()}:${file.length()}"
        synchronized(cacheLock) {
            cache[key]?.let { return it }
        }
        val encoded = encodeFileToDataUrl(file) ?: return null
        synchronized(cacheLock) {
            cache[key] = encoded
        }
        return encoded
    }

    private fun normalizeDataUrl(dataUrl: String): String? {
        val marker = ";base64,"
        val idx = dataUrl.indexOf(marker)
        if (idx <= 0) return null
        val header = dataUrl.substring(0, idx).lowercase()
        val subtype = header.removePrefix("data:image/")
        if (subtype !in ALLOWED_SUBTYPES) return null
        val b64 = dataUrl.substring(idx + marker.length).trim()
        if (b64.isEmpty()) return null
        val decoded = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: return null
        if (decoded.isEmpty() || RelayFrames.detectImageMime(decoded) == null) return null
        if (dataUrl.length <= MAX_AVATAR_DATA_URL_CHARS && subtype != "gif") {
            return "data:image/${if (subtype == "jpg") "jpeg" else subtype};base64,$b64"
        }
        val targetB64Chars = (MAX_AVATAR_DATA_URL_CHARS - "data:image/jpeg;base64,".length).coerceAtLeast(1024)
        val reencoded = RelayImageCodec.reencodeToFit(decoded, targetB64Chars) ?: return null
        val result = "data:${reencoded.mimeType};base64,${reencoded.data}"
        return result.takeIf { it.length <= MAX_AVATAR_DATA_URL_CHARS }
    }

    private fun encodeFileToDataUrl(file: File): String? {
        // Preserve compact PNG avatars verbatim (e.g. bundled transparent Sora Bot presets)
        // so RGBA transparency and exact preset hashes survive Relay sync untouched.
        if (file.length() in 1L..34_000L) {
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes != null) {
                val mime = RelayFrames.detectImageMime(bytes)
                if (mime == "image/png" || mime == "image/webp") {
                    val direct = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)
                    if (direct.length <= MAX_AVATAR_DATA_URL_CHARS) return direct
                }
            }
        }
        val encoded = runCatching {
            RelayImageCodec.encodeSquareAvatarDataUrl(file, MAX_AVATAR_PX, MAX_AVATAR_DATA_URL_CHARS)
        }.getOrNull()
        if (encoded != null) return encoded
        if (file.length() in 1L..34_000L) {
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
            val mime = RelayFrames.detectImageMime(bytes)
            if (mime != null && mime != "image/gif") {
                val fallback = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)
                if (fallback.length <= MAX_AVATAR_DATA_URL_CHARS) return fallback
            }
        }
        return null
    }

    private val ALLOWED_SUBTYPES = setOf("png", "jpeg", "jpg", "webp")
}
