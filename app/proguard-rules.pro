# Media3 1.8's PlaybackVideoGraphWrapper constructs this builder by reflection.
# Its bundled rules retain the two methods but omit the no-argument constructor.
-keep class androidx.media3.effect.DefaultVideoFrameProcessor$Factory$Builder {
    public <init>();
    public *;
}
