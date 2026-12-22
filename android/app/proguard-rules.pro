# JNA rules for UniFFI Kotlin bindings
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keepclassmembers class * extends com.sun.jna.** { public *; }
-keepattributes *Annotation*,EnclosingMethod,Signature,InnerClasses
-dontwarn java.awt.**
-dontwarn javax.swing.**

# UniFFI generated bindings
-keep class com.luminacalc.ffi.** { *; }
-keep class uniffi.** { *; }
