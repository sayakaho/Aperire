package com.dollchestra.aperire.ui.components.book.procedural

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

internal const val COVER_CANVAS_W = 266f
internal const val COVER_CANVAS_H = 375f

internal enum class CoverComposition {
    FLOATING,
    FRAMED_APERTURE,
    EDGE_BLEED,
    SPLIT_BAND,
}

internal enum class CoverMotifGroup {
    STUDY,
    NATURE,
    SPACE,
    MIND,
}

internal enum class CoverMotifKind(val group: CoverMotifGroup) {
    STACKED_BOOKS(CoverMotifGroup.STUDY),
    OPEN_BOOK(CoverMotifGroup.STUDY),
    CERAMIC_VASE(CoverMotifGroup.STUDY),
    WARM_TEACUP(CoverMotifGroup.STUDY),
    HOURGLASS(CoverMotifGroup.STUDY),
    DESK_LAMP(CoverMotifGroup.STUDY),

    BOTANICAL_SPRIG(CoverMotifGroup.NATURE),
    HILLS_AND_MOON(CoverMotifGroup.NATURE),
    GINKGO_LEAF(CoverMotifGroup.NATURE),
    PAPER_BOAT(CoverMotifGroup.NATURE),
    CLOUD_AND_RAIN(CoverMotifGroup.NATURE),

    SUNLIT_WINDOW(CoverMotifGroup.SPACE),
    ARCHWAY_STEPS(CoverMotifGroup.SPACE),
    ARCHED_BRIDGE(CoverMotifGroup.SPACE),

    HAND_SPARK(CoverMotifGroup.MIND),
    MARGINALIA_LOOP(CoverMotifGroup.MIND),
}

internal data class HumanistCoverPalette(
    val background: Color,
    val ink: Color,
    val wash: Color,
    val washSecondary: Color,
    val rule: Color,
    val splitTopBackground: Color,
    val splitTopInk: Color,
    val splitTopRule: Color,
    val isDark: Boolean,
)

internal data class ProceduralCoverSpec(
    val seed: Long,
    val palette: HumanistCoverPalette,
    val composition: CoverComposition,
    val motif: CoverMotifKind,
)

internal class CoverRng(seed: Long) {
    private var state: Long = seed

    fun nextLong(): Long {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun nextFloat(): Float {
        val bits = (nextLong() ushr 40).toInt()
        return bits / 16777216f
    }

    fun range(minValue: Float, maxValue: Float): Float = minValue + (maxValue - minValue) * nextFloat()

    fun nextInt(bound: Int): Int {
        require(bound > 0)
        val raw = nextLong() ushr 1
        return (raw % bound.toLong()).toInt()
    }

    fun nextBoolean(probability: Float = 0.5f): Boolean = nextFloat() < probability

    fun sign(): Float = if (nextBoolean()) 1f else -1f

    fun angle(): Float = nextFloat() * (PI.toFloat() * 2f)

    fun <T> pick(items: List<T>): T = items[nextInt(items.size)]
}

internal fun fnv1a64(text: String): Long {
    var hash = -0x340d631b7bdddcdbL
    val bytes = text.toByteArray(Charsets.UTF_8)
    for (b in bytes) {
        hash = hash xor (b.toLong() and 0xFFL)
        hash *= 0x100000001b3L
    }
    return hash
}

internal fun hslToColor(hueDegrees: Float, saturationPercent: Float, lightnessPercent: Float): Color {
    val h = ((hueDegrees % 360f) + 360f) % 360f
    val s = (saturationPercent / 100f).coerceIn(0f, 1f)
    val l = (lightnessPercent / 100f).coerceIn(0f, 1f)
    val a = s * min(l, 1f - l)
    fun channel(n: Int): Float {
        val k = (n + h / 30f) % 12f
        return (l - a * max(min(min(k - 3f, 9f - k), 1f), -1f)).coerceIn(0f, 1f)
    }
    return Color(red = channel(0), green = channel(8), blue = channel(4))
}

internal fun resolveProceduralCoverSpec(
    cleanTitle: String,
    isDarkSurface: Boolean,
): ProceduralCoverSpec {
    val seed = fnv1a64(cleanTitle)
    val rng = CoverRng(seed)
    val palette = generateHumanistPalette(rng, isDarkSurface)
    val motif = selectMotifWithSemanticHint(cleanTitle, rng)
    val composition = selectComposition(motif, rng)
    return ProceduralCoverSpec(
        seed = seed,
        palette = palette,
        composition = composition,
        motif = motif,
    )
}

internal fun generateHumanistPalette(
    rng: CoverRng,
    isDarkSurface: Boolean,
): HumanistCoverPalette {
    val anchor = PALETTE_ANCHORS[rng.nextInt(PALETTE_ANCHORS.size)]
    val hue = anchor.bgHue + rng.range(-3f, 3f)
    val sat = anchor.bgSat + rng.range(-2f, 2f)
    val rawLight = anchor.bgLight + rng.range(-1.2f, 1.2f)
    // Soften bright paper surfaces slightly on dark OLED shelves to avoid harsh glare.
    val bgLight = if (isDarkSurface && !anchor.isDark && rawLight > 82f) rawLight - 5.5f else rawLight
    val bg = hslToColor(hue, sat, bgLight)
    val ruleAlpha = if (anchor.isDark) 0.18f else 0.15f

    val paperBg = hslToColor(41f, 26f, if (isDarkSurface) 88f else 93.5f)
    val paperInk = Color(0xFF1B1917)
    val splitTopBg = if (anchor.isDark || anchor.bgLight < 84f) paperBg else anchor.washSecondary
    val splitTopInk = paperInk

    return HumanistCoverPalette(
        background = bg,
        ink = anchor.ink,
        wash = anchor.wash,
        washSecondary = anchor.washSecondary,
        rule = anchor.ink.copy(alpha = ruleAlpha),
        splitTopBackground = splitTopBg,
        splitTopInk = splitTopInk,
        splitTopRule = splitTopInk.copy(alpha = 0.15f),
        isDark = anchor.isDark,
    )
}

private data class PaletteAnchor(
    val bgHue: Float,
    val bgSat: Float,
    val bgLight: Float,
    val isDark: Boolean,
    val ink: Color,
    val wash: Color,
    val washSecondary: Color,
)

private val PALETTE_ANCHORS = listOf(
    PaletteAnchor(42f, 32f, 94f, false, Color(0xFF1B1917), Color(0xFFD97757), Color(0xFFE6DEC8)),
    PaletteAnchor(38f, 26f, 89f, false, Color(0xFF1C1B18), Color(0xFF7E926B), Color(0xFFDDD3BF)),
    PaletteAnchor(15f, 56f, 61f, false, Color(0xFF1A1715), Color(0xFFF5EDE0), Color(0xFFC46243)),
    PaletteAnchor(36f, 7f, 10f, true, Color(0xFFF2ECE1), Color(0xFFD97757), Color(0xFF2C2925)),
    PaletteAnchor(140f, 18f, 78f, false, Color(0xFF181C19), Color(0xFFF4EFE4), Color(0xFF98AE9E)),
    PaletteAnchor(33f, 30f, 82f, false, Color(0xFF1D1915), Color(0xFFC76D4D), Color(0xFFEFE7D8)),
    PaletteAnchor(207f, 25f, 79f, false, Color(0xFF171B20), Color(0xFFF5F0E6), Color(0xFF8BA4B8)),
    PaletteAnchor(154f, 16f, 14f, true, Color(0xFFF0EBE0), Color(0xFFD4A86A), Color(0xFF2C3A32)),
    PaletteAnchor(14f, 42f, 80f, false, Color(0xFF1E1816), Color(0xFFF7F1E7), Color(0xFFC68978)),
    PaletteAnchor(44f, 25f, 93f, false, Color(0xFF191A1C), Color(0xFF6A94B5), Color(0xFFE4DFD4)),
    PaletteAnchor(22f, 17f, 14f, true, Color(0xFFF2ECE2), Color(0xFFC97859), Color(0xFF342A24)),
    PaletteAnchor(84f, 17f, 67f, false, Color(0xFF171A13), Color(0xFFF4EFE5), Color(0xFF8B9977)),
)

private val MOTIFS_BY_GROUP: Map<CoverMotifGroup, List<CoverMotifKind>> =
    CoverMotifKind.entries.groupBy { it.group }

private val NATURE_KEYWORDS = listOf(
    "山", "海", "江", "湖", "河", "雪", "月", "云", "雨", "风", "舟", "船", "浪",
    "花", "草", "木", "树", "林", "竹", "兰", "秋", "春", "夏", "冬", "森", "岛",
    "sea", "river", "moon", "wind", "rain", "forest", "garden", "spring", "winter", "mountain",
)

private val SPACE_KEYWORDS = listOf(
    "门", "門", "窗", "城", "屋", "庭", "桥", "橋", "塔", "院", "阁", "楼", "路", "街",
    "room", "house", "gate", "bridge", "window", "city", "castle", "tower", "arch",
)

private val STUDY_KEYWORDS = listOf(
    "书", "書", "史", "纪", "记", "記", "时间", "時間", "百年", "茶", "灯", "燈", "诗", "詩",
    "history", "time", "century", "book", "letters", "diary", "chronicle", "essay",
)

private val MIND_KEYWORDS = listOf(
    "思", "论", "論", "心", "梦", "夢", "哲学", "美学", "设计", "星", "光", "悟",
    "thinking", "mind", "design", "philosophy", "meditation", "logic", "dream", "art",
)

internal fun detectSemanticMotifGroup(cleanTitle: String): CoverMotifGroup? {
    val lowered = cleanTitle.lowercase()
    return when {
        SPACE_KEYWORDS.any { lowered.contains(it) } -> CoverMotifGroup.SPACE
        NATURE_KEYWORDS.any { lowered.contains(it) } -> CoverMotifGroup.NATURE
        MIND_KEYWORDS.any { lowered.contains(it) } -> CoverMotifGroup.MIND
        STUDY_KEYWORDS.any { lowered.contains(it) } -> CoverMotifGroup.STUDY
        else -> null
    }
}

private fun selectMotifWithSemanticHint(cleanTitle: String, rng: CoverRng): CoverMotifKind {
    val hinted = detectSemanticMotifGroup(cleanTitle)
    val allMotifs = CoverMotifKind.entries
    if (hinted != null && rng.nextFloat() < 0.72f) {
        val groupPool = MOTIFS_BY_GROUP[hinted].orEmpty()
        if (groupPool.isNotEmpty()) return rng.pick(groupPool)
    }
    return rng.pick(allMotifs)
}

private fun selectComposition(motif: CoverMotifKind, rng: CoverRng): CoverComposition {
    val roll = rng.nextFloat()
    // Edge-spanning landscapes naturally favor floating/bleed/aperture over split band.
    if (motif == CoverMotifKind.HILLS_AND_MOON || motif == CoverMotifKind.PAPER_BOAT) {
        return when {
            roll < 0.45f -> CoverComposition.EDGE_BLEED
            roll < 0.75f -> CoverComposition.FRAMED_APERTURE
            else -> CoverComposition.SPLIT_BAND
        }
    }
    return when {
        roll < 0.48f -> CoverComposition.FLOATING
        roll < 0.68f -> CoverComposition.FRAMED_APERTURE
        roll < 0.84f -> CoverComposition.SPLIT_BAND
        else -> CoverComposition.EDGE_BLEED
    }
}
