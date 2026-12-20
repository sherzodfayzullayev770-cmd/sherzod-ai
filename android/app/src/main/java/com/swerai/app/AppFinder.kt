package com.swerai.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

/** Lists launchable installed apps and opens the best match by name. */
object AppFinder {
    fun installedApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val activities: List<ResolveInfo> = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        return activities.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            if (!activityInfo.enabled) return@mapNotNull null
            val label = try {
                info.loadLabel(pm).toString().trim()
            } catch (_: Exception) {
                ""
            }
            val pkg = activityInfo.packageName
            if (label.isEmpty() || pkg.isEmpty() || pkg == context.packageName) null
            else AppEntry(label, pkg)
        }.distinctBy { it.packageName }
    }

    fun find(context: Context, query: String): AppEntry? =
        CommandRouter.matchApp(query, installedApps(context))

    fun open(context: Context, packageName: String): Boolean {
        return try {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            true
        } catch (_: Exception) {
            false
        }
    }
}
