package io.github.sadami3066.sora.plugin.host.services

import io.github.sadami3066.sora.plugin.api.ImageService
import io.github.sadami3066.sora.plugin.api.RemoteImage
import io.github.sadami3066.sora.plugin.host.images.RemoteImageCache

internal class ImagePluginService(
    private val cache: RemoteImageCache,
) : ImageService {
    override suspend fun load(url: String, maxEdgePx: Int): RemoteImage? =
        cache.load(url, maxEdgePx)
}
