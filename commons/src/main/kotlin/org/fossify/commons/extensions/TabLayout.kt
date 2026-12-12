package org.fossify.commons.extensions

import com.google.android.material.tabs.TabLayout
import org.fossify.commons.R

fun TabLayout.onTabSelectionChanged(
    tabUnselectedAction: ((inactiveTab: TabLayout.Tab) -> Unit)? = null,
    tabSelectedAction: ((activeTab: TabLayout.Tab) -> Unit)? = null
) {
    val listener = object : TabLayout.OnTabSelectedListener {
        override fun onTabSelected(tab: TabLayout.Tab) {
            tabSelectedAction?.invoke(tab)
        }

        override fun onTabUnselected(tab: TabLayout.Tab) {
            tabUnselectedAction?.invoke(tab)
        }

        override fun onTabReselected(tab: TabLayout.Tab) {
            tabSelectedAction?.invoke(tab)
        }
    }

    // Wie das frühere setOnTabSelectedListener: einen zuvor hier gesetzten Listener ersetzen statt anzuhäufen.
    (getTag(R.id.tag_tab_selected_listener) as? TabLayout.OnTabSelectedListener)?.let {
        removeOnTabSelectedListener(it)
    }
    setTag(R.id.tag_tab_selected_listener, listener)
    addOnTabSelectedListener(listener)
}
