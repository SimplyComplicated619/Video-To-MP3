package com.simplycomplicated.videotomp3

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.OutputStream
import java.nio.ByteOrder

class NoAudioException : Exception("This video has no audio track")

/**
 * Decodes the first audio track of [input] with Android's built-in decoders and
 * re-encodes it to MP3 with LAME, writing the result to [output].
 */
suspend fun convertToMp3(
    context: Context,
    input: Uri,
    output: OutputStream,
    bitrateKbps: Int,
    onProgress: (Float) -> Unit,
) {
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    var lame = 0L
    try {
        extractor.setDataSource(context, input, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw NoAudioException()
        extractor.selectTrack(track)

        val format = extractor.getTrackFormat(track)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

        format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
        decoder = MediaCodec.createDecoderByType(mime).apply {
            configure(format, null, null, 0)
            start()
        }

        val info = MediaCodec.BufferInfo()
        var mp3 = ByteArray(64 * 1024)
        var inputDone = false
        var outputDone = false
        var lastProgress = -1

        while (!outputDone) {
            currentCoroutineContext().ensureActive()

            if (!inputDone) {
                val inIndex = decoder.dequeueInputBuffer(10_000)
                if (inIndex >= 0) {
                    val buf = decoder.getInputBuffer(inIndex)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIndex = decoder.dequeueOutputBuffer(info, 10_000)
            if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val f = decoder.outputFormat
                sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) pcmEncoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else if (outIndex >= 0) {
                if (info.size > 0) {
                    val buf = decoder.getOutputBuffer(outIndex)!!
                    buf.position(info.offset).limit(info.offset + info.size)
                    buf.order(ByteOrder.nativeOrder())
                    val pcm = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        val fb = buf.asFloatBuffer()
                        ShortArray(fb.remaining()) { (fb.get(it).coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                    } else {
                        val sb = buf.asShortBuffer()
                        ShortArray(sb.remaining()).also { sb.get(it) }
                    }
                    val outChannels = minOf(channels, 2)
                    val samples = downmix(pcm, channels)
                    val frames = samples.size / outChannels

                    if (lame == 0L) {
                        lame = Lame.open(sampleRate, outChannels, bitrateKbps)
                        check(lame != 0L) { "Unsupported audio ($sampleRate Hz, $channels ch)" }
                    }
                    val needed = frames * 5 / 4 + 7200
                    if (mp3.size < needed) mp3 = ByteArray(needed)
                    val n = Lame.encode(lame, samples, frames, outChannels, mp3)
                    check(n >= 0) { "MP3 encoder error $n" }
                    output.write(mp3, 0, n)

                    if (durationUs > 0) {
                        val p = (info.presentationTimeUs * 100 / durationUs).toInt().coerceIn(0, 99)
                        if (p != lastProgress) {
                            lastProgress = p
                            onProgress(p / 100f)
                        }
                    }
                }
                decoder.releaseOutputBuffer(outIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }

        check(lame != 0L) { "No audio could be decoded" }
        val n = Lame.flush(lame, mp3)
        if (n > 0) output.write(mp3, 0, n)
        output.flush()
        onProgress(1f)
    } finally {
        if (lame != 0L) Lame.close(lame)
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        extractor.release()
    }
}

/** Mixes surround audio (FL FR FC LFE BL BR …) down to stereo; mono and stereo pass through. */
private fun downmix(pcm: ShortArray, channels: Int): ShortArray {
    if (channels <= 2) return pcm
    val frames = pcm.size / channels
    val out = ShortArray(frames * 2)
    val c = 0.7071f
    val hasCenter = channels >= 3
    val hasBackL = channels >= 5
    val hasBackR = channels >= 6
    val normL = 1f + (if (hasCenter) c else 0f) + (if (hasBackL) c else 0f)
    val normR = 1f + (if (hasCenter) c else 0f) + (if (hasBackR) c else 0f)
    for (i in 0 until frames) {
        val b = i * channels
        val center = if (hasCenter) pcm[b + 2] * c else 0f
        val l = pcm[b] + center + (if (hasBackL) pcm[b + 4] * c else 0f)
        val r = pcm[b + 1] + center + (if (hasBackR) pcm[b + 5] * c else 0f)
        out[i * 2] = (l / normL).toInt().coerceIn(-32768, 32767).toShort()
        out[i * 2 + 1] = (r / normR).toInt().coerceIn(-32768, 32767).toShort()
    }
    return out
}
