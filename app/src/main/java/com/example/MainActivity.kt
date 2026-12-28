package com.example

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.browser.BrowserViewModel
import com.example.ui.BrowserScreen
import com.example.ui.theme.StudioHubTheme
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

class MainActivity : ComponentActivity() {

  private val viewModel: BrowserViewModel by viewModels {
    BrowserViewModel.Factory(applicationContext, getOrCreateRuntime(applicationContext))
  }

  private val openDocumentLauncher =
    registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      viewModel.completeFilePrompt(uri)
    }

  private val browserBackCallback =
    object : OnBackPressedCallback(false) {
      override fun handleOnBackPressed() {
        if (!viewModel.goBack()) {
          isEnabled = false
          onBackPressedDispatcher.onBackPressed()
        }
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )

    onBackPressedDispatcher.addCallback(this, browserBackCallback)

    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch {
          viewModel.uiState.collect { uiState ->
            browserBackCallback.isEnabled = uiState.activeCanGoBack
          }
        }
        launch {
          viewModel.filePickerRequests.collect { mimeTypes ->
            openDocumentLauncher.launch(mimeTypes)
          }
        }
      }
    }

    setContent {
      StudioHubTheme {
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val activeSession = viewModel.getSession(uiState.activeTab)

        BrowserScreen(
          uiState = uiState,
          activeSession = activeSession,
          onAttachSession = viewModel::attachSession,
          onDetachView = viewModel::detachView,
          onSelectTab = viewModel::selectTab,
          onReloadActiveTab = viewModel::reloadActiveTab,
          onSaveGitHubUrl = viewModel::saveGitHubDefaultUrl,
        )
      }
    }
  }

  companion object {
    @Volatile private var sRuntime: GeckoRuntime? = null

    fun getOrCreateRuntime(context: Context): GeckoRuntime {
      return sRuntime
        ?: synchronized(this) {
          sRuntime
            ?: GeckoRuntime.create(
                context.applicationContext,
                GeckoRuntimeSettings.Builder()
                  .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                  .build(),
              )
              .also { sRuntime = it }
        }
    }
  }
}
