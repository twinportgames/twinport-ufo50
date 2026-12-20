package io.github.twinportgames.ufo50.engine

import net.perfectdreams.butterscotch.android.ButterscotchNative

/**
 * Reads sprite frames from a data.win without a running game (patch 0025), including UFO 50's external texture pages. One reader at a
 * time per process: opening a second replaces the first. Frames come as `8 header bytes (width, height, little-endian int32) + width*height*4 RGBA`, or null.
 */
class SpriteReader private constructor() : AutoCloseable {
    fun frame(sprite: Int, frame: Int): ByteArray? = ButterscotchNative.copySourceFrameRgba(sprite, frame)
    override fun close() = ButterscotchNative.closeSpriteSource()

    companion object {
        fun open(dataWinPath: String): SpriteReader? = if (ButterscotchNative.openSpriteSource(dataWinPath)) SpriteReader() else null
    }
}
