# ProGuard / R8 rules for KMP + Ktor + Kotlinx Serialization + Koin

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class org.apagar.shared.**$$serializer { *; }
-keepclassmembers class org.apagar.shared.** {
    *** Companion;
}
-keepclasseswithmembers class org.apagar.shared.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor / CIO / OkHttp
-dontwarn io.ktor.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Koin
-keep class org.apagar.shared.data.service.TinyNative { *; }
-keep class org.apagar.shared.data.service.LlamaNative { *; }
-keep class org.koin.** { *; }

# LiteRT-LM (JNI callbacks, configs, exceptions — AAR ships without consumer ProGuard rules)
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class * implements com.google.ai.edge.litertlm.LiteRtLmJni$JniMessageCallback { *; }
-keep class * implements com.google.ai.edge.litertlm.LiteRtLmJni$JniInferenceCallback { *; }
