# Keep Shizuku UserService and AIDL stubs
-keep class com.killibre.app.shizuku.ShellUserService { *; }
-keep class com.killibre.app.shizuku.IShellUserService { *; }
-keep class com.killibre.app.shizuku.IShellUserService$* { *; }

# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.killibre.app.data.**$$serializer { *; }
-keepclassmembers class com.killibre.app.data.** { *** Companion; }
-keepclasseswithmembers class com.killibre.app.data.** { kotlinx.serialization.KSerializer serializer(...); }
