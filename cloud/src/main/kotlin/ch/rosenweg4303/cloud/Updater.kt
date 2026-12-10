// SPDX-License-Identifier: GPL-3.0-or-later
package ch.rosenweg4303.cloud

import android.content.Context

/**
 * Zugang zum Rosenweg Updater (Modul updater), ohne ihn fest zu verlangen.
 *
 * Play-Builds (rosenweg_basis, Gradle-Eigenschaft rosenweg.play) lassen das Modul weg: Apps aus
 * Google Play duerfen sich nicht selbst installieren (REQUEST_INSTALL_PACKAGES). Darum ruft cloud
 * ihn nur per Name auf; fehlt er, gibt es keine Schaltflaeche "Nach Updates suchen".
 */
internal object Updater {
    private const val KLASSE = "ch.rosenweg4303.updater.RosenwegUpdater"

    /** RosenwegUpdater.jetztPruefen(Context) oder null, wenn die App ihn nicht enthaelt. */
    fun jetztPruefen(): ((Context) -> Unit)? {
        val methode = try {
            Class.forName(KLASSE).getMethod("jetztPruefen", Context::class.java)
        } catch (e: ReflectiveOperationException) {
            return null
        } catch (e: LinkageError) {
            return null
        }
        return { c -> methode.invoke(null, c) }
    }
}
