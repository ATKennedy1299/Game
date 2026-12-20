# kotlinx.serialization: keep generated serializers for our save data.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class com.apogee.game.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.apogee.game.**$$serializer { *; }
