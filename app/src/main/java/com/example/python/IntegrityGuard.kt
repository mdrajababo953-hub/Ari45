package com.example.python

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Process
import com.example.R
import com.example.service.PythonRunnerService
import kotlin.system.exitProcess

object IntegrityGuard {

  fun verify(context: Context): Boolean {
    return try {
      val appCtx = context.applicationContext
      val pkgName = appCtx.packageName
      if (!RuntimeVault.isPackageDigestValid(pkgName)) {
        return false
      }

      val resName = appCtx.getString(R.string.app_name)
      if (!RuntimeVault.isAppNameDigestValid(resName)) {
        return false
      }

      val appInfo = appCtx.applicationInfo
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

      val pmLabel = appInfo.loadLabel(appCtx.packageManager).toString()
      if (!RuntimeVault.isAppNameDigestValid(pmLabel)) {
        return false
      }

      val endpoints = RuntimeVault.resolveVerifiedEndpoints(pmLabel, pkgName)
      endpoints != null && endpoints.size == 3
    } catch (_: Throwable) {
      false
    }
  }

  fun verifyOrExit(context: Context, activity: Activity? = null): Boolean {
    if (verify(context)) {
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
