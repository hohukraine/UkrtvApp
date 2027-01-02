package ua.ukrtv.app.ui.theme

import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import ua.ukrtv.app.util.DeviceClass

fun ImageRequest.Builder.deviceImage(
    deviceClass: DeviceClass? = null,
    isMediatek: Boolean = false,
): ImageRequest.Builder = apply {
    memoryCachePolicy(CachePolicy.ENABLED)
    diskCachePolicy(CachePolicy.ENABLED)
    crossfade(0)
}
