package io.github.dovskyrick.abroll.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import io.github.dovskyrick.abroll.engine.Asset
import io.github.dovskyrick.abroll.engine.AssetKind
import kotlin.math.max

/** The main talking-head video. Width/height are display dimensions (rotation applied). */
data class ARoll(
    val uri: Uri,
    val name: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frame: Bitmap?,
) {
    val aspect: Float get() = if (height > 0) width.toFloat() / height else 16f / 9f
}

/** One B-roll item picked by the user. [asset] is what the engine sees. */
data class BRoll(
    val uri: Uri,
    val name: String,
    val asset: Asset,
    val thumb: Bitmap?,
)

object MediaProbe {

    fun probeARoll(context: Context, uri: Uri): ARoll {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(context, uri)
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("Could not read the video length")
            val (w, h) = displaySize(r)
            // Frames from MediaMetadataRetriever already have the rotation applied.
            val frame = r.getScaledFrameAtTime(
                duration * 1000 / 2, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 1280,
            )
            val fw = frame?.width ?: w
            val fh = frame?.height ?: h
            return ARoll(uri, displayName(context, uri), duration, fw, fh, frame)
        } finally {
            r.release()
        }
    }

    fun probeBRoll(context: Context, uri: Uri, id: String): BRoll {
        val type = context.contentResolver.getType(uri) ?: ""
        val name = displayName(context, uri)
        return if (type.startsWith("video")) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
                val thumb = r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 256)
                val (w, h) = if (thumb != null) thumb.width to thumb.height else displaySize(r)
                BRoll(uri, name, Asset(id, AssetKind.VIDEO, aspectOf(w, h), duration), thumb)
            } finally {
                r.release()
            }
        } else {
            // ImageDecoder applies EXIF rotation, so the thumbnail's shape is the true shape.
            val thumb = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val minSide = minOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize(max(1, minSide / 256))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            BRoll(uri, name, Asset(id, AssetKind.IMAGE, aspectOf(thumb.width, thumb.height)), thumb)
        }
    }

    private fun displaySize(r: MediaMetadataRetriever): Pair<Int, Int> {
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        return if (rot == 90 || rot == 270) h to w else w to h
    }

    private fun aspectOf(w: Int, h: Int) = if (w > 0 && h > 0) w.toFloat() / h else 1f

    private fun displayName(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "media"
}
