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

    fun find(context: Context, query: String): AppEntry? {
        val apps = installedApps(context)
        CommandRouter.matchApp(query, apps)?.let { return it }
        return findKnownPackage(context, query)
    }

    /**
     * Fallback for gallery, camera and other apps that are hidden from the
     * normal launcher query on some phones. The package names come from the
     * synonym dictionary and are declared in AndroidManifest <queries>.
     */
    fun findKnownPackage(context: Context, query: String): AppEntry? {
        val pm = context.packageManager
        for (pkg in CommandRouter.knownPackages(query)) {
            try {
                if (pm.getLaunchIntentForPackage(pkg) == null) continue
                val label = try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().trim()
                } catch (_: Exception) {
                    ""
                }
                return AppEntry(label.ifEmpty { pkg }, pkg)
            } catch (_: Exception) {
                // Try the next known package.
            }
        }
        return null
    }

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
