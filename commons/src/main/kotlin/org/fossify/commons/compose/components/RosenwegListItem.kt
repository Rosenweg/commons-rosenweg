package org.fossify.commons.compose.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Listeneintrag mit der Aufrufform des alten material3-`ListItem(headlineContent = …)`,
 * intern auf die neue Überladung aus material3 1.5 (`content` als letzter Lambda) umgestellt.
 *
 * Formen, Innenabstände und Schatten sind explizit gesetzt, damit das Aussehen dem alten
 * `ListItem` möglichst gleich bleibt:
 * - Form in allen Zuständen eckig (altes `ListItemDefaults.shape` = keine Rundung),
 * - Innenabstand 16 dp links/rechts, 8 dp oben/unten (alte Werte für ein-/zweizeilige Einträge),
 * - Schatten wie bisher über `shadowElevation`.
 *
 * Bekannte Unterschiede zur alten Variante: Abstand zwischen Leading/Trailing und Text 12 statt
 * 16 dp (nicht einstellbar), dreizeilige Einträge oben/unten 8 statt 12 dp, `tonalElevation`
 * gibt es nicht mehr (wurde im Projekt nirgends gesetzt).
 */
@Composable
fun RosenwegListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(),
    shadowElevation: Dp = 0.dp,
) {
    ListItem(
        modifier = modifier.semantics(mergeDescendants = true) {},
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        shapes = ListItemDefaults.shapes(
            shape = RectangleShape,
            selectedShape = RectangleShape,
            pressedShape = RectangleShape,
            focusedShape = RectangleShape,
            hoveredShape = RectangleShape,
            draggedShape = RectangleShape,
        ),
        colors = colors,
        elevation = ListItemDefaults.elevation(elevation = shadowElevation),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        content = headlineContent,
    )
}
