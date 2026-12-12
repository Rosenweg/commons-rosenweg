package org.fossify.commons.helpers

import android.app.ActivityManager
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes

/**
 * Eintrag für die «Zuletzt verwendet»-Ansicht mit eigenem App-Symbol und Farbe.
 * Ab Android 13 über TaskDescription.Builder, davor über den einzigen dort verfügbaren Konstruktor.
 */
internal fun recentsTaskDescription(
    resources: Resources,
    title: String,
    @DrawableRes iconRes: Int,
    color: Int,
): ActivityManager.TaskDescription = if (isTiramisuPlus()) {
    ActivityManager.TaskDescription.Builder()
        .setLabel(title)
        .setIcon(iconRes)
        .setPrimaryColor(color)
        .build()
} else {
    val recentsIcon = BitmapFactory.decodeResource(resources, iconRes)
    // Builder gibt es erst ab Android 13; davor ist dieser Konstruktor der vorgesehene Weg.
    @Suppress("DEPRECATION")
    ActivityManager.TaskDescription(title, recentsIcon, color)
}
