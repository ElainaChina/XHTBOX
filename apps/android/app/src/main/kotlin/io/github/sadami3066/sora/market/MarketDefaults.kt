package io.github.sadami3066.sora.market

object MarketDefaults {
    const val PAGE_BASE_URL = "https://elainachina.github.io/Sora-Market/"
    const val REGISTRY_URL = PAGE_BASE_URL + "registry.json"
    const val SIGNATURE_SUFFIX = ".sig"
    const val KEY_ID = "ec256:f5698145d924c9cd"
    const val PUBLIC_KEY_DER_BASE64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAENH0jzL800J9AEIATZZsF+S7AhVPbvpGl5SmTPAqSxiqOikhLcNoPqpAkViTS7iHQtVmfSVaZtOGCRlP8WTAIvA=="
    const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L
    const val AUTO_UPDATE_RETRY_MS = 5L * 60L * 1000L
    const val MAX_REGISTRY_BYTES = 2L * 1024L * 1024L
    const val MAX_ENTRIES = 512
    const val MAX_PLUGIN_BYTES = 50L * 1024L * 1024L
    const val MAX_SKILL_BYTES = 20L * 1024L * 1024L
    const val MAX_ICON_BYTES = 128L * 1024L
    const val MARKET_DIR = "market"
}
