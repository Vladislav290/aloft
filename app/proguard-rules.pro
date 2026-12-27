# Activities, receivers and workers are referenced from the manifest or by WorkManager; R8 keeps them.
# The WebView bridge is called from JavaScript by name.
-keepclassmembers class io.github.aloft.ui.FlyoverBridge {
    @android.webkit.JavascriptInterface <methods>;
}
