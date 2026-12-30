# EmailScoutier ProGuard / R8 Rules
# Apply these when enabling isMinifyEnabled = true for Google Play release builds.

# Preserve Kotlin metadata and Firestore/Compose @Keep annotations
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Preserve Firestore data models used for reflection serialization
-keep class com.example.data.model.** { *; }

# Moshi & Retrofit
-keep class com.example.data.remote.GmailProfileResponse { *; }
-keep class com.example.data.remote.GmailSendRequest { *; }
-keep class com.example.data.remote.GmailSendResponse { *; }
-keep class com.example.data.remote.GoogleUserInfoResponse { *; }
-keepclassmembers class com.example.data.remote.**JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
}
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn retrofit2.**
