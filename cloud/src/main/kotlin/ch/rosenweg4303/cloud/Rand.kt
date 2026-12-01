package ch.rosenweg4303.cloud

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * Edge-to-edge fuer die eigenen Rosenweg-Bildschirme (Stefan 01.12.2026). Ab targetSdk 35 zeichnet
 * Android jede App unter Status- und Navigationsleiste; ab targetSdk 36 laesst sich das nicht mehr
 * abschalten (windowOptOutEdgeToEdgeEnforcement wirkt nicht mehr), und statusBarColor /
 * navigationBarColor werden ignoriert. Der Hintergrund laeuft deshalb unter die Leisten, der
 * Inhalt bekommt die Leisten als zusaetzlichen Innenabstand - wie die Update-Seite (UpdateAnsicht).
 *
 *     Rand.anwenden(wurzel, links = dp(24), oben = dp(40), rechts = dp(24), unten = dp(24))
 *     Rand.leistenSymbole(this, hell = true)   // dunkler Grund -> helle Symbole
 */
object Rand {
    /**
     * Setzt den Innenabstand von [v] auf den eigenen Abstand plus Status-/Navigationsleiste und
     * Displayausschnitt. Mehrfaches Anwenden (Drehen, Tastatur) addiert nicht auf.
     */
    @JvmStatic
    @JvmOverloads
    fun anwenden(v: View, links: Int = 0, oben: Int = 0, rechts: Int = 0, unten: Int = 0) {
        v.setOnApplyWindowInsetsListener { view, ins ->
            val r = if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                intArrayOf(i.left, i.top, i.right, i.bottom)
            } else {
                @Suppress("DEPRECATION")
                intArrayOf(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
            }
            view.setPadding(links + r[0], oben + r[1], rechts + r[2], unten + r[3])
            ins
        }
        v.setPadding(links, oben, rechts, unten)
        if (v.isAttachedToWindow) v.requestApplyInsets()
    }

    /**
     * Farbe der Symbole in Status- und Navigationsleiste. [hell] = true fuer dunklen/farbigen Grund
     * (Anmeldeschirm), null = nach Tag/Nacht des Systems (helle Seite -> dunkle Symbole).
     * Unter API 35 faerbt [grund] die Leisten wie bisher (dort gilt statusBarColor noch).
     */
    @JvmStatic
    @JvmOverloads
    fun leistenSymbole(a: Activity, hell: Boolean? = null, grund: Int? = null) {
        val helleSymbole = hell ?: ((a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES)
        if (grund != null && Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            a.window.statusBarColor = grund
            @Suppress("DEPRECATION")
            a.window.navigationBarColor = grund
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val maske = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            a.window.insetsController?.setSystemBarsAppearance(if (helleSymbole) 0 else maske, maske)
        } else {
            @Suppress("DEPRECATION")
            val alt = a.window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            a.window.decorView.systemUiVisibility =
                if (helleSymbole) alt and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                else alt or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }
}
