package ch.rosenweg4303.cloud

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ch.rosenweg4303.anmeldeschirm.AnmeldeOberflaeche

/**
 * Rosenweg-Design fuer die nativen Seiten ohne Fossify-Oberflaeche (Rosenweg Anmeldung,
 * Rosenweg-Nextcloud-Seite der Apps): dieselben Farben wie die Flutter-Apps (rosenweg_basis
 * rosenwegThema = Material 3, ColorScheme.fromSeed(Logo-Rot #D32F2F, fidelity), hell und dunkel nach
 * System) und dieselben Formen (FilledButton/OutlinedButton als Pille, Karten mit 12 dp Ecken).
 * Die Werte sind aus rosenwegThema ausgelesen (Stefan 20.12.2026: "im Rosenweg-Design"; Logo-Rot
 * statt Altrosa #8E4958 seit 0.18.2, rosenweg_basis test/farben_test.dart gibt sie aus).
 *
 *     val inhalt = RosenwegStil.seite(this, "Rosenweg Anmeldung")
 *     inhalt.addView(RosenwegStil.text(this, "Angemeldet als …"))
 *     inhalt.addView(RosenwegStil.knopf(this, "Abmelden", RosenwegStil.Art.UMRANDET) { … })
 */
object RosenwegStil {
    /** Material-3-Rollen, wie in Flutter benannt. */
    class Farben internal constructor(
        @JvmField val primary: Int,
        @JvmField val onPrimary: Int,
        @JvmField val primaryContainer: Int,
        @JvmField val onPrimaryContainer: Int,
        @JvmField val surface: Int,
        @JvmField val onSurface: Int,
        @JvmField val onSurfaceVariant: Int,
        @JvmField val surfaceContainerLow: Int,
        @JvmField val surfaceContainer: Int,
        @JvmField val outline: Int,
        @JvmField val outlineVariant: Int,
        @JvmField val error: Int,
        @JvmField val errorContainer: Int,
        @JvmField val onErrorContainer: Int,
        @JvmField val dunkel: Boolean,
    )

    @JvmField
    val HELL = Farben(
        primary = 0xFFAF101A.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
        primaryContainer = 0xFFD32F2F.toInt(), onPrimaryContainer = 0xFFFFF2F0.toInt(),
        surface = 0xFFFFF8F7.toInt(), onSurface = 0xFF271816.toInt(), onSurfaceVariant = 0xFF5B403D.toInt(),
        surfaceContainerLow = 0xFFFFF0EF.toInt(), surfaceContainer = 0xFFFFE9E7.toInt(),
        outline = 0xFF8F6F6C.toInt(), outlineVariant = 0xFFE4BEBA.toInt(),
        error = 0xFFBA1A1A.toInt(), errorContainer = 0xFFFFDAD6.toInt(), onErrorContainer = 0xFF93000A.toInt(),
        dunkel = false,
    )

    @JvmField
    val DUNKEL = Farben(
        primary = 0xFFFFB3AC.toInt(), onPrimary = 0xFF680008.toInt(),
        primaryContainer = 0xFFD32F2F.toInt(), onPrimaryContainer = 0xFFFFF2F0.toInt(),
        surface = 0xFF1E0F0E.toInt(), onSurface = 0xFFF9DCD9.toInt(), onSurfaceVariant = 0xFFE4BEBA.toInt(),
        surfaceContainerLow = 0xFF271816.toInt(), surfaceContainer = 0xFF2C1B1A.toInt(),
        outline = 0xFFAB8985.toInt(), outlineVariant = 0xFF5B403D.toInt(),
        error = 0xFFFFB4AB.toInt(), errorContainer = 0xFF93000A.toInt(), onErrorContainer = 0xFFFFDAD6.toInt(),
        dunkel = true,
    )

    /** Hell oder dunkel nach Systemeinstellung. */
    @JvmStatic
    fun farben(c: Context): Farben =
        if ((c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) DUNKEL
        else HELL

    enum class Art {
        /** FilledButton: Hauptaktion. */
        GEFUELLT,
        /** FilledButton.tonal: zweite Aktion. */
        TONAL,
        /** OutlinedButton: z.B. Abmelden. */
        UMRANDET,
        /** TextButton in einer Zeile (Entziehen, Zulassen). */
        TEXT,
    }

    /**
     * Baut die Seite: Hintergrund, Kopf (Rosenweg-Abzeichen + Titel), Rand fuer Status- und
     * Navigationsleiste, scrollbar. Gibt den Behaelter fuer den Inhalt zurueck.
     */
    @JvmStatic
    @JvmOverloads
    fun seite(a: Activity, titel: String, untertitel: String? = null): LinearLayout {
        val f = farben(a)
        a.title = titel
        a.window.decorView.setBackgroundColor(f.surface)
        val inhalt = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
        }
        val kopf = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(a, 20))
            addView(AnmeldeOberflaeche.logo(a), LinearLayout.LayoutParams(dp(a, 44), dp(a, 44)).apply { rightMargin = dp(a, 14) })
            addView(LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(a).apply {
                    text = titel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    setTextColor(f.onSurface)
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                })
                if (untertitel != null) addView(TextView(a).apply {
                    text = untertitel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(f.onSurfaceVariant)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        val wurzel = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(kopf)
            addView(inhalt)
        }
        val r = dp(a, 20)
        Rand.anwenden(wurzel, r, dp(a, 16), r, r)
        a.setContentView(ScrollView(a).apply {
            setBackgroundColor(f.surface)
            isFillViewport = true
            addView(wurzel)
        })
        Rand.leistenSymbole(a, hell = f.dunkel, grund = f.surface)
        return inhalt
    }

    /** Karte (Card): Flaeche surfaceContainerLow, 12 dp Ecken, Innenabstand 16 dp. */
    @JvmStatic
    fun karte(c: Context): LinearLayout = LinearLayout(c).apply {
        val f = farben(c)
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(f.surfaceContainer)
            cornerRadius = dp(c, 12f).toFloat()
        }
        val p = dp(c, 16)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(c, 16) }
    }

    /** Hinweiskarte in Fehlerfarbe (errorContainer). */
    @JvmStatic
    fun warnkarte(c: Context, t: CharSequence): TextView = TextView(c).apply {
        val f = farben(c)
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(f.onErrorContainer)
        background = GradientDrawable().apply {
            setColor(f.errorContainer)
            cornerRadius = dp(c, 12f).toFloat()
        }
        val p = dp(c, 16)
        setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(c, 16) }
    }

    /** Ueberschrift eines Abschnitts (titleMedium, primary). */
    @JvmStatic
    fun ueberschrift(c: Context, t: CharSequence): TextView = TextView(c).apply {
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(farben(c).primary)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(c, 4), dp(c, 8), 0, dp(c, 8))
    }

    /** Fliesstext; [leise] = onSurfaceVariant (Erklaerungen, Zeitangaben). */
    @JvmStatic
    @JvmOverloads
    fun text(c: Context, t: CharSequence?, sp: Float = 16f, leise: Boolean = false, unten: Int = 12): TextView = TextView(c).apply {
        val f = farben(c)
        text = t
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(if (leise) f.onSurfaceVariant else f.onSurface)
        setLineSpacing(0f, 1.15f)
        setPadding(0, 0, 0, dp(c, unten))
    }

    /** Knopf wie in Flutter (Pille, 40 dp hoch, ohne Grossbuchstaben). */
    @JvmStatic
    @JvmOverloads
    fun knopf(c: Context, t: CharSequence, art: Art = Art.GEFUELLT, klick: (() -> Unit)? = null): Button = Button(c).apply {
        val f = farben(c)
        text = t
        isAllCaps = false
        stateListAnimator = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        minHeight = dp(c, 40)
        minimumHeight = dp(c, 40)
        val (grund, schrift) = when (art) {
            Art.GEFUELLT -> f.primary to f.onPrimary
            Art.TONAL -> f.primaryContainer to f.onPrimaryContainer
            Art.UMRANDET, Art.TEXT -> Color.TRANSPARENT to f.primary
        }
        setTextColor(schrift)
        val form = GradientDrawable().apply {
            setColor(grund)
            cornerRadius = dp(c, 20f).toFloat()
            if (art == Art.UMRANDET) setStroke(dp(c, 1f), f.outline)
        }
        val maske = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(c, 20f).toFloat() }
        background = RippleDrawable(ColorStateList.valueOf((schrift and 0x00FFFFFF) or 0x1F000000), form, maske)
        val h = dp(c, if (art == Art.TEXT) 12 else 24)
        setPadding(h, 0, h, 0)
        if (art != Art.TEXT) {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 44))
                .apply { topMargin = dp(c, 4); bottomMargin = dp(c, 8) }
        }
        if (klick != null) setOnClickListener { klick() }
    }

    /** Zeile mit Symbol, Titel, Untertitel und optional einem Knopf rechts (wie ListTile). */
    @JvmStatic
    @JvmOverloads
    fun zeile(c: Context, symbol: android.graphics.drawable.Drawable?, titel: CharSequence, untertitel: CharSequence?, rechts: View? = null): LinearLayout =
        LinearLayout(c).apply {
            val f = farben(c)
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(c, 8), 0, dp(c, 8))
            if (symbol != null) addView(ImageView(c).apply { setImageDrawable(symbol) },
                LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)).apply { rightMargin = dp(c, 16) })
            addView(LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(c).apply {
                    text = titel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(f.onSurface)
                })
                if (untertitel != null) addView(TextView(c).apply {
                    text = untertitel
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(f.onSurfaceVariant)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (rechts != null) addView(rechts)
        }

    /** Trennlinie zwischen Zeilen einer Karte (outlineVariant). */
    @JvmStatic
    fun trenner(c: Context): View = View(c).apply {
        setBackgroundColor(farben(c).outlineVariant)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, dp(c, 1f)))
    }

    /** Dialog im Rosenweg-Design (Systemdialog DayNight, Knoepfe in primary). */
    @JvmStatic
    fun dialog(c: Context): AlertDialog.Builder = AlertDialog.Builder(c, R.style.RosenwegStil_Dialog)

    private fun dp(c: Context, v: Int): Int = dp(c, v.toFloat())

    private fun dp(c: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()
}
