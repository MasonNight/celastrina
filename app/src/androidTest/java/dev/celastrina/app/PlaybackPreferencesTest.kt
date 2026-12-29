package dev.celastrina.app

import androidx.activity.compose.setContent
import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

/** Persistence boundary: reopening the store models a fresh playback instance. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackPreferencesTest {
    @Test fun unavailable_languages_fall_back_without_erasing_choices_and_Off_survives_player_replacement() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val storage = context.getSharedPreferences("fixture-track-preferences", Context.MODE_PRIVATE)
        val preferences = PlaybackPreferences(storage)
        val video = java.io.File(context.cacheDir, "preference-video.mp4")
        val captions = java.io.File(context.cacheDir, "preference-captions.vtt")
        instrumentation.context.assets.open("video.mp4").use { input -> video.outputStream().use { input.copyTo(it) } }
        captions.writeText("WEBVTT\n\n00:00.000 --> 00:02.000\nFixture captions\n")
        fun item(language: String?) = androidx.media3.common.MediaItem.Builder().setUri(android.net.Uri.fromFile(video))
            .setSubtitleConfigurations(listOf(androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(captions))
                .setMimeType(androidx.media3.common.MimeTypes.TEXT_VTT).setLanguage(language).build())).build()
        var player: androidx.media3.exoplayer.ExoPlayer? = null
        try {
            val cases = listOf(
                SubtitlePreference.Language("ja") to "en",
                SubtitlePreference.Default to "en",
                SubtitlePreference.Default to null,
                SubtitlePreference.Language("en") to "en",
                SubtitlePreference.Off to "en",
            )
            for ((choice, language) in cases) {
                preferences.save(PlaybackChoices(audioLanguage = "ja", subtitles = choice, speed = 1.25f))
                val item = item(language)
                instrumentation.runOnMainSync {
                    player = androidx.media3.exoplayer.ExoPlayer.Builder(context).build().apply {
                        applyPlaybackChoices(PlaybackPreferences(storage).load())
                        setMediaItem(item)
                        prepare()
                    }
                }
                val deadline = android.os.SystemClock.uptimeMillis() + 10_000
                var ready = false
                while (!ready && android.os.SystemClock.uptimeMillis() < deadline) {
                    instrumentation.runOnMainSync { ready = player!!.playbackState == androidx.media3.common.Player.STATE_READY }
                    Thread.sleep(50)
                }
                assertTrue("Fixture plays despite unavailable preferred languages", ready)
                instrumentation.runOnMainSync {
                    assertEquals(1.25f, player!!.playbackParameters.speed)
                    assertEquals(choice == SubtitlePreference.Off, player!!.trackSelectionParameters.disabledTrackTypes.contains(androidx.media3.common.C.TRACK_TYPE_TEXT))
                    assertTrue(player!!.currentTracks.groups.any { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT })
                    if (choice == SubtitlePreference.Default || choice == SubtitlePreference.Language("en")) {
                        assertTrue("$choice selects sidecar with language $language", player!!.currentTracks.groups.any { group ->
                            group.type == androidx.media3.common.C.TRACK_TYPE_TEXT && group.isSelected
                        })
                    }
                    player!!.release()
                    player = null
                }
                assertEquals("ja", preferences.load().audioLanguage)
                assertEquals(choice, preferences.load().subtitles)
            }
            assertEquals(SubtitlePreference.Off, PlaybackPreferences(storage).load().subtitles)
        } finally {
            instrumentation.runOnMainSync { player?.release() }
            storage.edit().clear().commit()
            video.delete()
            captions.delete()
        }
    }

    @Test fun remote_can_open_settings_and_subtitles_and_restore_the_opener() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val activity = instrumentation.startActivitySync(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }) as androidx.activity.ComponentActivity
        var releasePlayer: (() -> Unit)? = null
        lateinit var player: androidx.media3.exoplayer.ExoPlayer
        try {
            instrumentation.runOnMainSync {
                player = androidx.media3.exoplayer.ExoPlayer.Builder(context).build()
                releasePlayer = { player.release() }
                activity.setContent {
                    androidx.tv.material3.MaterialTheme {
                        PlayerTransport("Menu fixture", player, playbackMenuActions(player) {})
                    }
                }
            }
            val remote = Remote(instrumentation)
            remote.await("Play focused") { it.focusedControlWithLabel { n -> n.contentDescription?.toString()?.contains("Play") == true } }
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            remote.await("Subtitles tracks focused") { it.focusedControlWithLabel { n -> n.text?.toString() == "Tracks" } }
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            remote.await("Off available") { it.focusedControlWithLabel { n -> n.text?.toString()?.contains("Off") == true } }
            remote.press(android.view.KeyEvent.KEYCODE_BACK)
            remote.await("Back returns to Tracks") { it.focusedControlWithLabel { n -> n.text?.toString() == "Tracks" } }
            remote.press(android.view.KeyEvent.KEYCODE_BACK)
            remote.await("Subtitles opener restored") { it.focusedControlWithLabel { n -> n.text?.toString() == "Subtitles" } }
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            remote.await("Settings audio focused") { it.focusedControlWithLabel { n -> n.text?.toString() == "Audio" } }
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            remote.press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            remote.await("Bounded speed choices focused") { it.focusedControlWithLabel { n -> n.text?.toString()?.contains("0.5") == true } }
        } finally { instrumentation.runOnMainSync { activity.finish(); releasePlayer?.invoke() } }
    }

    @Test fun existing_subtitle_values_survive_reopening_and_saving() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = context.getSharedPreferences("fixture-legacy-subtitles", Context.MODE_PRIVATE)
        try {
            for ((saved, expected) in listOf(
                null to SubtitlePreference.Default,
                "off" to SubtitlePreference.Off,
                "pt-BR" to SubtitlePreference.Language("pt-BR"),
            )) {
                storage.edit().clear().putString("subtitles", saved).commit()
                val choices = PlaybackPreferences(storage).load()
                assertEquals(expected, choices.subtitles)
                PlaybackPreferences(storage).save(choices)
                assertEquals(expected, PlaybackPreferences(storage).load().subtitles)
                assertEquals(saved, storage.getString("subtitles", null))
            }
        } finally { storage.edit().clear().commit() }
    }

    @Test fun unsupported_speed_is_rejected_and_invalid_persisted_values_use_readable_defaults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = context.getSharedPreferences("fixture-invalid-preferences", Context.MODE_PRIVATE)
        storage.edit().clear().putFloat("speed", Float.NaN).putString("appearance", "huge").commit()
        try {
            val preferences = PlaybackPreferences(storage)
            assertEquals(1f, preferences.load().speed)
            assertEquals(SubtitleAppearance.Normal, preferences.load().appearance)
            try {
                preferences.save(PlaybackChoices(speed = 99f))
                fail("Unsupported speed must be rejected")
            } catch (_: IllegalArgumentException) { }
        } finally { storage.edit().clear().commit() }
    }

    @Test fun choices_survive_reopening_without_leaking_to_another_installation_store() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = context.getSharedPreferences("fixture-player-first", Context.MODE_PRIVATE)
        val second = context.getSharedPreferences("fixture-player-second", Context.MODE_PRIVATE)
        first.edit().clear().commit()
        second.edit().clear().commit()
        try {
            PlaybackPreferences(first).save(PlaybackChoices(audioLanguage = "ja", subtitles = SubtitlePreference.Off, speed = 1.5f, appearance = SubtitleAppearance.Large))
            val reopened = PlaybackPreferences(first).load()
            assertEquals("ja", reopened.audioLanguage)
            assertEquals(SubtitlePreference.Off, reopened.subtitles)
            assertEquals(1.5f, reopened.speed)
            assertEquals(SubtitleAppearance.Large, reopened.appearance)
            assertEquals(PlaybackChoices(), PlaybackPreferences(second).load())
        } finally {
            first.edit().clear().commit()
            second.edit().clear().commit()
        }
    }
}
