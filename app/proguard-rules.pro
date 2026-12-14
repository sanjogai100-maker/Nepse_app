# Anepse release ProGuard rules.
# The app parses JSON manually with org.json and loads images with Coil;
# there is no Gson/reflection serialization, so model rules stay narrow.

# Optimization and attributes
-optimizationpasses 5
-allowaccessmodification
-renamesourcefileattribute ""
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, Exceptions

# Strip all logging and printStackTrace in release builds
-assumenosideeffects class android.util.Log {
    public static *** *(...);
}
-assumenosideeffects class java.lang.Throwable {
    public void printStackTrace(...);
}

# Data models populated from JSON: keep fields and constructors so R8 does
# not strip members that are only touched through constructors/read sites.
-keep class com.anepse.app.FloorsheetData { <fields>; <init>(...); }
-keep class com.anepse.app.FloorsheetTrade { <fields>; <init>(...); }
-keep class com.anepse.app.StoredTrade { <fields>; <init>(...); }
-keep class com.anepse.app.TechnicalInfo { <fields>; <init>(...); }
-keep class com.anepse.app.GeneralInfo { <fields>; <init>(...); }
-keep class com.anepse.app.FundamentalQuarter { <fields>; <init>(...); }

# Enums
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Coil (image loading)
-keep public class * implements coil.ComponentRegistryKt
-keep class coil.** { *; }
-dontwarn coil.**
-dontwarn com.google.android.gms.**
-dontwarn org.chromium.net.**

# OkHttp / Okio / TLS platform providers (used transitively by Coil)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Kotlin Coroutines
-dontwarn kotlinx.coroutines.**

# org.json is provided by the Android runtime; do not warn about it.
-dontwarn org.json.**
