# PaySentry Android ProGuard (default — no minify, rules kept for future use)
-keep class org.web3j.** { *; }
-dontwarn okhttp3.**
-dontwarn org.slf4j.**

# Reown AppKit (WalletConnect) — JNA / uniffi native bindings (per Reown docs).
-keepattributes *Annotation*
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-dontwarn com.sun.jna.**
-keep class uniffi.** { *; }
-dontwarn uniffi.**
-keep class com.reown.** { *; }
-dontwarn com.reown.**