package ch.rosenweg4303.cloud

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * Kennung "ist eine Rosenweg-App" (cloud 0.15.3). Jede App mit dem Modul cloud bietet die Aktion
 * [AKTION] an, auch die Play-Fassungen ohne Rosenweg Updater. Rosenweg Anmeldung listet damit die
 * Apps auf dem Handy ("Apps auf diesem Handy").
 *
 * Getrennt von der Update-Kennung `ch.rosenweg4303.ROSENWEG_APP` des Updaters: die heisst "hat den
 * Rosenweg Updater" und steuert, welche App fuer alle nach Updates sucht. Diese hier loest nichts
 * aus, weder Update noch Installation.
 */
object RosenwegApp {
    /** Aktion, die jede App mit cloud anbietet (Empfaenger [RosenwegAppKennung]). */
    const val AKTION = "ch.rosenweg4303.IST_ROSENWEG_APP"

    /**
     * Installierte Apps mit der Kennung (Paketnamen, sortiert, ohne die eigene). Die abfragende App
     * braucht im Manifest `<queries><intent><action android:name="ch.rosenweg4303.IST_ROSENWEG_APP" />`
     * (Paket-Sichtbarkeit ab Android 11); cloud bringt das ab 0.15.3 selbst mit.
     */
    fun installierte(c: Context): List<String> = try {
        val i = Intent(AKTION)
        val l = if (Build.VERSION.SDK_INT >= 33) {
            c.packageManager.queryBroadcastReceivers(i, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") c.packageManager.queryBroadcastReceivers(i, 0)
        }
        l.mapNotNull { it.activityInfo?.packageName }
            .filter { it.startsWith("ch.rosenweg4303.") && it != c.packageName }
            .distinct().sorted()
    } catch (e: Exception) {
        emptyList()
    }
}

/** Kennzeichnet eine App mit dem Modul cloud als Rosenweg-App ([RosenwegApp.AKTION]). Tut nichts. */
class RosenwegAppKennung : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = Unit
}
