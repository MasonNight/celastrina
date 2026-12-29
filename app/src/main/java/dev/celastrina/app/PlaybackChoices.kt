package dev.celastrina.app

/** Bounded, installation-local choices. Track absence never writes to this store. */
internal enum class SubtitleAppearance(val fraction: Float) { Small(.04f), Normal(.0533f), Large(.07f) }
internal val playbackSpeeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f)
internal data class PlaybackChoices(
    val audioLanguage: String? = null,
    val subtitles: SubtitlePreference = SubtitlePreference.Default,
    val speed: Float = 1f,
    val appearance: SubtitleAppearance = SubtitleAppearance.Normal,
) {
    init { require(speed in playbackSpeeds) { "Unsupported playback speed" } }
}

internal sealed interface SubtitlePreference {
    val preferredLanguage: String?
        get() = when (this) {
            Default -> "en"
            Off -> null
            is Language -> tag
        }

    data object Default : SubtitlePreference
    data object Off : SubtitlePreference
    data class Language(val tag: String) : SubtitlePreference
}
