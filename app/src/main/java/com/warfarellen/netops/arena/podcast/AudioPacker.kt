package com.warfarellen.netops.arena.podcast

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.warfarellen.netops.arena.data.ai.voice.VoiceAudio
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** 16-bit mono or stereo samples. */
internal class Samples(val bytes: ByteArray, val offset: Int, val length: Int, val rate: Int, val channels: Int) {
    val durationMs: Long get() = length * 1000L / (rate * channels * 2)

    private fun part(fromMs: Long, toMs: Long): Samples {
        val frame = 2 * channels
        val from = (fromMs * rate / 1000 * frame).toInt().coerceIn(0, length)
        return Samples(bytes, offset + from, (toMs * rate / 1000 * frame).toInt().coerceIn(from, length) - from, rate, channels)
    }

    /**
     * Cuts a recording of several texts into one for each. [weights] are the lengths of the texts: they tell about where
     * a joint is, and the longest silence nearby is taken for it. The service does not always make the long pause it was
     * asked for, so a cut may be a few phrases off, but it never falls on a word.
     */
    fun cut(weights: List<Int>): List<Samples> {
        val step = rate * STEP_MS / 1000
        val count = length / (step * 2 * channels)
        if (count == 0) return weights.map { this }
        val data = ByteBuffer.wrap(bytes, offset, length).slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val loudness = DoubleArray(count) { i ->
            var sum = 0.0
            for (k in 0 until step) data.get((i * step + k) * channels).toDouble().let { sum += it * it }
            sqrt(sum / step)
        }
        val quiet = maxOf(QUIET_AT_LEAST, loudness.sorted()[count * 9 / 10] * QUIET_SHARE)
        val silences = mutableListOf<IntRange>()
        var from = -1
        for (i in 0..count) {
            if (i < count && loudness[i] < quiet) { if (from < 0) from = i }
            else if (from >= 0) { if (i - from >= SHORTEST_SILENCE) silences += from until i; from = -1 }
        }
        val out = mutableListOf<Samples>()
        var start = 0
        for (k in 0 until weights.lastIndex) {
            val expected = start + (count - start).toDouble() * weights[k] / weights.drop(k).sum()
            val reach = (expected - start) * REACH
            fun distance(s: IntRange) = abs((s.first + s.last) / 2.0 - expected) / reach
            val joint = silences.filter { it.first > start && distance(it) < 1 }.maxByOrNull { it.count() * (1 - distance(it) / 2) }
                ?: expected.toInt().let { it..it }
            // Of an overlong pause only what sounds natural is left.
            out += part(start * STEP_MS.toLong(), minOf(joint.last + 1, joint.first + PAUSE_LEFT) * STEP_MS.toLong())
            start = maxOf(joint.first + 1, joint.last - PAUSE_BEFORE)
        }
        return out + part(start * STEP_MS.toLong(), durationMs)
    }

    companion object {
        private const val STEP_MS = 20
        private const val QUIET_AT_LEAST = 60.0
        private const val QUIET_SHARE = 0.03
        /** All in steps of [STEP_MS]. */
        private const val SHORTEST_SILENCE = 10
        private const val PAUSE_LEFT = 40
        private const val PAUSE_BEFORE = 10
        /** How far from its expected place a joint may be, as a share of the text before it. */
        private const val REACH = 0.25

        /** null: the sound is compressed or not 16-bit. */
        fun of(audio: VoiceAudio): Samples? = when (audio.format) {
            VoiceAudio.Format.PCM -> Samples(audio.data, 0, audio.data.size / 2 * 2, audio.sampleRate, 1)
            VoiceAudio.Format.WAV -> ofWav(audio.data)
            else -> null
        }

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

/** Files with sound that are either whole or not there at all. */
internal object SoundFile {
    /** Of a file that is still being written. */
    private const val PART = ".part"

    /** [fill] writes to a file apart; it gets its name only when it is complete and on the disk, whatever happens to the app or the battery. */
    fun write(file: File, beforeRename: () -> Unit = {}, fill: (File) -> Unit): File {
        val part = File(file.path + PART)
        try {
            fill(part)
            RandomAccessFile(part, "rw").use { it.fd.sync() }
            beforeRename()
            if (!part.renameTo(file)) throw IOException("Cannot rename ${part.name}")
        } finally {
            part.delete()
        }
        return file
    }

    /** Whether the file looks complete by its own structure: for files whose checksum is not known. */
    fun isWhole(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val length = f.length()
            if (length < 8) return false
            val start = ByteArray(4).also { f.readFully(it) }
            fun starts(text: String) = String(start, 0, text.length, Charsets.ISO_8859_1) == text
            when (file.extension) {
                "m4a" -> hasAllBoxes(f, length)
                "wav" -> {
                    val size = Integer.reverseBytes(f.readInt())
                    starts("RIFF") && (size <= 0 || size + 8L <= length)
                }
                "ogg" -> starts("OggS")
                "mp3" -> starts("ID3") || (start[0] == 0xFF.toByte() && (start[1].toInt() and 0xE0) == 0xE0)
                else -> false
            }
        }
    }.getOrDefault(false)

    /** An MP4 file is a row of boxes with their sizes. The one with the list of sounds is written last, so a cut file has none. */
    private fun hasAllBoxes(f: RandomAccessFile, length: Long): Boolean {
        val names = mutableSetOf<String>()
        var at = 0L
        while (at + 8 <= length) {
            f.seek(at)
            val short = f.readInt().toLong() and 0xFFFFFFFFL
            names += String(ByteArray(4).also { f.readFully(it) }, Charsets.ISO_8859_1)
            val size = when (short) { 0L -> length - at; 1L -> f.readLong(); else -> short }
            if (size < 8) return false
            at += size
        }
        return at == length && "moov" in names && "mdat" in names
    }
}

/** Writes recordings to files. Raw samples take 3 MB a minute, so they are compressed about eight times. */
internal object AudioPacker {
    class Packed(val file: File, val durationMs: Long)

    /** Creates a file called [name] with a fitting extension in [dir]. Slow: call it off the main thread. [onShare] gets 0..1. */
    fun pack(audio: VoiceAudio, dir: File, name: String, onShare: (Float) -> Unit = {}): Packed {
        Samples.of(audio)?.let { return pack(it, dir, name, onShare) }
        val file = SoundFile.write(File(dir, "$name.${audio.format.extension}")) { it.writeBytes(audio.data) }
        return Packed(file, durationOf(file))
    }

    fun pack(samples: Samples, dir: File, name: String, onShare: (Float) -> Unit = {}): Packed {
        val file = runCatching { SoundFile.write(File(dir, "$name.m4a")) { encode(samples, it, onShare) } }.getOrElse {
            // A phone whose encoder fails keeps the samples as they are.
            SoundFile.write(File(dir, "$name.wav")) { plain ->
                plain.outputStream().use { out ->
                    out.write(wavHeader(samples))
                    out.write(samples.bytes, samples.offset, samples.length)
                }
            }
        }
        return Packed(file, samples.durationMs)
    }

    internal fun durationOf(file: File): Long = runCatching {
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

    private fun encode(samples: Samples, out: File, onShare: (Float) -> Unit) {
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
                        onShare(fed.toFloat() / samples.length.coerceAtLeast(1))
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
