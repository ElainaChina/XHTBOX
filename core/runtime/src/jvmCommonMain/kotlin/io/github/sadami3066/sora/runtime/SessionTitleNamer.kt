package io.github.sadami3066.sora.runtime

fun interface SessionTitleNamer {
    suspend fun title(firstUserText: String): String?
}
