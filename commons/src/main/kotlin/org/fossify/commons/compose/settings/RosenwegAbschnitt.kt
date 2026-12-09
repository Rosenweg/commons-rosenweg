package org.fossify.commons.compose.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.fossify.commons.R
import org.fossify.commons.compose.extensions.MyDevices
import org.fossify.commons.compose.theme.AppThemeSurface
import org.fossify.commons.compose.theme.SimpleTheme
import org.fossify.commons.helpers.RosenwegEinstellungen
import org.fossify.commons.helpers.RosenwegPalette
import org.fossify.commons.helpers.RosenwegUeber

/**
 * Gemeinsamer Rosenweg-Abschnitt fuer Compose-Einstellungsseiten (Stefan 09.12.2026), gleich wie
 * [org.fossify.commons.views.RosenwegAbschnitt] fuer XML: Ueberschrift "Rosenweg", Karte mit Kopf in
 * der Gruppenfarbe, je Baustein eine Zeile (Konto und Nextcloud, Nach Updates suchen - siehe
 * [RosenwegEinstellungen]) und "Ueber diese App". Ganz oben in die Einstellungsseite setzen,
 * die App-Einstellungen folgen darunter.
 *
 * [onUeber]: Ueber-Seite der App (z.B. `{ launchAbout() }` mit Lizenzen und FAQ) oder
 * `{ RosenwegUeber.oeffnen(activity) }`. Der Stand wird bei jedem ON_RESUME neu gelesen.
 */
@Composable
fun RosenwegAbschnitt(
    onUeber: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bausteine by remember { mutableStateOf(bausteineMitStand(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { bausteine = bausteineMitStand(context) }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(id = R.string.rosenweg_abschnitt),
            color = SimpleTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            letterSpacing = 0.4.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
        )
        RosenwegKarte(modifier = Modifier.padding(horizontal = 16.dp)) {
            RosenwegKopf(
                titel = remember { RosenwegUeber.appName(context) },
                untertitel = remember { RosenwegUeber.version(context) }?.let {
                    stringResource(id = R.string.rosenweg_version, it)
                },
            )
            bausteine.forEach { (b, stand) ->
                RosenwegTrenner()
                RosenwegZeile(
                    titel = b.titel,
                    text = stand ?: b.text,
                    onClick = { context.activity()?.let { RosenwegEinstellungen.oeffnen(it, b) } },
                )
            }
            RosenwegTrenner()
            RosenwegZeile(
                titel = stringResource(id = R.string.rosenweg_ueber),
                text = stringResource(id = R.string.rosenweg_ueber_text),
                onClick = onUeber,
            )
        }
    }
}

/** Bausteine mit ihrem aktuellen Stand. */
private fun bausteineMitStand(c: Context): List<Pair<RosenwegEinstellungen.Baustein, String?>> =
    RosenwegEinstellungen.bausteine(c).map { it to RosenwegEinstellungen.stand(c, it) }

internal fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Rosenweg-Karte: Flaeche mit feinem Rahmen und runden Ecken (wie die Update-Seite). */
@Composable
fun RosenwegKarte(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(RosenwegPalette.karte(context)),
        border = BorderStroke(1.dp, Color(RosenwegPalette.rahmen(context))),
    ) {
        Column(content = content)
    }
}

/** Kopf in der Gruppenfarbe: Logo der App auf weissem Grund, [titel] und [untertitel] in Weiss. */
@Composable
fun RosenwegKopf(
    titel: String,
    untertitel: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val logo = remember { context.applicationInfo.loadIcon(context.packageManager).toBitmap().asImageBitmap() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(RosenwegPalette.gruppe(context)))
            .padding(16.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            bitmap = logo,
            contentDescription = null,
            modifier = Modifier
                .size(48.dp)
                .background(Color.White, RoundedCornerShape(12.dp))
                .padding(4.dp)
        )
        Column {
            Text(
                text = titel,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (untertitel != null) {
                Text(text = untertitel, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            }
        }
    }
}

/** Eine Zeile der Rosenweg-Karte: [titel], darunter leiser [text]. */
@Composable
fun RosenwegZeile(
    titel: String,
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val beschreibung = listOfNotNull(titel, text).joinToString(". ")
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .clearAndSetSemantics { contentDescription = beschreibung }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = titel, color = SimpleTheme.colorScheme.onSurface, fontSize = 16.sp)
        if (!text.isNullOrBlank()) {
            Text(
                text = text,
                color = SimpleTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** Feine Linie zwischen den Zeilen einer Rosenweg-Karte. */
@Composable
fun RosenwegTrenner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    HorizontalDivider(modifier = modifier, thickness = 1.dp, color = Color(RosenwegPalette.rahmen(context)))
}

@MyDevices
@Composable
private fun RosenwegAbschnittPreview() {
    AppThemeSurface {
        RosenwegAbschnitt(onUeber = {})
    }
}
