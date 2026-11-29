package io.github.sadami3066.sora.data

import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxSettingsStoreTest {
    @Test
    fun linuxIsEnabledByDefault() {
        assertTrue(linuxEnabledDefault())
    }
}
