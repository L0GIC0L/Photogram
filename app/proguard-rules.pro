# LiteRT-LM calls back into its Kotlin classes from native code and uses reflection/Gson.
-keep class com.google.ai.edge.litertlm.** { *; }
-keep class com.google.gson.** { *; }
-keepattributes Signature, *Annotation*, InnerClasses, EnclosingMethod
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn kotlin.reflect.**
-keep class kotlin.Metadata { *; }

# kotlinx.serialization
-keepclassmembers @kotlinx.serialization.Serializable class com.l0gic0l.larder.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
