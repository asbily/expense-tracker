# Asbily Expense Tracker Android WebView Wrapper Proguard Rules
-keepclassmembers class com.asbily.expensetracker.MainActivity$AndroidBridge {
    @android.webkit.JavascriptInterface <methods>;
}

# Unity Ads SDK rules
-keepattributes Exceptions,InnerClasses,Signature,Deprecated,SourceFile,LineNumberTable
-dontwarn com.unity3d.**
-keep class com.unity3d.ads.** { *; }
-keep class com.unity3d.services.** { *; }
