package io.github.sadami3066.sora.ui.common.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaSaveTest {
    @Test
    fun fileProviderAuthorityMatchesManifest() {
        assertEquals(
            "io.github.sadami3066.sora.files",
            mediaFileProviderAuthority("io.github.sadami3066.sora"),
        )
    }

    @Test
    fun fileProviderAuthorityFollowsPackageName() {
        assertEquals("com.example.app.files", mediaFileProviderAuthority("com.example.app"))
    }
}
