package com.warfarellen.netops.arena.podcast

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.warfarellen.netops.arena.data.ai.voice.VoiceAudio
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16-bit mono or stereo samples. */
internal class Samples(val bytes: ByteArray, val offset: Int, val length: Int, val rate: Int, val channels: Int) {
    val durationMs: Long get() = length * 1000L / (rate * channels * 2)

    companion object {
        /** The samples of a WAV file, or null if they are not plain 16-bit ones. */
        fun ofWav(wav: ByteArray): Samples? {
            val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            if (wav.size < 44) return null
            var at = 12
            var rate = 0
            var channels = 0
            while (at + 8 <= wav.size) {
                val name = String(wav, at, 4, Charsets.US_ASCII)
                // Streaming servers write a size of -1 or 0 because they do not know it yet.
                val size = data.getInt(at + 4)
                at += 8
                when (name) {
                    "fmt " -> {
                        if (size < 16 || at + 16 > wav.size || data.getShort(at + 14).toInt() != 16) return null
                        channels = data.getShort(at + 2).toInt()
                        rate = data.getInt(at + 4)
                    }
                    "data" -> {
                        if (rate <= 0 || channels !in 1..2) return null
                        val rest = wav.size - at
                        return Samples(wav, at, (if (size in 1..rest) size else rest) / (2 * channels) * (2 * channels), rate, channels)
                    }
                }
                if (size < 0) return null
                at += size + size % 2
            }
            return null
        }
    }
}

/** Writes recordings to files. Raw samples take 3 MB a minute, so they are compressed about eight times. */
internal object AudioPacker {
    class Packed(val file: File, val durationMs: Long)

    /** Creates a file called [name] with a fitting extension in [dir]. Slow: call it off the main thread. */
    fun pack(audio: VoiceAudio, dir: File, name: String): Packed {
        val samples = when (audio.format) {
            VoiceAudio.Format.PCM -> Samples(audio.data, 0, audio.data.size / 2 * 2, audio.sampleRate, 1)
            VoiceAudio.Format.WAV -> Samples.ofWav(audio.data)
            else -> null
        }
        if (samples == null) {
            val file = File(dir, "$name.${audio.format.extension}").apply { writeBytes(audio.data) }
            return Packed(file, durationOf(file))
        }
        val packed = File(dir, "$name.m4a")
        if (runCatching { encode(samples, packed) }.isSuccess) return Packed(packed, samples.durationMs)
        // A phone whose encoder fails keeps the samples as they are.
        packed.delete()
        val plain = File(dir, "$name.wav")
        plain.outputStream().use { out ->
            out.write(wavHeader(samples))
            out.write(samples.bytes, samples.offset, samples.length)
        }
        return Packed(plain, samples.durationMs)
    }

    private fun durationOf(file: File): Long = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            reader.release()
        }
    }.getOrNull() ?: 0

    internal fun wavHeader(s: Samples): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(36 + s.length); put("WAVEfmt ".toByteArray()); putInt(16)
        putShort(1); putShort(s.channels.toShort()); putInt(s.rate); putInt(s.rate * s.channels * 2); putShort((s.channels * 2).toShort()); putShort(16)
        put("data".toByteArray()); putInt(s.length)
    }.array()

    private fun encode(samples: Samples, out: File) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, samples.rate, samples.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val writer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val info = MediaCodec.BufferInfo()
            var track = -1
            var fed = 0
            var allFed = false
            var idle = 0
            while (true) {
                if (!allFed) {
                    val index = codec.dequeueInputBuffer(WAIT_US)
                    if (index >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(index))
                        val size = minOf(buffer.remaining(), samples.length - fed)
                        buffer.put(samples.bytes, samples.offset + fed, size)
                        val timeUs = fed * 1_000_000L / (samples.rate * samples.channels * 2)
                        fed += size
                        allFed = fed >= samples.length
                        codec.queueInputBuffer(index, 0, size, timeUs, if (allFed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    }
                }
                val index = codec.dequeueOutputBuffer(info, WAIT_US)
                when {
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = writer.addTrack(codec.outputFormat)
                        writer.start()
                    }
                    index >= 0 -> {
                        idle = 0
                        // The codec's own settings are in the format of the track already.
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            writer.writeSampleData(track, checkNotNull(codec.getOutputBuffer(index)), info)
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                    else -> check(++idle < MAX_IDLE) { "The encoder is stuck" }
                }
            }
            check(track >= 0)
            writer.stop()
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.release() }
        }
    }

    private const val BIT_RATE = 48_000
    private const val WAIT_US = 10_000L
    private const val MAX_IDLE = 500
}
