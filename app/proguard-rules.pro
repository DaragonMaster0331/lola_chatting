# ONNX Runtime uses JNI and reflection.
-keep class ai.onnxruntime.** { *; }
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.lolaspeak.** { *** Companion; }
-keepclasseswithmembers class com.lolaspeak.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.lolaspeak.**$$serializer { *; }
