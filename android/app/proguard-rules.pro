# NewPipeExtractor (YouTube Music) and the JavaScript engine it uses
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-dontwarn javax.script.**
-dontwarn jdk.dynalink.**
-dontwarn java.beans.**

# Download records are saved as JSON with Gson, which needs the real field names
-keep class com.islet.android.youtube.DownloadRecord { *; }
-keep class com.islet.android.youtube.DownloadState { *; }
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.islet.android.youtube.Playlist { *; }
-keep class com.islet.android.youtube.YtSong { *; }
-keep class com.islet.android.youtube.LyricsRepository$Saved { *; }
-keep class com.islet.android.youtube.LyricsRepository$Line { *; }
