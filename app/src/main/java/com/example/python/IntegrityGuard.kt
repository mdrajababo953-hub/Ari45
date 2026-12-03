package com.example.python

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.os.Process
import android.view.ViewGroup
import com.example.MainActivity
import com.example.R
import com.example.service.PythonRunnerService
import kotlin.system.exitProcess

object IntegrityGuard {

  private val ALLOWED_ACTIVITIES = setOf(
    "com.example.MainActivity",
    "androidx.compose.ui.tooling.PreviewActivity",
    "androidx.activity.ComponentActivity",
    "com.google.firebase.auth.internal.GenericIdpActivity",
    "com.google.firebase.auth.internal.RecaptchaActivity",
    "androidx.credentials.playservices.HiddenActivity",
    "androidx.credentials.playservices.IdentityCredentialApiHiddenActivity",
    "com.google.android.gms.auth.api.signin.internal.SignInHubActivity",
    "com.google.android.gms.common.api.GoogleApiActivity",
    "com.google.android.play.core.common.PlayCoreDialogWrapperActivity",
  )

  private val ALLOWED_SERVICES = setOf(
    "com.example.service.PythonRunnerService",
    "com.google.firebase.components.ComponentDiscoveryService",
    "androidx.credentials.playservices.CredentialProviderMetadataHolder",
    "com.google.android.gms.auth.api.signin.RevocationBoundService",
    "com.google.android.gms.metadata.ModuleDependencies",
  )

  private val ALLOWED_MAIN_METHODS = setOf("onCreate", "onResume")

  @Suppress("DEPRECATION")
  fun verify(context: Context, activity: Activity? = null): Boolean {
    return try {
      if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) {
        return false
      }
      val appCtx = context.applicationContext
      val pkgName = appCtx.packageName
      if (!RuntimeVault.isPackageDigestValid(pkgName)) {
        return false
      }

      val resName = appCtx.getString(R.string.app_name)
      if (!RuntimeVault.isAppNameDigestValid(resName)) {
        return false
      }

      val dbId = appCtx.getString(R.string.firestore_database_id)
      if (!RuntimeVault.isFirestoreDbDigestValid(dbId)) {
        return false
      }

      if (!RuntimeVault.isAdminEmailDigestValid(com.example.firebase.VipAndPresenceRepository.ADMIN_EMAIL)) {
        return false
      }

      val appInfo = appCtx.applicationInfo
      if (appInfo.className != null && appInfo.className != "android.app.Application") {
        return false
      }
      val nonLoc = appInfo.nonLocalizedLabel?.toString()
      if (nonLoc != null && !RuntimeVault.isAppNameDigestValid(nonLoc)) {
        return false
      }
      if (appInfo.labelRes != 0) {
        val manifestResName = appCtx.getString(appInfo.labelRes)
        if (!RuntimeVault.isAppNameDigestValid(manifestResName)) {
          return false
        }
      }

      val pm = appCtx.packageManager
      val pmLabel = appInfo.loadLabel(pm).toString()
      if (!RuntimeVault.isAppNameDigestValid(pmLabel)) {
        return false
      }

      if (!verifyManifestComponents(pm, pkgName)) {
        return false
      }

      if (!verifyMainActivityStructure()) {
        return false
      }

      if (activity != null && !verifyActivityViewTree(activity)) {
        return false
      }

      val bundle = RuntimeVault.resolveVerifiedBundle(appCtx, pmLabel, pkgName)
      bundle != null &&
        bundle.endpoints.size == 3 &&
        bundle.sealedName.isNotEmpty() &&
        bundle.sealedSecret.isNotEmpty()
    } catch (_: Throwable) {
      false
    }
  }

  @Suppress("DEPRECATION")
  private fun verifyManifestComponents(pm: PackageManager, pkgName: String): Boolean {
    val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
    val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(flags.toLong()))
    } else {
      pm.getPackageInfo(pkgName, flags)
    }

    val activities = pkgInfo.activities ?: return false
    if (activities.none { it.name == MainActivity::class.java.name }) {
      return false
    }
    for (act in activities) {
      if (act.name !in ALLOWED_ACTIVITIES) {
        return false
      }
    }

    val services = pkgInfo.services ?: return false
    if (services.none { it.name == PythonRunnerService::class.java.name }) {
      return false
    }
    for (svc in services) {
      if (svc.name !in ALLOWED_SERVICES) {
        return false
      }
    }

    val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
      addCategory(Intent.CATEGORY_LAUNCHER)
      `package` = pkgName
    }
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
      pm.queryIntentActivities(launcherIntent, 0)
    }
    if (resolved.size != 1 || resolved[0].activityInfo?.name != MainActivity::class.java.name) {
      return false
    }
    return true
  }

  private fun verifyMainActivityStructure(): Boolean {
    val cls = MainActivity::class.java
    if (cls.superclass?.name != "androidx.activity.ComponentActivity") {
      return false
    }
    val ctors = cls.declaredConstructors
    if (ctors.size != 1 || ctors[0].parameterTypes.isNotEmpty()) {
      return false
    }
    for (field in cls.declaredFields) {
      val name = field.name
      if (!field.isSynthetic && name != "\$stable" && name != "\$jacocoData") {
        return false
      }
    }
    val methodNames = cls.declaredMethods
      .filterNot { it.isSynthetic || it.name == "\$jacocoInit" }
      .map { it.name }
      .toSet()
    if (methodNames != ALLOWED_MAIN_METHODS) {
      return false
    }
    return true
  }

  private fun verifyActivityViewTree(activity: Activity): Boolean {
    if (activity.javaClass != MainActivity::class.java) {
      return false
    }
    val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return true
    if (content.childCount > 1) {
      return false
    }
    if (content.childCount == 1) {
      val childClassName = content.getChildAt(0).javaClass.name
      if (childClassName != "androidx.compose.ui.platform.ComposeView") {
        return false
      }
    }
    return true
  }

  fun verifyOrExit(context: Context, activity: Activity? = null): Boolean {
    if (verify(context, activity)) {
      return true
    }
    terminateTamperedApp(context, activity)
    return false
  }

  private fun terminateTamperedApp(context: Context, activity: Activity?) {
    try {
      PythonRuntimeManager.requestStopFromBridgeOnly()
      PythonRuntimeManager.cleanupWorkspaceExceptAccounts(context.applicationContext)
    } catch (_: Throwable) {
    }
    try {
      context.applicationContext.stopService(
        Intent(context.applicationContext, PythonRunnerService::class.java),
      )
    } catch (_: Throwable) {
    }
    try {
      activity?.finishAndRemoveTask()
      activity?.finishAffinity()
    } catch (_: Throwable) {
    }
    try {
      Process.killProcess(Process.myPid())
    } catch (_: Throwable) {
    }
    try {
      exitProcess(0)
    } catch (_: Throwable) {
    }
  }
}
