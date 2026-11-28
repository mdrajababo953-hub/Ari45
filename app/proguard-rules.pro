# R8 / ProGuard keep rules for Chaquopy and Python-Kotlin callback bridge

-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**

-keep class com.example.python.PythonRuntimeManager$BridgeCallback {
    public *;
}

-keepclassmembers class com.example.python.PythonRuntimeManager {
    public *;
}
