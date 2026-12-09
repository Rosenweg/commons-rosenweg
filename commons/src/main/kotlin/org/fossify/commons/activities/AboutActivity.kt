package org.fossify.commons.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.fossify.commons.R
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.compose.screens.RosenwegUeberScreen
import org.fossify.commons.compose.screens.UeberZeile
import org.fossify.commons.compose.theme.AppThemeSurface
import org.fossify.commons.extensions.launchViewIntent
import org.fossify.commons.helpers.APP_FAQ
import org.fossify.commons.helpers.APP_ICON_IDS
import org.fossify.commons.helpers.APP_LAUNCHER_NAME
import org.fossify.commons.helpers.APP_LICENSES
import org.fossify.commons.helpers.APP_NAME
import org.fossify.commons.helpers.APP_VERSION_NAME
import org.fossify.commons.helpers.RosenwegEinstellungen
import org.fossify.commons.helpers.RosenwegUeber
import org.fossify.commons.models.FAQItem

/**
 * Ueber-Seite, Rosenweg-Fassung (Stefan 09.12.2026, "ganz umstellen"): Kopf in der Gruppenfarbe
 * mit Logo, App-Name und Version, Herkunft, Updates ("Nach Updates suchen" mit Stand, falls die App
 * den Updater hat), Haeufige Fragen (falls die App welche mitgibt), Lizenzen, Quelltext,
 * Datenschutz, alle Rosenweg-Apps. Ohne Spenden, Bewertung, Social und E-Mail (schon vorher).
 *
 * Aufruf unveraendert ueber `startAboutActivity(...)` der Apps (Extras APP_NAME, APP_VERSION_NAME,
 * APP_LICENSES, APP_FAQ ...). Fehlen die Extras (z.B. aus dem Rosenweg-Abschnitt der
 * Einstellungen, [RosenwegUeber.oeffnen]), nimmt die Seite Name und Version aus dem Paket.
 */
class AboutActivity : BaseComposeActivity() {
    private val appName
        get() = intent.getStringExtra(APP_NAME)?.takeIf { it.isNotBlank() } ?: RosenwegUeber.appName(this)

    private val version
        get() = intent.getStringExtra(APP_VERSION_NAME)?.takeIf { it.isNotBlank() } ?: RosenwegUeber.version(this)

    @Suppress("DEPRECATION")
    private val faq: ArrayList<FAQItem>?
        get() = (intent.getSerializableExtra(APP_FAQ) as? ArrayList<*>)
            ?.filterIsInstance<FAQItem>()
            ?.let { ArrayList(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        val zeilen = zeilen()
        setContent {
            var updates by remember { mutableStateOf(ladeUpdates()) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { updates = ladeUpdates() }
            AppThemeSurface {
                RosenwegUeberScreen(
                    appName = appName,
                    version = version,
                    updates = updates,
                    zeilen = zeilen,
                    goBack = ::finish,
                    onBausteinClick = { RosenwegEinstellungen.oeffnen(this@AboutActivity, it) },
                )
            }
        }
    }

    /** Bausteine fuer die Ueber-Seite (Updater) mit ihrem Stand. */
    private fun ladeUpdates() = RosenwegEinstellungen.bausteine(this)
        .filter { it.aufUeber }
        .map { it to RosenwegEinstellungen.stand(this, it) }

    private fun zeilen(): List<UeberZeile> = buildList {
        if (!faq.isNullOrEmpty()) {
            val hilfeText = getString(R.string.rosenweg_hilfe_text)
            add(UeberZeile(getString(R.string.rosenweg_hilfe), hilfeText, this@AboutActivity::hilfe))
        }
        val lizenzenText = getString(R.string.rosenweg_lizenzen_text)
        add(UeberZeile(getString(R.string.rosenweg_lizenzen), lizenzenText, this@AboutActivity::lizenzen))
        val quelltext = RosenwegUeber.quelltext(this@AboutActivity)
        add(UeberZeile(getString(R.string.rosenweg_quelltext), quelltext.removePrefix("https://")) {
            launchViewIntent(quelltext)
        })
        val datenschutzText = getString(R.string.rosenweg_datenschutz_text)
        add(UeberZeile(getString(R.string.rosenweg_datenschutz), datenschutzText, this@AboutActivity::datenschutz))
        add(UeberZeile(getString(R.string.rosenweg_apps), getString(R.string.rosenweg_apps_text)) {
            launchViewIntent(RosenwegUeber.APPS)
        })
    }

    private fun hilfe() {
        Intent(applicationContext, FAQActivity::class.java).apply {
            putIntegerArrayListExtra(APP_ICON_IDS, intent.getIntegerArrayListExtra(APP_ICON_IDS) ?: ArrayList())
            putExtra(APP_LAUNCHER_NAME, intent.getStringExtra(APP_LAUNCHER_NAME) ?: appName)
            putExtra(APP_FAQ, faq)
            startActivity(this)
        }
    }

    private fun lizenzen() {
        Intent(applicationContext, LicenseActivity::class.java).apply {
            putIntegerArrayListExtra(APP_ICON_IDS, intent.getIntegerArrayListExtra(APP_ICON_IDS) ?: ArrayList())
            putExtra(APP_LAUNCHER_NAME, intent.getStringExtra(APP_LAUNCHER_NAME) ?: appName)
            putExtra(APP_LICENSES, intent.getLongExtra(APP_LICENSES, 0))
            startActivity(this)
        }
    }

    /** Lokaler Hinweis statt Link auf fossify.org; mit Internet-Recht der Text mit den Rosenweg-Diensten. */
    private fun datenschutz() {
        val text = if (RosenwegUeber.mitInternet(this)) {
            R.string.rosenweg_datenschutz_cloud
        } else {
            R.string.rosenweg_datenschutz_lokal
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.rosenweg_datenschutz)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
