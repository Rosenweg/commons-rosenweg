package org.fossify.commons.activities

import android.content.ClipData
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import kotlinx.coroutines.launch
import org.fossify.commons.R
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.compose.screens.DonationScreen
import org.fossify.commons.compose.theme.AppThemeSurface
import org.fossify.commons.extensions.openWebsiteIntent
import org.fossify.commons.extensions.toast
import org.fossify.commons.models.Donation

class DonationActivity : BaseComposeActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Rosenweg: Seite gibt es nicht mehr.
        finish()
        return
        @Suppress("UNREACHABLE_CODE")
        enableEdgeToEdgeSimple()
        setContent {
            val clipboard = LocalClipboard.current
            val scope = rememberCoroutineScope()
            AppThemeSurface {
                DonationScreen(
                    donationOptions = FossifyDonationPlatforms,
                    cryptoAddresses = FossifyCryptoAddresses,
                    goBack = ::finish,
                    openWebsite = ::openWebsiteIntent,
                    copyToClipboard = {
                        // Gleiches Label wie das frühere ClipboardManager.setText
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("plain text", it))) }
                        toast(R.string.value_copied_to_clipboard)
                    },
                )
            }
        }
    }
}

// Rosenweg: keine Spendenwege (Fossify-Konten, Krypto-Adressen) in den Forks.
// Die Rosenweg-Apps laufen auf verwalteten Telefonen ohne Browser; Fossify
// selbst laesst sich direkt unter fossify.org unterstuetzen.
internal val FossifyDonationPlatforms = emptyList<Donation.Platform>()

internal val FossifyCryptoAddresses = emptyList<Donation.Crypto>()
