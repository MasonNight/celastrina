# Loaded only with -PtestBuildType=release: production APK shrinking is unchanged.
# Separate instrumentation DEX calls these entry points; app R8 cannot see those callers.
# Keep the compiler-generated lambda factory, fixture builders and observed playback state,
# rather than entire Compose or Media3 packages.
# Instrumentation installs its composable fixture through the Kotlin default-argument bridge.
-keep class androidx.activity.compose.ComponentActivityKt {
    public static void setContent(...);
    public static void setContent$default(...);
}
-keep class androidx.compose.runtime.internal.ComposableLambdaKt {
    public static androidx.compose.runtime.internal.ComposableLambda composableLambdaInstance(int, boolean, java.lang.Object);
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
