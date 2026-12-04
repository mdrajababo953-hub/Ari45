# R8 / ProGuard keep rules for Chaquopy, IntegrityGuard, and Python-Kotlin callback bridge

-keep class com.chaquo.python.** { *; }
-dontwarn com.chaquo.python.**

-repackageclasses 'o'
-keep class com.example.python.PythonRuntimeManager$BridgeCallback {
    public *;
}

-keep class com.example.python.PythonRuntimeManager$PackageProgressCallback {
    public *;
}

# IntegrityGuard validates exact class/method structure of MainActivity, ComponentActivity, and ComposeView
-keep class com.example.MainActivity {
    public <init>();
    protected void onCreate(android.os.Bundle);
    protected void onResume();
}
-keepnames class androidx.activity.ComponentActivity
-keepnames class androidx.compose.ui.platform.ComposeView
-keep class com.example.service.PythonRunnerService { *; }

# Keep Firestore / Firebase model classes
-keep class com.example.firebase.** { *; }
