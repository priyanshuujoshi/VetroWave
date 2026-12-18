package com.music.bitchord.data.settings

/**
 * Stream bitrate ceiling on the YouTube fallback path — MEDIUM, HIGH and
 * LOSSLESS all mean "whatever the best available Opus format is" there; what
 * actually tells them apart is which other sources are allowed to answer
 * *before* YouTube gets asked. That part is [permits], and the rungs read:
 *
 * - [LOSSLESS] — the user's own addons and JioSaavn both asked.
 * - [HIGH] — the addons skipped, JioSaavn asked.
 * - [MEDIUM] and [LOW] — both skipped; YouTube's own Opus ladder is all there
 *   is, capped at [maxKbps].
 *
 * [hourly] is what the ceiling costs in data over an hour of listening, which
 * is the only part of this a user actually cares about on a metered plan.
 */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best available · ~171 kbps Opus", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "JioSaavn up to 320kbps, YouTube fallback", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your addons + JioSaavn, bit-exact where available", "300+ MB/hr"),
    ;
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}

/** Visual style of the scrubber inside the expanded player. */
enum class SeekbarStyle {
    STANDARD,
    WAVEFORM,
}

/** Visual style of the album cover inside the expanded player. */
enum class ArtworkStyle {
    PLAIN,
    IMMERSIVE,
    VINYL,
    VINYL_LEGACY,
}

/** Translucency material used by VetroWave glass bars and sheets. */
enum class GlassStyle {
    FROSTED,
    CLEAR,
    SOLID,
}

/**
 * Which glass treatment the floating navigation bar uses:
 * [CLASSIC] keeps VetroWave's original frosted glass and rimmed flat pill,
 * [LIQUID] uses BitChord v1.11's clearer lens-refracting liquid glass.
 */
enum class GlassAnimationStyle {
    CLASSIC,
    LIQUID,
}

/** Curated VetroWave aura, classic, light, and custom themes. */
enum class VetroThemePreset {
    EMBER_SPECTRUM,
    ARCTIC_HORIZON,
    COBALT_CLOUD,
    NEON_PRISM,
    PRISMATIC_MIST,
    INDIGO_SUNSET,
    SOLAR_ECLIPSE,
    PRISM_RIDGES,
    CITRINE_OCEAN,
    VETROWAVE_CLASSIC,
    COBALT_SKY,
    DEEP_NAVY,
    OCEAN_SLATE,
    GOLDEN_GATE,
    PACIFIC_TEAL,
    VIOLET_DUSK,
    CRIMSON_VELVET,
    EMERALD_NIGHT,
    OBSIDIAN_STUDIO,
    NORMAL_DARK,
    CLASSIC_GREY,
    AMOLED_PITCH,
    AMOLED_WHITE,
    SAKURA_ROSE,
    PURE_FROST,
    SKY_PORCELAIN,
    LAVENDER_MIST,
    PEACH_SILK,
    MINT_BREEZE,
    ROSE_QUARTZ,
    CUSTOM,
}
