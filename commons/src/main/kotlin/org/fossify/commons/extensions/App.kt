package org.fossify.commons.extensions

import android.app.Application

/**
 * Früher wurde hier für Android < 7 die Sprache über das veraltete Configuration.locale auf Englisch gesetzt.
 * Bei minSdk 26 wurde dieser Zweig nie mehr ausgeführt; das Erzwingen übernimmt MyContextWrapper.
 * Die Funktion bleibt für bestehende Aufrufer erhalten.
 */
fun Application.checkUseEnglish() = Unit
