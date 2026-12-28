package com.example.browser

data class TabSessionState(
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isLoading: Boolean = true,
  val progress: Int = 0,
  val currentUrl: String = "",
  val title: String = "",
)

data class BrowserUiState(
  val activeTab: BrowserTab = BrowserTab.AI_STUDIO,
  val githubDefaultUrl: String = BrowserTab.GITHUB.initialUrl,
  val tabs: Map<BrowserTab, TabSessionState> =
    mapOf(
      BrowserTab.AI_STUDIO to TabSessionState(currentUrl = BrowserTab.AI_STUDIO.initialUrl),
      BrowserTab.GITHUB to TabSessionState(currentUrl = BrowserTab.GITHUB.initialUrl),
    ),
) {
  val activeTabState: TabSessionState
    get() = tabs[activeTab] ?: TabSessionState()

  val activeCanGoBack: Boolean
    get() = activeTabState.canGoBack
}
