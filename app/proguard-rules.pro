# Project files are read and written with kotlinx.serialization; keep the generated serializers.
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.tonyvid.core.model.**$$serializer { *; }
-keepclassmembers class com.tonyvid.core.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.tonyvid.core.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep enum com.tonyvid.core.model.** { *; }
