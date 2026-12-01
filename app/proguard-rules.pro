# Keep serialization metadata for kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

# Room generates code by name.
-keep class app.pocketkoan.data.db.** { *; }

# OkHttp platform warnings on Android.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
