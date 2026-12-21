package dev.glissend.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.HazeInput
import dev.gliss.ui.DockTabItem

internal enum class DockTab(val label: String, val accessibleLabel: String, val symbol: Symbol) {
    Conversations("Chats", "Conversations", Symbol.Mark),
    Contacts("Contacts", "Contacts", Symbol.Contact),
    Settings("Settings", "Settings", Symbol.Settings),
}

private val GlissendDockTabs = DockTab.entries.map {
    DockTabItem(it.name, it.label, it.accessibleLabel, it.symbol)
}

@Composable
internal fun LiquidDock(
    input: HazeInput,
    activeTab: DockTab,
    searching: Boolean,
    queryState: TextFieldState,
    compact: Boolean,
    active: Boolean,
    onSelectTab: (DockTab) -> Unit,
    onStartSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchPlaceholder = when {
        compact -> "Search"
        activeTab == DockTab.Contacts -> "Search contacts"
        else -> "Search conversations"
    }
    dev.gliss.ui.LiquidDock(
        input = input,
        tabs = GlissendDockTabs,
        selectedIndex = activeTab.ordinal,
        searching = searching,
        queryState = queryState,
        searchHint = "Search conversations",
        searchPlaceholder = searchPlaceholder,
        compact = compact,
        active = active,
        onSelectIndex = { index -> onSelectTab(DockTab.entries[index]) },
        onStartSearch = onStartSearch,
        onCloseSearch = onCloseSearch,
        modifier = modifier,
    )
}
