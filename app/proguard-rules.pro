# Proguard rules for Asisten Smart Scanning
-keep class com.smartscanning.efi.core.model.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
