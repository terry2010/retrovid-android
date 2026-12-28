# RetroVid Android R8 rules
-keepattributes *Annotation*,InnerClasses,Signature,Exceptions,EnclosingMethod,SourceFile,LineNumberTable
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn io.ktor.**
-dontwarn org.jetbrains.annotations.**

# Keep app model & serializable graph
-keep class com.terry2010.retrovid.model.** { *; }
-keepclassmembers class com.terry2010.retrovid.model.** { *** Companion; }
-keepclasseswithmembers class com.terry2010.retrovid.model.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.terry2010.retrovid.model.**$$serializer { *; }

# Room generated implementations and DAO access
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class com.terry2010.retrovid.data.db.** { *; }
-keep class androidx.room.** { *; }
-dontwarn androidx.room.paging.**

# Ktor server module discovery & engine weaving-free reflection
-keep class io.ktor.server.** { *; }
-keep class io.ktor.network.** { *; }
-keep class io.ktor.http.** { *; }
-keep class io.ktor.utils.io.** { *; }
-keep class io.ktor.events.** { *; }
-keep class io.ktor.application.** { *; }
-keep class io.ktor.server.cio.** { *; }

# kotlinx.serialization runtime & generated serializers
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }

# OkHttp/Okio optional TLS providers
-keep class okhttp3.** { *; }
-keep class okio.** { *; }

# Keep enum entries used by name reflection
-keepclassmembers enum * { *; }
