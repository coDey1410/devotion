package com.bibletounlock.app.ui.checklist

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

private fun Context.packageUri(): Uri = Uri.fromParts("package", packageName, null)

/** Tries each intent in turn; manufacturers remove or protect some of these screens. */
private fun Context.openFirst(intents: List<Intent>): Boolean = intents.any { intent ->
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private fun Context.appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())

fun Context.openAppDetails(): Boolean = openFirst(listOf(appDetails()))

fun Context.openUsageAccess(): Boolean = openFirst(
    listOf(
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri()),
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
    ),
)

fun Context.openOverlaySettings(): Boolean = openFirst(
    listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri()),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        appDetails(),
    ),
)

fun Context.openNotificationSettings(): Boolean = openFirst(
    listOf(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        appDetails(),
    ),
)

fun Context.openBatterySettings(): Boolean = openFirst(
    listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetails()),
)

fun Context.openAutostart(vendor: OemVendor): Boolean = openFirst(
    vendor.autostartScreens.map { Intent().setComponent(ComponentName(it.packageName, it.className)) } + appDetails(),
)
