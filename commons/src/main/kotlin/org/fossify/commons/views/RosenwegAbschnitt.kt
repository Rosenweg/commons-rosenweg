package org.fossify.commons.views

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.fossify.commons.R
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.helpers.RosenwegEinstellungen
import org.fossify.commons.helpers.RosenwegPalette
import org.fossify.commons.helpers.RosenwegUeber

/**
 * Gemeinsamer Rosenweg-Abschnitt fuer XML-Einstellungsseiten (Stefan 09.12.2026): Ueberschrift
 * "Rosenweg", darunter eine Karte mit Kopf in der Gruppenfarbe (Logo der App, Name, Version) und
 * je Baustein eine Zeile (Konto und Nextcloud, Nach Updates suchen - je nachdem, welche Module die
 * App hat, siehe [RosenwegEinstellungen]) und zuletzt "Ueber diese App".
 *
 * Einsetzen: [RosenwegEinstellungen.einbinden] oder im Layout ganz oben in `settings_holder`:
 * ```xml
 * <org.fossify.commons.views.RosenwegAbschnitt
 *     android:id="@+id/settings_rosenweg"
 *     android:layout_width="match_parent"
 *     android:layout_height="wrap_content" />
 * ```
 * Der Stand (z.B. "Angemeldet als ...") wird neu gelesen, sobald die Seite wieder sichtbar wird.
 */
class RosenwegAbschnitt @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Eigene Ueber-Seite der App; null = Rosenweg-Ueber-Seite mit den Angaben aus dem Paket. */
    var ueber: (() -> Unit)? = null

    private val titel: TextView
    private val karte: LinearLayout

    init {
        orientation = LinearLayout.VERTICAL
        val rand = px(R.dimen.activity_margin)
        titel = TextView(context).apply {
            setText(R.string.rosenweg_abschnitt)
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = TITEL_SPERRUNG
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(R.dimen.rosenweg_abschnitt_schrift).toFloat())
            setPadding(rand, px(R.dimen.rosenweg_abschnitt_abstand), rand, px(R.dimen.medium_margin))
        }
        karte = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        addView(titel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(karte, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            marginStart = rand
            marginEnd = rand
            bottomMargin = px(R.dimen.medium_margin)
        })
        aktualisieren()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) aktualisieren()
    }

    /** Zeilen und Stand neu aufbauen (Farben des aktuellen Themas). */
    fun aktualisieren() {
        if (isInEditMode) return
        titel.setTextColor(context.getProperPrimaryColor())
        karte.removeAllViews()
        karte.background = flaeche(RosenwegPalette.karte(context), RosenwegPalette.rahmen(context))
        karte.clipToOutline = true
        karte.addView(kopf())
        val activity = activity()
        RosenwegEinstellungen.bausteine(context).forEach { b ->
            val stand = RosenwegEinstellungen.stand(context, b)
            karte.addView(trenner())
            karte.addView(zeile(b.titel, stand ?: b.text) { activity?.let { RosenwegEinstellungen.oeffnen(it, b) } })
        }
        karte.addView(trenner())
        karte.addView(
            zeile(context.getString(R.string.rosenweg_ueber), context.getString(R.string.rosenweg_ueber_text)) {
                val eigene = ueber
                when {
                    eigene != null -> eigene()
                    activity != null -> RosenwegUeber.oeffnen(activity)
                }
            }
        )
    }

    /** Kopf in der Gruppenfarbe: Logo der App auf weissem Grund, App-Name und Version. */
    private fun kopf(): View {
        val rand = px(R.dimen.activity_margin)
        val gruppe = RosenwegPalette.gruppe(context)
        val logo = ImageView(context).apply {
            setImageDrawable(context.applicationInfo.loadIcon(context.packageManager))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = px(R.dimen.rounded_corner_radius_big).toFloat()
            }
            val innen = px(R.dimen.small_margin)
            setPadding(innen, innen, innen, innen)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val texte = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = RosenwegUeber.appName(context)
                setTextColor(Color.WHITE)
                setTypeface(typeface, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(R.dimen.big_text_size).toFloat())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            RosenwegUeber.version(context)?.let { v ->
                addView(TextView(context).apply {
                    text = context.getString(R.string.rosenweg_version, v)
                    setTextColor(Color.WHITE)
                    alpha = LEISE
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, px(R.dimen.normal_text_size).toFloat())
                })
            }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(gruppe)
            setPadding(rand, rand, rand, rand)
            val gross = px(R.dimen.list_avatar_size)
            addView(logo, LinearLayout.LayoutParams(gross, gross).apply { marginEnd = rand })
            addView(texte, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }

    private fun zeile(titelText: String, text: String?, klick: () -> Unit): View {
        val rand = px(R.dimen.activity_margin)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(R.dimen.rosenweg_zeile_hoehe)
            setPadding(rand, px(R.dimen.normal_margin), rand, px(R.dimen.normal_margin))
            background = ContextCompat.getDrawable(context, R.drawable.ripple_background)
            isClickable = true
            isFocusable = true
            setOnClickListener { klick() }
            contentDescription = listOfNotNull(titelText, text).joinToString(". ")
            addView(TextView(context).apply {
                this.text = titelText
                setTextColor(context.getProperTextColor())
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(R.dimen.bigger_text_size).toFloat())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            if (!text.isNullOrBlank()) {
                addView(TextView(context).apply {
                    this.text = text
                    setTextColor(context.getProperTextColor())
                    alpha = LEISE
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, px(R.dimen.normal_text_size).toFloat())
                    setPadding(0, px(R.dimen.tiny_margin), 0, 0)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            }
        }
    }

    private fun trenner() = View(context).apply {
        setBackgroundColor(RosenwegPalette.rahmen(context))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, px(R.dimen.one_dp))
    }

    private fun flaeche(farbe: Int, rand: Int) = GradientDrawable().apply {
        setColor(farbe)
        cornerRadius = px(R.dimen.rosenweg_karte_radius).toFloat()
        setStroke(px(R.dimen.one_dp), rand)
    }

    private fun px(id: Int) = resources.getDimensionPixelSize(id)

    private fun activity(): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    private companion object {
        const val LEISE = 0.75f
        const val TITEL_SPERRUNG = 0.03f
    }
}
