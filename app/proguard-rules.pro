# ProGuard / R8 rules for VietPhrase Browser

# Keep all native JNI method declarations and signatures
-keepclasseswithmembernames class * {
    native <methods>;
}

# Keep VietPhrase C++ engine & optional llama.cpp JNI bridges
-keep class com.vietphrase.browser.engine.NativeVietPhraseEngine { *; }
-keep class com.vietphrase.browser.engine.LocalLlamaEngine { *; }
-keep class com.vietphrase.browser.engine.AlignedSpan { *; }
-keep class com.vietphrase.browser.engine.AlignedResult { *; }
-keep class com.vietphrase.browser.engine.NameBinding { *; }
-keep class com.vietphrase.browser.engine.LockedTextResult { *; }
-keep class com.vietphrase.browser.engine.EngineStats { *; }

# Keep WebView JS bridge & @JavascriptInterface methods
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.vietphrase.browser.browser.WebViewConvertBridge { *; }
-keep class com.vietphrase.browser.browser.WebViewConvertBridge$* { *; }

# Keep data models & Room/SQLite persistence classes
-keep class com.vietphrase.browser.data.** { *; }

# R8 VerifyError workaround: outlining MainActivity's many Compose synthetic
# lambda accessors produced an invalid method (type Reference used as int).
# Keep the activity and its inner classes un-obfuscated/un-outlined.
-keep class com.vietphrase.browser.MainActivity { *; }
-keep class com.vietphrase.browser.MainActivity$* { *; }

# Keep foreground TTS service & ViewModel
-keep class com.vietphrase.browser.service.TtsPlaybackService { *; }
-keep class com.vietphrase.browser.BrowserViewModel {
    public <init>(android.app.Application);
}

# Keep Kotlin reflection / metadata / Compose debugging hints clean
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Suppress benign warnings from optional transitive deps
-dontwarn androidx.webkit.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
