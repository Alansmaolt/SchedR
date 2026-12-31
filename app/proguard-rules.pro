# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.schedule.rachelding.**$$serializer { *; }
-keepclassmembers class com.schedule.rachelding.** { *** Companion; }
-keepclasseswithmembers class com.schedule.rachelding.** { kotlinx.serialization.KSerializer serializer(...); }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# UnionPay SDK
-dontwarn com.unionpay.**
-keep class com.unionpay.** { *; }
