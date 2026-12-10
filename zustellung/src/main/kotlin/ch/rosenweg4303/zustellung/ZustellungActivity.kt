package ch.rosenweg4303.zustellung

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * Baustein "Zustellung" im Rosenweg-Abschnitt der Einstellungen: zeigt den Weg ("Zustellung: FCM" /
 * "Zustellung: eigene Verbindung (offline)"), erklaert ihn und hat den Wunsch-Schalter "Immer
 * eigene Verbindung" (Regel 2, Standard aus). Kleiner Dialog, ohne eigenes Layout.
 */
class ZustellungActivity : Activity() {
    private lateinit var stand: TextView
    private val hoerer: (Boolean) -> Unit = { stand.text = Zustellung.stand(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.zustellung_titel)
        val rand = (resources.displayMetrics.density * 20).toInt()
        stand = TextView(this).apply { textSize = 16f }
        val erklaerung = TextView(this).apply {
            setText(R.string.zustellung_erklaerung)
            setPadding(0, rand / 2, 0, rand / 2)
        }
        @Suppress("DEPRECATION")
        val schalter = Switch(this).apply {
            setText(R.string.zustellung_wunsch)
            isChecked = Zustellung.wunsch(this@ZustellungActivity)
            setOnCheckedChangeListener { _, an -> Zustellung.wunsch(this@ZustellungActivity, an) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(rand, rand / 2, rand, rand)
            addView(stand)
            addView(erklaerung)
            addView(schalter)
        })
    }

    override fun onResume() {
        super.onResume()
        stand.text = Zustellung.stand(this)
        Zustellung.beobachten(hoerer)
        // App sichtbar: jetzt darf der Dienst starten, falls er fehlt
        Zustellung.pruefen(this)
    }

    override fun onPause() {
        Zustellung.nichtMehrBeobachten(hoerer)
        super.onPause()
    }
}
