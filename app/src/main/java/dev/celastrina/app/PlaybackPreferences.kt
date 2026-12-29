package dev.celastrina.app

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.C
import androidx.media3.common.Player

internal class PlaybackPreferences(private val storage: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("playback-choices", Context.MODE_PRIVATE))
    fun load() = PlaybackChoices(
        storage.getString("audio", null), when (val saved = storage.getString("subtitles", null)) {
            null -> SubtitlePreference.Default
            "off" -> SubtitlePreference.Off
            else -> SubtitlePreference.Language(saved)
        },
        storage.getFloat("speed", 1f).takeIf { it in playbackSpeeds } ?: 1f,
        SubtitleAppearance.entries.firstOrNull { it.name == storage.getString("appearance", null) } ?: SubtitleAppearance.Normal,
    )
    fun save(choices: PlaybackChoices) {
        require(choices.speed in playbackSpeeds)
        storage.edit().putString("audio", choices.audioLanguage).putString("subtitles", when (val subtitles = choices.subtitles) {
            SubtitlePreference.Default -> null
            SubtitlePreference.Off -> "off"
            is SubtitlePreference.Language -> subtitles.tag
        })
            .putFloat("speed", choices.speed).putString("appearance", choices.appearance.name).apply()
    }
}

/** Language preferences let Media3 fall back to supported tracks without losing the saved language. */
internal fun Player.applyPlaybackChoices(choices: PlaybackChoices) {
    setPlaybackSpeed(choices.speed)
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setPreferredAudioLanguage(choices.audioLanguage)
        .setPreferredTextLanguage(choices.subtitles.preferredLanguage)
        .setSelectUndeterminedTextLanguage(choices.subtitles == SubtitlePreference.Default)
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, choices.subtitles == SubtitlePreference.Off)
        .build()
}
