package org.fossify.commons.activities

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.core.content.IntentCompat
import kotlinx.collections.immutable.toImmutableList
import org.fossify.commons.compose.extensions.enableEdgeToEdgeSimple
import org.fossify.commons.compose.screens.FAQScreen
import org.fossify.commons.compose.theme.AppThemeSurface
import org.fossify.commons.helpers.APP_FAQ
import org.fossify.commons.models.FAQItem

class FAQActivity : BaseComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdgeSimple()
        setContent {
            AppThemeSurface {
                val faqItems = remember {
                    IntentCompat.getSerializableExtra(intent, APP_FAQ, ArrayList::class.java)
                        .orEmpty()
                        .filterIsInstance<FAQItem>()
                }
                FAQScreen(
                    goBack = ::finish,
                    faqItems = faqItems.toImmutableList()
                )
            }
        }
    }
}
