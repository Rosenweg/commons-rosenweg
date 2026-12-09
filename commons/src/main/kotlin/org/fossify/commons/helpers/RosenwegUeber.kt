package org.fossify.commons.helpers

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import org.fossify.commons.activities.AboutActivity

/**
 * Rosenweg-Ueber-Seite (Stefan 09.12.2026, [AboutActivity]): Angaben, die die Seite auch ohne
 * die Extras von `startAboutActivity` kennt - Name und Version aus dem Paket, Quelltext-Adresse,
 * passender Datenschutz-Text.
 */
object RosenwegUeber {
    /** Organisation der Quelltexte. */
    const val QUELLTEXT = "https://github.com/Rosenweg"

    /** Alle Rosenweg-Apps. */
    const val APPS = "https://www.rosenweg4303.ch/apps"

    /** Repo-Namen, die nicht dem Kurznamen des Pakets entsprechen (<kurzname>-rosenweg). */
    private val REPOS = mapOf(
        "math" to "calculator",
        "home" to "launcher",
        "voicerecorder" to "voice-recorder",
        "filemanager" to "file-manager",
    )

    /** Eine Zeile der Ueber-Seite (Titel, Text, Klick). */
    data class Zeile(val titel: String, val text: String?, val klick: () -> Unit)

    /** Ueber-Seite mit den Angaben aus dem Paket oeffnen (ohne Lizenzmaske und FAQ der App). */
    @JvmStatic
    fun oeffnen(a: Activity) {
        a.startActivity(Intent(a, AboutActivity::class.java))
    }

    fun appName(c: Context): String = c.applicationInfo.loadLabel(c.packageManager).toString()

    fun version(c: Context): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            c.packageManager.getPackageInfo(c.packageName, PackageManager.PackageInfoFlags.of(0)).versionName
        } else {
            @Suppress("DEPRECATION")
            c.packageManager.getPackageInfo(c.packageName, 0).versionName
        }
    } catch (e: PackageManager.NameNotFoundException) {
        android.util.Log.w("RosenwegUeber", "Paket nicht gefunden", e)
        null
    }

    /** Quelltext der App: github.com/Rosenweg/<app>-rosenweg, bei fremden Paketen die Organisation. */
    fun quelltext(c: Context): String {
        if (!Rosenweg.festesSymbol(c.packageName)) return QUELLTEXT
        val kurz = Rosenweg.kurzname(c.packageName)
        return "$QUELLTEXT/${REPOS[kurz] ?: kurz}-rosenweg"
    }

    /** Darf die App ins Internet (cloud/updater)? Dann gilt der Datenschutz-Text mit den Rosenweg-Diensten. */
    fun mitInternet(c: Context): Boolean {
        val recht = c.packageManager.checkPermission(Manifest.permission.INTERNET, c.packageName)
        return recht == PackageManager.PERMISSION_GRANTED
    }
}
