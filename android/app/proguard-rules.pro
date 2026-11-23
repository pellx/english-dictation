# Keep JavaScript entry points if shrinking is enabled in a future build.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
