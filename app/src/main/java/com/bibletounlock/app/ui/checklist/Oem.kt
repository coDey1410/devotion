package com.bibletounlock.app.ui.checklist

data class OemScreen(val packageName: String, val className: String)

/** Screens are undocumented and vary by firmware, so opening them is best effort. */
enum class OemVendor(val autostartScreens: List<OemScreen>) {
    SAMSUNG(
        listOf(
            OemScreen("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            OemScreen("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        ),
    ),
    XIAOMI(
        listOf(
            OemScreen("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ),
    ),
    OPLUS(
        listOf(
            OemScreen("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            OemScreen("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            OemScreen("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            OemScreen("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ),
    ),
    VIVO(
        listOf(
            OemScreen("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            OemScreen("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
        ),
    ),
    OTHER(emptyList()),
}

fun classifyOem(manufacturer: String?): OemVendor = when (manufacturer?.trim()?.lowercase(java.util.Locale.ROOT)) {
    "samsung" -> OemVendor.SAMSUNG
    "xiaomi", "redmi", "poco" -> OemVendor.XIAOMI
    "oneplus", "oppo", "realme" -> OemVendor.OPLUS
    "vivo", "iqoo" -> OemVendor.VIVO
    else -> OemVendor.OTHER
}

enum class ChecklistItem { USAGE, OVERLAY, BATTERY, AUTOSTART, NOTIFICATIONS }

data class ChecklistStep(val item: ChecklistItem, val done: Boolean)

/** Steps in the order they matter; AUTOSTART only where the maker is known to add such a setting. */
fun checklistSteps(vendor: OemVendor, permissions: PermissionStatus, autostartConfirmed: Boolean) = buildList {
    add(ChecklistStep(ChecklistItem.USAGE, permissions.usageAccess))
    add(ChecklistStep(ChecklistItem.OVERLAY, permissions.overlay))
    add(ChecklistStep(ChecklistItem.BATTERY, permissions.batteryUnrestricted))
    if (vendor != OemVendor.OTHER) add(ChecklistStep(ChecklistItem.AUTOSTART, autostartConfirmed))
    add(ChecklistStep(ChecklistItem.NOTIFICATIONS, permissions.notifications))
}
