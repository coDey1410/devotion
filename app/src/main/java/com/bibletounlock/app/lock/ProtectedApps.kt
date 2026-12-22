package com.bibletounlock.app.lock

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager

/** Apps that must never be locked or covered: calls, messages in an emergency, settings, launcher, keyboard, ourselves. */
class ProtectedApps(private val context: Context) {
    fun find(): Set<String> = buildSet {
        addAll(FIXED)
        add(context.packageName)
        addAll(launchers())
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(::add)
        Telephony.Sms.getDefaultSmsPackage(context)?.let(::add)
        Intent(Settings.ACTION_SETTINGS).resolveActivity(context.packageManager)?.let { add(it.packageName) }
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let(ComponentName::unflattenFromString)?.let { add(it.packageName) }
    }

    fun launchers(): Set<String> = context.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
        .map { it.activityInfo.packageName }.toSet()

    private companion object {
        val FIXED = setOf(
            "android", "com.android.systemui", "com.android.settings", "com.android.phone",
            "com.android.server.telecom", "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer",
            "com.android.incallui", "com.samsung.android.incallui", "com.android.emergency",
        )
    }
}

/** Only used from the engine's tick, one call at a time. */
class AndroidSystemGuard(context: Context) : SystemGuard {
    private val apps = ProtectedApps(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var known: Set<String>? = null
    private var readAt = 0L

    override fun isProtected(packageName: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val current = known?.takeIf { now - readAt < REFRESH_MILLIS } ?: apps.find().also {
            known = it
            readAt = now
        }
        return packageName in current
    }

    override fun inCall(): Boolean = when (audio.mode) {
        AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> true
        else -> false
    }

    private companion object { const val REFRESH_MILLIS = 10 * 60_000L }
}
