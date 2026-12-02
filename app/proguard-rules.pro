# Project-specific R8 rules. Libraries (OkHttp, CameraX, Hilt, Room, Coroutines, DataStore,
# Compose, Coil) ship their own consumer rules, so no blanket keeps are needed for them.

-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault
-keepattributes *Annotation*

# --- Gson (reflection-based) ---
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Models serialized with Gson. Field names matter: DiagnosisDisplay is persisted as JSON in
# leaf_sessions.diagnosisResult, so obfuscating these would make saved diagnoses unreadable.
-keep class com.leafdoc.app.data.model.** { *; }
-keep class com.leafdoc.app.data.remote.** { *; }

# OkHttp optional platform integrations
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
