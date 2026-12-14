# Keep JNI bridge class and native method names intact for libytm_android_jni.so
-keep class me.kasvith.ytms.android.bridge.NativeCore { *; }
-keep class me.kasvith.ytms.android.bridge.CoreInfoData { *; }
-keepclassmembers class * {
    native <methods>;
}

# Keep kotlinx.serialization models & generated serializers
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class me.kasvith.ytms.android.model.** { *; }
-keep class me.kasvith.ytms.android.auth.EncryptedSessionRecord { *; }
-keep class me.kasvith.ytms.android.offline.DownloadedTrackRecord { *; }
-keep class me.kasvith.ytms.android.ui.theme.AppCustomSettings { *; }

-keepclassmembers class ** {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers class **$Companion {
    *** serializer(...);
}
-dontwarn kotlinx.serialization.**
-dontwarn okio.**
