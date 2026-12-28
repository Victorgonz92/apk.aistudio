package com.example.browser

import android.content.Context
import android.net.Uri
import android.util.Patterns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import java.lang.ref.WeakReference
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse

class BrowserViewModel(
  private val appContext: Context,
  private val runtime: GeckoRuntime,
) : ViewModel() {

  private data class PendingFilePrompt(
    val prompt: GeckoSession.PromptDelegate.FilePrompt,
    val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
  )

  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val savedGitHubUrl: String =
    prefs.getString(KEY_GITHUB_URL, null)
      ?.takeIf { it.isNotBlank() }
      ?: BrowserTab.GITHUB.initialUrl

  private val _uiState =
    MutableStateFlow(
      BrowserUiState(
        githubDefaultUrl = savedGitHubUrl,
        tabs =
          mapOf(
            BrowserTab.AI_STUDIO to TabSessionState(currentUrl = BrowserTab.AI_STUDIO.initialUrl),
            BrowserTab.GITHUB to TabSessionState(currentUrl = savedGitHubUrl),
          ),
      ),
    )
  val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

  private val _filePickerRequests = Channel<Array<String>>(Channel.BUFFERED)
  val filePickerRequests: Flow<Array<String>> = _filePickerRequests.receiveAsFlow()

  private var pendingFilePrompt: PendingFilePrompt? = null
  private var attachedViewRef: WeakReference<GeckoView>? = null

  private val downloadHandler = GeckoDownloadHandler(appContext, viewModelScope)

  private val sessions: Map<BrowserTab, GeckoSession> =
    BrowserTab.entries.associateWith { tab ->
      val initialUrl =
        if (tab == BrowserTab.GITHUB) savedGitHubUrl else tab.initialUrl
      createPersistentSession(tab, initialUrl)
    }

  private fun createPersistentSession(
    tab: BrowserTab,
    initialUrl: String,
  ): GeckoSession {
    val settings =
      GeckoSessionSettings.Builder()
        .usePrivateMode(false)
        .build()

    return GeckoSession(settings).apply {
      navigationDelegate =
        object : GeckoSession.NavigationDelegate {
          override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
            updateTabState(tab) { it.copy(canGoBack = canGoBack) }
          }

          override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
            updateTabState(tab) { it.copy(canGoForward = canGoForward) }
          }

          override fun onLocationChange(
            session: GeckoSession,
            url: String?,
            perms: List<GeckoSession.PermissionDelegate.ContentPermission>,
            hasUserGesture: Boolean,
          ) {
            if (!url.isNullOrBlank()) {
              updateTabState(tab) { it.copy(currentUrl = url) }
            }
          }

          override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
            if (uri.isNotBlank()) {
              session.loadUri(uri)
            }
            return GeckoResult.fromValue(null)
          }
        }

      progressDelegate =
        object : GeckoSession.ProgressDelegate {
          override fun onPageStart(session: GeckoSession, url: String) {
            updateTabState(tab) { it.copy(isLoading = true, progress = 12) }
          }

          override fun onProgressChange(session: GeckoSession, progress: Int) {
            updateTabState(tab) {
              it.copy(
                progress = progress.coerceIn(0, 100),
                isLoading = progress in 1..99,
              )
            }
          }

          override fun onPageStop(session: GeckoSession, success: Boolean) {
            updateTabState(tab) { it.copy(isLoading = false, progress = 100) }
          }
        }

      contentDelegate =
        object : GeckoSession.ContentDelegate {
          override fun onTitleChange(session: GeckoSession, title: String?) {
            if (!title.isNullOrBlank()) {
              updateTabState(tab) { it.copy(title = title) }
            }
          }

          override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
            downloadHandler.enqueueDownload(response)
          }
        }

      promptDelegate =
        object : GeckoSession.PromptDelegate {
          override fun onFilePrompt(
            session: GeckoSession,
            prompt: GeckoSession.PromptDelegate.FilePrompt,
          ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
            dismissPendingFilePrompt()
            val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
            pendingFilePrompt = PendingFilePrompt(prompt = prompt, result = result)
            _filePickerRequests.trySend(resolveOpenDocumentMimeTypes(prompt.mimeTypes))
            return result
          }
        }

      open(runtime)
      loadUri(initialUrl)
    }
  }

  fun attachSession(geckoView: GeckoView, targetSession: GeckoSession) {
    val previousView = attachedViewRef?.get()
    if (previousView != null && previousView !== geckoView && previousView.session != null) {
      previousView.releaseSession()
    }

    if (geckoView.session !== targetSession) {
      val currentSession = geckoView.session
      if (currentSession != null) {
        currentSession.setActive(false)
        geckoView.releaseSession()
      }
      geckoView.setSession(targetSession)
    }

    sessions.values.forEach { session ->
      session.setActive(session === targetSession)
    }
    attachedViewRef = WeakReference(geckoView)
  }

  fun detachView(geckoView: GeckoView) {
    if (geckoView.session != null) {
      geckoView.releaseSession()
    }
    if (attachedViewRef?.get() === geckoView) {
      attachedViewRef = null
    }
  }

  fun completeFilePrompt(uri: Uri?) {
    val pending = pendingFilePrompt ?: return
    pendingFilePrompt = null
    if (uri != null) {
      pending.result.complete(pending.prompt.confirm(appContext, uri))
    } else {
      pending.result.complete(pending.prompt.dismiss())
    }
  }

  private fun dismissPendingFilePrompt() {
    val existing = pendingFilePrompt ?: return
    pendingFilePrompt = null
    existing.result.complete(existing.prompt.dismiss())
  }

  private fun resolveOpenDocumentMimeTypes(rawTypes: Array<String>?): Array<String> {
    if (rawTypes.isNullOrEmpty()) return arrayOf("*/*")

    val mapped = mutableListOf<String>()
    for (entry in rawTypes) {
      val trimmed = entry.trim()
      if (trimmed.isEmpty() || trimmed == "*/*") {
        return arrayOf("*/*")
      }
      if (trimmed.contains('/')) {
        mapped.add(trimmed)
      } else {
        val ext = trimmed.removePrefix(".").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (mime != null) {
          mapped.add(mime)
        } else {
          return arrayOf("*/*")
        }
      }
    }

    return if (mapped.isEmpty()) arrayOf("*/*") else mapped.distinct().toTypedArray()
  }

  fun getSession(tab: BrowserTab): GeckoSession =
    sessions.getValue(tab)

  fun getActiveSession(): GeckoSession =
    sessions.getValue(_uiState.value.activeTab)

  fun selectTab(tab: BrowserTab) {
    if (_uiState.value.activeTab == tab) return
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun goBack(): Boolean {
    val activeTab = _uiState.value.activeTab
    val canGoBack = _uiState.value.tabs[activeTab]?.canGoBack == true
    return if (canGoBack) {
      sessions.getValue(activeTab).goBack()
      true
    } else {
      false
    }
  }

  fun reloadActiveTab() {
    val activeTab = _uiState.value.activeTab
    sessions.getValue(activeTab).reload()
  }

  fun saveGitHubDefaultUrl(rawInput: String): Boolean {
    val normalized = normalizeUrl(rawInput) ?: return false

    prefs.edit().putString(KEY_GITHUB_URL, normalized).apply()
    _uiState.update { it.copy(githubDefaultUrl = normalized) }
    sessions.getValue(BrowserTab.GITHUB).loadUri(normalized)

    Toast.makeText(
        appContext,
        appContext.getString(R.string.github_url_saved),
        Toast.LENGTH_SHORT,
      )
      .show()
    return true
  }

  private fun normalizeUrl(rawInput: String): String? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return BrowserTab.GITHUB.initialUrl

    val candidate =
      if (trimmed.startsWith("http://", ignoreCase = true) ||
          trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
      } else {
        "https://$trimmed"
      }

    return if (Patterns.WEB_URL.matcher(candidate).matches()) candidate else null
  }

  private fun updateTabState(
    tab: BrowserTab,
    transform: (TabSessionState) -> TabSessionState,
  ) {
    _uiState.update { state ->
      val current = state.tabs[tab] ?: TabSessionState(currentUrl = tab.initialUrl)
      state.copy(tabs = state.tabs + (tab to transform(current)))
    }
  }

  override fun onCleared() {
    super.onCleared()
    dismissPendingFilePrompt()
    attachedViewRef?.get()?.let { view ->
      if (view.session != null) {
        view.releaseSession()
      }
    }
    attachedViewRef = null
    sessions.values.forEach { session ->
      session.close()
    }
  }

  class Factory(
    private val appContext: Context,
    private val runtime: GeckoRuntime,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      require(modelClass.isAssignableFrom(BrowserViewModel::class.java)) {
        "Unknown ViewModel class: ${modelClass.name}"
      }
      return BrowserViewModel(appContext.applicationContext, runtime) as T
    }
  }

  companion object {
    private const val PREFS_NAME = "studiohub_prefs"
    private const val KEY_GITHUB_URL = "github_default_url"
  }
}
