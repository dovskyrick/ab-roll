package io.github.dovskyrick.abroll.media

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import io.github.dovskyrick.abroll.engine.PeakDetector
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException

/** Result of the on-device audio analysis. [envelope] is downsampled for drawing. */
class AudioAnalysis(val peaks: List<Long>, val envelope: FloatArray, val tookMs: Long)

/**
 * Decodes the A-roll's audio track to PCM with MediaCodec (on-device, no network), downmixes to
 * mono and streams it into the engine's [PeakDetector].
 */
object AudioPeakExtractor {

    fun analyze(context: Context, uri: Uri, isCancelled: () -> Boolean): AudioAnalysis {
        val started = System.currentTimeMillis()
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return AudioAnalysis(emptyList(), FloatArray(0), 0)
            extractor.selectTrack(track)
            val inFormat = extractor.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(inFormat, null, null, 0)
                codec.start()
                var sampleRate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var floatPcm = false
                var detector: PeakDetector? = null
                var mono = FloatArray(16_384)
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false

                while (!outputDone) {
                    if (isCancelled()) throw CancellationException("Audio analysis cancelled")
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i)!!
                            val n = extractor.readSampleData(buf, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    } else if (o >= 0) {
                        if (info.size > 0 && channels > 0) {
                            val buf = codec.getOutputBuffer(o)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.nativeOrder())
                            val det = detector ?: PeakDetector(sampleRate).also { detector = it }
                            if (floatPcm) {
                                val fb = buf.asFloatBuffer()
                                val frames = fb.remaining() / channels
                                if (mono.size < frames) mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var s = 0f
                                    repeat(channels) { s += fb.get() }
                                    mono[f] = s / channels
                                }
                                det.feed(mono, frames)
                            } else {
                                val sb = buf.asShortBuffer()
                                val frames = sb.remaining() / channels
                                if (mono.size < frames) mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var s = 0f
                                    repeat(channels) { s += sb.get() / 32768f }
                                    mono[f] = s / channels
                                }
                                det.feed(mono, frames)
                            }
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
                val det = detector ?: return AudioAnalysis(emptyList(), FloatArray(0), System.currentTimeMillis() - started)
                val peaks = det.finish()
                return AudioAnalysis(peaks, downsample(det.envelope(), 600), System.currentTimeMillis() - started)
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun downsample(x: FloatArray, bins: Int): FloatArray {
        if (x.size <= bins) return x
        return FloatArray(bins) { b ->
            val s = b * x.size / bins
            val e = maxOf(s + 1, (b + 1) * x.size / bins)
            var m = 0f
            for (i in s until e) if (x[i] > m) m = x[i]
            m
        }
    }
}
