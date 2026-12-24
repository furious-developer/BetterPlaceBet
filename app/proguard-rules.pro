-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.betterplacebet.**$$serializer { *; }
-keepclassmembers class com.betterplacebet.** { *** Companion; }
-keepclasseswithmembers class com.betterplacebet.** { kotlinx.serialization.KSerializer serializer(...); }
-keep class com.betterplacebet.domain.model.** { *; }
-keep class com.betterplacebet.data.local.** { *; }
-keep class com.betterplacebet.data.remote.** { *; }
-keep class com.betterplacebet.worker.** { *; }

# Retrofit / OkHttp
-dontwarn retrofit2.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}

# Koin, Tink & ViewModels
-keep class * extends androidx.lifecycle.ViewModel { <init>(...); }
-keep class * extends androidx.work.CoroutineWorker { <init>(...); }
-dontwarn org.koin.**
-dontwarn org.slf4j.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.crypto.tink.**
