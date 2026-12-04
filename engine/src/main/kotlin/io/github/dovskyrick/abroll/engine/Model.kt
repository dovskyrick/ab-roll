package io.github.dovskyrick.abroll.engine

/** Rectangle in normalized frame coordinates: (0,0) is top-left, (1,1) is bottom-right. */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
    val area get() = width * height

    fun intersects(o: NormRect, gap: Float = 0f): Boolean =
        left < o.right + gap && o.left < right + gap && top < o.bottom + gap && o.top < bottom + gap

    fun offset(dx: Float, dy: Float) = NormRect(left + dx, top + dy, right + dx, bottom + dy)

    companion object {
        /** A sensible default exclusion zone for a centred talking head. */
        val DEFAULT_SUBJECT = NormRect(0.30f, 0.12f, 0.70f, 0.95f)
    }
}

enum class AssetKind { IMAGE, VIDEO }

/**
 * A B-roll asset.
 * @param aspect pixel width / pixel height (after rotation).
 * @param naturalDurationMs clip length for videos, null for images.
 */
data class Asset(
    val id: String,
    val kind: AssetKind,
    val aspect: Float,
    val naturalDurationMs: Long? = null,
)

/** Size classes: share of the frame area and the "crowding weight" used by the budget. */
enum class SizeClass(val areaFraction: Float, val weight: Float) {
    S(0.06f, 1.0f),
    M(0.10f, 1.5f),
    L(0.15f, 2.0f);

    fun smaller(): SizeClass? = if (ordinal == 0) null else entries[ordinal - 1]
}

/**
 * One scheduled B-roll appearance. The element appears at [startMs] and disappears at [endMs].
 * The asset is centre-cropped to fill [rect] (whose shape may differ slightly from the asset's).
 */
data class Placement(
    val assetId: String,
    val startMs: Long,
    val endMs: Long,
    val rect: NormRect,
    val size: SizeClass,
    val fadeInMs: Long,
    val fadeOutMs: Long,
) {
    val durationMs get() = endMs - startMs
    fun overlaps(s: Long, e: Long) = startMs < e && s < endMs
    fun activeAt(t: Long) = t in startMs until endMs
}
