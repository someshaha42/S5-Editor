package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

/**
 * Registers Coil's [VideoFrameDecoder] globally so video URIs render real frame thumbnails
 * everywhere (Timeline filmstrips, Canvas background blur/preview, and media cards).
 */
class S5EditorApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }
}
