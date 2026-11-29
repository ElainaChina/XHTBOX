package io.github.sadami3066.sora.host.brand

import java.util.Properties

/**
 * Single source of truth for user-facing Host product naming, CLI command name, and home directory.
 * Internal Kotlin package names stay decoupled so renaming the product only touches this object.
 */
object AppBrand {
    const val CLI_NAME = "sora"
    const val LEGACY_CLI_NAME = "super-pi"
    const val DISPLAY_NAME = "Sora"
    const val HOME_DIR_NAME = ".sora"
    const val LEGACY_HOME_DIR_NAME = ".super-pi"
    const val ENV_PREFIX = "SORA"
    const val ENV_HOME = "${ENV_PREFIX}_HOME"
    val LEGACY_ENV_HOMES = listOf("SUPERPI_HOME", "SUPER_PI_HOME")
    val LEGACY_ENV_PREFIXES = listOf("SUPERPI", "SUPER_PI")
    const val RELAY_PLATFORM_CLI = "cli"
    const val SETTINGS_SCHEMA_URL = "https://sadami3066.github.io/Sora/schemas/settings.schema.json"

    fun env(name: String, legacyNames: List<String> = emptyList()): String? =
        (listOf(name) + legacyNames).firstNotNullOfOrNull { key ->
            System.getenv(key)?.trim()?.takeIf { it.isNotEmpty() }
        }

    fun envWithLegacyPrefixes(suffix: String): String? =
        env("${ENV_PREFIX}_$suffix", LEGACY_ENV_PREFIXES.map { "${it}_$suffix" })

    val VERSION: String by lazy {
        val props = Properties()
        AppBrand::class.java.classLoader
            ?.getResourceAsStream("sora-build.properties")
            ?.use { props.load(it) }
        props.getProperty("version")?.takeIf { it.isNotBlank() } ?: "2.0.3"
    }
}
