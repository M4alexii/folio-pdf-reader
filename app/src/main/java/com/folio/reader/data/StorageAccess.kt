package com.folio.reader.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import java.io.File

/** Permission to read the phone's files, and where those files live. */
object StorageAccess {

    /** Android 11 and newer use the "All files access" switch; older versions use a normal permission. */
    val usesAllFilesSwitch: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /**
     * Opens Android's "All files access" switch for Folio. Only meaningful on Android 11 and newer.
     * Returns false when this phone would not open either settings screen, so the caller can tell
     * the reader where to find the switch by hand.
     */
    fun openAllFilesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val forThisApp = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        return try {
            context.startActivity(forThisApp)
            true
        } catch (e: Exception) {
            // Some phones only offer the list of all apps.
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                true
            } catch (second: Exception) {
                Log.w("Folio", "Could not open the all-files settings", second)
                false
            }
        }
    }

    /** Internal storage plus any SD card. */
    @Suppress("DEPRECATION")
    fun roots(context: Context): List<File> {
        val roots = LinkedHashSet<File>()
        roots.add(Environment.getExternalStorageDirectory())
        for (dir in context.getExternalFilesDirs(null)) {
            val path = dir?.absolutePath ?: continue
            val cut = path.indexOf("/Android/")
            if (cut > 0) roots.add(File(path.substring(0, cut)))
        }
        return roots.toList()
    }
}
