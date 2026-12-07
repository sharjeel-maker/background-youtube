# Keep WebInterface JS bridge if needed
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
