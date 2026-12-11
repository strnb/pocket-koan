# Keep serialization metadata for kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

# Room generates code by name.
-keep class app.pocketkoan.data.db.** { *; }

# OkHttp platform warnings on Android.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# PDFBox is a desktop port: it references AWT, ImageIO and java.beans, which do not exist
# on Android. The text-extraction path used by read_document never touches them, but R8
# still resolves the references and fails the build without these rules.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn java.beans.**
-dontwarn org.apache.pdfbox.**
-dontwarn com.tom_roush.pdfbox.**
-keep class com.tom_roush.pdfbox.pdmodel.** { *; }
-keep class com.tom_roush.pdfbox.text.** { *; }
-keep class com.tom_roush.pdfbox.io.** { *; }
-keep class com.tom_roush.pdfbox.cos.** { *; }
-keep class com.tom_roush.pdfbox.android.** { *; }
