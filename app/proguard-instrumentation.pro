# Loaded only with -PtestBuildType=release: production APK shrinking is unchanged.
# Separate instrumentation DEX calls these entry points; app R8 cannot see those callers.
# Keep the compiler-generated lambda factory, fixture builders and observed playback state,
# rather than entire Compose or Media3 packages.
# Instrumentation installs its composable fixture through the Kotlin default-argument bridge.
-keep class androidx.activity.compose.ComponentActivityKt {
    public static void setContent(...);
    public static void setContent$default(...);
}
# Composable bodies generated into the test APK call this compiler/runtime ABI directly.
# Keep its public entry points together, including tracing and restart-group helpers,
# so R8 cannot prune APIs based only on composable bodies inside the application.
-keep class androidx.compose.runtime.ComposerKt { public static *; }
-keep interface androidx.compose.runtime.Composer { *; }
-keep class androidx.compose.runtime.Composer$Companion { public *; }
-keep interface androidx.compose.runtime.ScopeUpdateScope { *; }
-keep class androidx.compose.runtime.RecomposeScopeImplKt { public static *; }
-keep class androidx.compose.runtime.internal.ComposableLambdaKt {
    public static *;
}
-keep interface androidx.compose.runtime.internal.ComposableLambda { *; }
-keep class androidx.media3.exoplayer.ExoPlayer$Builder {
    public <init>(android.content.Context);
    public androidx.media3.exoplayer.ExoPlayer build();
}
-keep interface androidx.media3.common.Player {
    public *** getCurrentMediaItem();
    public *** getPlaybackState();
    public *** getPlayWhenReady();
    public *** getPlaybackParameters();
    public *** getTrackSelectionParameters();
    public *** getCurrentTracks();
    public void setPlayWhenReady(boolean);
    public void setMediaItem(androidx.media3.common.MediaItem);
    public void prepare();
    public void pause();
    public void play();
}
-keep class androidx.media3.common.MediaItem {
    public static *** fromUri(android.net.Uri);
    public androidx.media3.common.MediaItem$LocalConfiguration localConfiguration;
}
-keep class androidx.media3.common.MediaItem$Builder {
    public <init>();
    public *** setUri(android.net.Uri);
    public *** setSubtitleConfigurations(java.util.List);
    public *** build();
}
-keep class androidx.media3.common.MediaItem$SubtitleConfiguration$Builder {
    public <init>(android.net.Uri);
    public *** setMimeType(java.lang.String);
    public *** setLanguage(java.lang.String);
    public *** build();
}
-keep class androidx.media3.common.Tracks {
    public *** getGroups();
}
-keep class androidx.media3.common.Tracks$Group {
    public *** getType();
    public *** isSelected();
}
-keepclassmembers class androidx.media3.common.PlaybackParameters { public float speed; }
-keepclassmembers class androidx.media3.common.TrackSelectionParameters { public *** disabledTrackTypes; }
-keepclassmembers class androidx.media3.common.MediaItem$LocalConfiguration { public android.net.Uri uri; }

# Fixture menus emit Text and request input focus from the separate test DEX.
-keep class androidx.tv.material3.TextKt {
    public static void Text(...);
}
-keep class androidx.compose.ui.focus.FocusRequester {
    public void requestFocus();
}

# Fixture composition also calls these file-level APIs, which can disappear entirely.
-keep class androidx.tv.material3.MaterialThemeKt { public static *; }
-keep class androidx.tv.material3.ButtonKt { public static *; }
-keep class androidx.compose.ui.focus.FocusRequesterModifierKt { public static *; }

# AndroidX test infrastructure may use the future adapter even when app callers do not.
-keep class androidx.concurrent.futures.CallbackToFutureAdapter { public *; }
-keep class androidx.concurrent.futures.CallbackToFutureAdapter$Completer { public *; }
-keep interface androidx.concurrent.futures.CallbackToFutureAdapter$Resolver { *; }
