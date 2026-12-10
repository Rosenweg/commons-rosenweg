package ch.rosenweg4303.zustellung

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Netz verfuegbar (PendingIntent, auch ohne laufenden Prozess), 15-min-Wecker, Nachpruefen nach der
 * Haltezeit, Neustart und App-Update: pruefen und den Dienst an-/abschalten (README Regel 5).
 * Nach Neustart/Update gelten Netz-Rueckruf und Wecker nicht mehr: neu anmelden. Android erlaubt den
 * Start des Dienstes aus BOOT_COMPLETED und MY_PACKAGE_REPLACED (specialUse ist von der Sperre fuer
 * BOOT_COMPLETED ab Android 15 nicht betroffen).
 */
class ZustellungStart : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val a = i.action
        if (a == Intent.ACTION_BOOT_COMPLETED || a == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Zustellung.anmeldenBeimSystem(c.applicationContext)
        } else if (a != Zustellung.AKTION_PRUEFEN && a != Zustellung.AKTION_NETZ) {
            return
        }
        val fertig = goAsync()
        Zustellung.pruefen(c) { fertig.finish() }
    }
}
