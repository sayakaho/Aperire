# Preserve stack trace line numbers without exposing original source filenames.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WebView JS bridge methods invoked reflectively by Chromium JavaBridge.
-keepclassmembers class com.dollchestra.aperire.ui.reader.engine.ReaderBridgeRouter {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.dollchestra.aperire.ui.reader.engine.WebBridgeHandler {
    @android.webkit.JavascriptInterface <methods>;
}

# Optional codecs referenced by Apache Commons Compress (unused by EPUB/ZIP paths).
-dontwarn com.github.luben.zstd.ZstdInputStream
-dontwarn org.tukaani.xz.MemoryLimitException
-dontwarn org.tukaani.xz.SingleXZInputStream
-dontwarn org.tukaani.xz.XZInputStream
