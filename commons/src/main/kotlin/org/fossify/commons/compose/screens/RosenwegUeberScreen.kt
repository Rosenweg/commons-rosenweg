package org.fossify.commons.compose.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.fossify.commons.R
import org.fossify.commons.compose.extensions.MyDevices
import org.fossify.commons.compose.lists.SimpleColumnScaffold
import org.fossify.commons.compose.settings.RosenwegKarte
import org.fossify.commons.compose.settings.RosenwegKopf
import org.fossify.commons.compose.settings.RosenwegTrenner
import org.fossify.commons.compose.settings.RosenwegZeile
import org.fossify.commons.compose.theme.AppThemeSurface
import org.fossify.commons.compose.theme.SimpleTheme
import org.fossify.commons.helpers.RosenwegEinstellungen

/** Eine Zeile der Ueber-Seite (Titel, Text, Klick). */
internal data class UeberZeile(val titel: String, val text: String?, val klick: () -> Unit)

/**
 * Rosenweg-Ueber-Seite (Stefan 09.12.2026): Kopf in der Gruppenfarbe mit Logo, Name und Version,
 * Herkunft, dann Updates (Bausteine mit `einstellung.ueber`, z.B. "Nach Updates suchen" mit dem
 * Stand) und Hilfe, Lizenzen, Quelltext, Datenschutz, alle Rosenweg-Apps.
 */
@Composable
internal fun RosenwegUeberScreen(
    appName: String,
    version: String?,
    updates: List<Pair<RosenwegEinstellungen.Baustein, String?>>,
    zeilen: List<UeberZeile>,
    goBack: () -> Unit,
    onBausteinClick: (RosenwegEinstellungen.Baustein) -> Unit,
    modifier: Modifier = Modifier,
) {
    SimpleColumnScaffold(
        title = stringResource(id = R.string.rosenweg_ueber_titel),
        goBack = goBack,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            RosenwegKarte {
                RosenwegKopf(
                    titel = appName,
                    untertitel = version?.let { stringResource(id = R.string.rosenweg_version, it) },
                )
                Text(
                    text = stringResource(id = R.string.rosenweg_ueber_herkunft),
                    color = SimpleTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                )
                Text(
                    text = stringResource(id = R.string.rosenweg_ueber_anpassung),
                    color = SimpleTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
            if (updates.isNotEmpty()) {
                RosenwegKarte {
                    updates.forEachIndexed { i, (b, stand) ->
                        if (i > 0) RosenwegTrenner()
                        RosenwegZeile(titel = b.titel, text = stand ?: b.text, onClick = { onBausteinClick(b) })
                    }
                }
            }
            RosenwegKarte {
                zeilen.forEachIndexed { i, z ->
                    if (i > 0) RosenwegTrenner()
                    RosenwegZeile(titel = z.titel, text = z.text, onClick = z.klick)
                }
            }
        }
    }
}

@MyDevices
@Composable
private fun RosenwegUeberScreenPreview() {
    AppThemeSurface {
        RosenwegUeberScreen(
            appName = "Rosenweg Notizen",
            version = "1.2.3",
            updates = emptyList(),
            zeilen = listOf(
                UeberZeile("Lizenzen", "Verwendete freie Bibliotheken") {},
                UeberZeile("Quelltext", "github.com/Rosenweg") {},
            ),
            goBack = {},
            onBausteinClick = {},
        )
    }
}
