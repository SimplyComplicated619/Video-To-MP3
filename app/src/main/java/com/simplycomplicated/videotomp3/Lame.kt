package com.simplycomplicated.videotomp3

/** Thin wrapper over the bundled LAME MP3 encoder (see src/main/cpp). */
object Lame {
    init {
        System.loadLibrary("videotomp3")
    }

    external fun open(sampleRate: Int, channels: Int, bitrateKbps: Int): Long
    external fun encode(handle: Long, pcm: ShortArray, frames: Int, channels: Int, out: ByteArray): Int
    external fun flush(handle: Long, out: ByteArray): Int
    external fun close(handle: Long)
}
