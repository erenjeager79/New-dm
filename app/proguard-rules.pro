# Flux Engine ProGuard / R8 Rules
-keepattributes *Annotation*, Signature
-keep class dev.flux.engine.model.** { *; }
-keep class dev.flux.app.data.db.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
