package org.fossify.commons.helpers

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import org.fossify.commons.views.RosenwegAbschnitt

/**
 * Gemeinsamer Rosenweg-Abschnitt der Einstellungen (Stefan 09.12.2026): oben in jeder
 * Einstellungsseite Konto/Nextcloud, Updates und Ueber - statt der je App kopierten Zeilen. Die
 * App-Einstellungen folgen darunter, keine faellt weg.
 *
 * Commons haengt nicht von `cloud` oder `updater` ab (die laufen auch ohne Commons, z.B. in
 * rosenweg_basis). Darum melden sich die Module selbst als **Baustein** im Manifest: eine Activity
 * mit der Aktion [AKTION] und Meta-Daten ([META_TITEL], [META_TEXT], [META_REIHENFOLGE], optional
 * [META_STAND]). Was im Manifest der App landet, erscheint; fehlt ein Modul, fehlt seine Zeile.
 * Activities aus dem Manifest bleiben auch mit R8 erhalten.
 *
 * ```xml
 * <activity android:name=".MeineSeite" android:exported="false">
 *     <intent-filter><action android:name="ch.rosenweg4303.EINSTELLUNG" /></intent-filter>
 *     <meta-data android:name="ch.rosenweg4303.einstellung.titel" android:resource="@string/titel" />
 *     <meta-data android:name="ch.rosenweg4303.einstellung.text" android:resource="@string/text" />
 *     <meta-data android:name="ch.rosenweg4303.einstellung.reihenfolge" android:value="10" />
 *     <!-- optional: Klasse mit @JvmStatic fun stand(Context): String? (Keep-Regel im Modul) -->
 *     <meta-data android:name="ch.rosenweg4303.einstellung.stand" android:value="paket.Klasse" />
 *     <!-- optional: auch auf der Ueber-Seite zeigen -->
 *     <meta-data android:name="ch.rosenweg4303.einstellung.ueber" android:value="true" />
 * </activity>
 * ```
 *
 * Heute: `cloud` (AnmeldenActivity, "Konto und Nextcloud", Stand = CloudStatus.kurz) und
 * `updater` (UpdateActivity, "Nach Updates suchen"). "Ueber diese App" kommt aus Commons selbst.
 *
 * XML-Apps: [einbinden] (oder `<org.fossify.commons.views.RosenwegAbschnitt>` im Layout),
 * Compose-Apps: `org.fossify.commons.compose.settings.RosenwegAbschnitt`.
 * Siehe docs/ueber-und-einstellungen.md.
 */
object RosenwegEinstellungen {
    private const val TAG = "RosenwegEinstellungen"

    const val AKTION = "ch.rosenweg4303.EINSTELLUNG"
    const val META_TITEL = "ch.rosenweg4303.einstellung.titel"
    const val META_TEXT = "ch.rosenweg4303.einstellung.text"
    const val META_REIHENFOLGE = "ch.rosenweg4303.einstellung.reihenfolge"
    const val META_STAND = "ch.rosenweg4303.einstellung.stand"

    /** `true`: der Baustein erscheint auch auf der Ueber-Seite (z.B. "Nach Updates suchen"). */
    const val META_UEBER = "ch.rosenweg4303.einstellung.ueber"

    /** Reihenfolge, wenn ein Baustein keine angibt. */
    private const val REIHENFOLGE_STANDARD = 50

    /** Ein Eintrag des Abschnitts aus einem Modul. */
    data class Baustein(
        val ziel: ComponentName,
        val titel: String,
        val text: String?,
        val reihenfolge: Int,
        val standKlasse: String?,
        val aufUeber: Boolean = false,
    )

    /** Alle Bausteine der App, nach [Baustein.reihenfolge]. */
    fun bausteine(c: Context): List<Baustein> {
        val absicht = Intent(AKTION).setPackage(c.packageName)
        val treffer: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            c.packageManager.queryIntentActivities(
                absicht, PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            c.packageManager.queryIntentActivities(absicht, PackageManager.GET_META_DATA)
        }
        return treffer.mapNotNull { r ->
            val a = r.activityInfo ?: return@mapNotNull null
            val m = a.metaData ?: Bundle.EMPTY
            val titel = text(c, m, META_TITEL) ?: a.loadLabel(c.packageManager)?.toString() ?: return@mapNotNull null
            Baustein(
                ziel = ComponentName(a.packageName, a.name),
                titel = titel,
                text = text(c, m, META_TEXT),
                reihenfolge = m.getInt(META_REIHENFOLGE, REIHENFOLGE_STANDARD),
                standKlasse = m.getString(META_STAND),
                aufUeber = m.getBoolean(META_UEBER, false),
            )
        }.distinctBy { it.ziel }.sortedBy { it.reihenfolge }
    }

    /** Text aus `android:resource` (bevorzugt) oder `android:value`. */
    private fun text(c: Context, m: Bundle, schluessel: String): String? {
        val id = m.getInt(schluessel, 0)
        if (id != 0) {
            return try {
                c.getString(id)
            } catch (e: android.content.res.Resources.NotFoundException) {
                Log.w(TAG, "Text $schluessel fehlt", e)
                null
            }
        }
        return m.getString(schluessel)
    }

    /**
     * Aktueller Stand eines Bausteins (z.B. "Angemeldet als Erika ..."), sonst null. Ruft die
     * statische Methode `stand(Context)` der Klasse aus [META_STAND] auf; die Keep-Regel dafuer
     * steht im Modul (consumer-rules.pro).
     */
    fun stand(c: Context, b: Baustein): String? {
        val name = b.standKlasse ?: return null
        return try {
            val k = Class.forName(name)
            k.getMethod("stand", Context::class.java).invoke(null, c) as? String
        } catch (e: ReflectiveOperationException) {
            Log.w(TAG, "Stand von $name nicht lesbar", e)
            null
        }
    }

    /** Seite des Bausteins oeffnen. */
    fun oeffnen(a: Activity, b: Baustein) {
        try {
            a.startActivity(Intent(AKTION).setComponent(b.ziel))
        } catch (e: android.content.ActivityNotFoundException) {
            Log.w(TAG, "Baustein ${b.ziel} nicht gefunden", e)
        }
    }

    /**
     * XML-Apps: den Rosenweg-Abschnitt ganz oben in [container] einsetzen (meist `settings_holder`,
     * das LinearLayout in der NestedScrollView). [ueber]: eigene Ueber-Seite der App (z.B. mit
     * Lizenzen und FAQ, wie bisher im Menue); ohne Angabe oeffnet sich die Rosenweg-Ueber-Seite
     * mit den Angaben aus dem Paket. Der Abschnitt aktualisiert seinen Stand selbst, sobald die
     * Seite wieder sichtbar wird. Mehrfacher Aufruf setzt ihn nicht doppelt ein.
     */
    @JvmStatic
    @JvmOverloads
    fun einbinden(a: Activity, container: ViewGroup, ueber: (() -> Unit)? = null): RosenwegAbschnitt {
        for (i in 0 until container.childCount) {
            val v = container.getChildAt(i)
            if (v is RosenwegAbschnitt) {
                v.ueber = ueber
                return v
            }
        }
        val abschnitt = RosenwegAbschnitt(a)
        abschnitt.ueber = ueber
        container.addView(
            abschnitt, 0,
            ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return abschnitt
    }
}
