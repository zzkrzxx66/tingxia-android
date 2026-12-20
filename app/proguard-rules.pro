# TingXia app-specific R8 rules. Release minification is enabled; AndroidX,
# Media3, Room and Hilt provide their own consumer rules.

# Optional desktop artwork code in jaudiotagger; Android cover handling is guarded.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**

# jaudiotagger resolves ID3 frame bodies, tag fields, and audio format codecs via reflection.
-keep class org.jaudiotagger.tag.id3.framebody.** { *; }
-keep class org.jaudiotagger.tag.id3.** { <init>(...); }
-keep class org.jaudiotagger.tag.mp4.** { <init>(...); }
-keep class org.jaudiotagger.tag.flac.** { <init>(...); }
-keep class org.jaudiotagger.tag.vorbiscomment.** { <init>(...); }
-keep class org.jaudiotagger.tag.images.** { *; }
-keepclassmembers enum org.jaudiotagger.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
