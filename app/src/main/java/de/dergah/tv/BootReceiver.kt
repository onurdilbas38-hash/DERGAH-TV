package de.dergah.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Startet DERGAH TV beim Einschalten des Geräts (falls in den Einstellungen aktiviert). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
        val prefs = context.getSharedPreferences("dergah_tv", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("boot_start", false)) return
        try {
            val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (e: Exception) {
            // Manche Geräte erlauben keinen Start im Hintergrund
        }
    }
}
