package org.fossify.commons.helpers

import android.content.Context
import android.graphics.Color
import androidx.core.content.ContextCompat
import org.fossify.commons.R
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor

/**
 * Rosenweg-Palette fuer selbst gemalte Flaechen (Rosenweg-Abschnitt der Einstellungen,
 * Ueber-Seite), gleich wie die Update-Seite des Updaters und rosenweg_basis: Karten auf dem
 * Grund, feiner Rahmen, Kopf in der Gruppenfarbe der App. Hell oder dunkel folgt dem
 * Hintergrund des aktuellen Themas, damit auch eigene Farben der Person passen.
 */
object RosenwegPalette {
    /** Ist der Hintergrund des Themas dunkel? */
    fun dunkel(c: Context): Boolean = c.getProperBackgroundColor().getContrastColor() == Color.WHITE

    private fun farbe(c: Context, hell: Int, dunkel: Int) =
        ContextCompat.getColor(c, if (dunkel(c)) dunkel else hell)

    fun karte(c: Context) = farbe(c, R.color.rosenweg_karte_hell, R.color.rosenweg_karte_dunkel)

    fun rahmen(c: Context) = farbe(c, R.color.rosenweg_rahmen_hell, R.color.rosenweg_rahmen_dunkel)

    fun schrift(c: Context) = farbe(c, R.color.rosenweg_schrift_hell, R.color.rosenweg_schrift_dunkel)

    fun leise(c: Context) = farbe(c, R.color.rosenweg_leise_hell, R.color.rosenweg_leise_dunkel)

    /**
     * Farbe des Kopfes: bei Rosenweg-Apps die Gruppenfarbe ([RosenwegGruppenFarbe.aktuell], wie
     * das Logo), sonst die Hauptfarbe des Themas.
     */
    fun gruppe(c: Context): Int =
        if (Rosenweg.festesSymbol(c.packageName)) RosenwegGruppenFarbe.aktuell(c).farbe else c.getProperPrimaryColor()

    /** Akzent als Schrift auf dem Grund: im Dunkeln zur Haelfte Richtung Weiss (lesbar). */
    fun akzentSchrift(c: Context): Int {
        val f = c.getProperPrimaryColor()
        if (!dunkel(c)) return f
        fun k(x: Int) = x + (WEISS - x) / 2
        return Color.rgb(k(Color.red(f)), k(Color.green(f)), k(Color.blue(f)))
    }

    private const val WEISS = 255
}
