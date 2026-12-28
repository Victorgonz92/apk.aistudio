package com.example.ui

import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.BrowserTab
import com.example.browser.BrowserUiState
import com.example.ui.theme.AiStudioBlue
import com.example.ui.theme.AiStudioBlueBorder
import com.example.ui.theme.AiStudioBlueContainer
import com.example.ui.theme.GitHubBorder
import com.example.ui.theme.GitHubContainer
import com.example.ui.theme.GitHubLight
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianDivider
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusError
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

@Composable
fun BrowserScreen(
  uiState: BrowserUiState,
  activeSession: GeckoSession,
  onAttachSession: (GeckoView, GeckoSession) -> Unit,
  onDetachView: (GeckoView) -> Unit,
  onSelectTab: (BrowserTab) -> Unit,
  onReloadActiveTab: () -> Unit,
  onSaveGitHubUrl: (String) -> Boolean,
  modifier: Modifier = Modifier,
) {
  val activeTabState = uiState.activeTabState
  val surfaceColorInt = ObsidianBackground.toArgb()
  var showGitHubUrlDialog by rememberSaveable { mutableStateOf(false) }

  Surface(
    modifier = modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Column(modifier = Modifier.fillMaxSize()) {
      CompactTabTopBar(
        activeTab = uiState.activeTab,
        isLoading = activeTabState.isLoading,
        progress = activeTabState.progress,
        onSelectTab = onSelectTab,
        onReloadActiveTab = onReloadActiveTab,
        onOpenGitHubSettings = { showGitHubUrlDialog = true },
      )

      Box(
        modifier =
          Modifier
            .weight(1f)
            .fillMaxWidth()
            .background(ObsidianBackground)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
      ) {
        val browserContentDescription = stringResource(R.string.cd_geckoview_browser)
        AndroidView(
          modifier =
            Modifier
              .fillMaxSize()
              .testTag("geckoview_container")
              .semantics { contentDescription = browserContentDescription },
          factory = { context ->
            GeckoView(context).apply {
              layoutParams =
                ViewGroup.LayoutParams(
                  ViewGroup.LayoutParams.MATCH_PARENT,
                  ViewGroup.LayoutParams.MATCH_PARENT,
                )
              setBackgroundColor(surfaceColorInt)
              isFocusable = true
              isFocusableInTouchMode = true
              onAttachSession(this, activeSession)
            }
          },
          update = { geckoView ->
            onAttachSession(geckoView, activeSession)
          },
          onRelease = { geckoView ->
            onDetachView(geckoView)
          },
        )
      }
    }
  }

  if (showGitHubUrlDialog) {
    GitHubUrlConfigDialog(
      currentUrl = uiState.githubDefaultUrl,
      onDismiss = { showGitHubUrlDialog = false },
      onConfirm = { newUrl ->
        val saved = onSaveGitHubUrl(newUrl)
        if (saved) {
          showGitHubUrlDialog = false
        }
        saved
      },
    )
  }
}

@Composable
private fun CompactTabTopBar(
  activeTab: BrowserTab,
  isLoading: Boolean,
  progress: Int,
  onSelectTab: (BrowserTab) -> Unit,
  onReloadActiveTab: () -> Unit,
  onOpenGitHubSettings: () -> Unit,
) {
  val accentColor by
    animateColorAsState(
      targetValue = if (activeTab == BrowserTab.AI_STUDIO) AiStudioBlue else GitHubLight,
      animationSpec = tween(durationMillis = 220),
      label = "accentColor",
    )

  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(ObsidianBackground)
        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier.weight(1f),
        contentAlignment = Alignment.CenterStart,
      ) {
        SegmentedTabSwitcher(
          activeTab = activeTab,
          onSelectTab = onSelectTab,
          modifier =
            Modifier
              .fillMaxWidth()
              .widthIn(max = 360.dp)
              .padding(end = 4.dp),
        )
      }

      IconButton(
        onClick = onReloadActiveTab,
        modifier = Modifier.testTag("nav_reload_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = stringResource(R.string.action_reload),
          tint = if (isLoading) accentColor else TextSecondary,
          modifier = Modifier.size(20.dp),
        )
      }

      IconButton(
        onClick = onOpenGitHubSettings,
        modifier = Modifier.testTag("nav_settings_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Settings,
          contentDescription = stringResource(R.string.action_github_settings),
          tint = TextSecondary,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(2.dp),
    ) {
      HorizontalDivider(
        modifier = Modifier.align(Alignment.BottomCenter),
        thickness = 1.dp,
        color = ObsidianDivider,
      )

      val animatedProgress by
        animateFloatAsState(
          targetValue = (progress.coerceIn(0, 100)) / 100f,
          animationSpec = spring(stiffness = 280f),
          label = "pageLoadProgress",
        )

      androidx.compose.animation.AnimatedVisibility(
        visible = isLoading && progress < 100,
        enter = fadeIn(animationSpec = tween(120)),
        exit = fadeOut(animationSpec = tween(220)),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(animatedProgress.coerceAtLeast(0.08f))
              .fillMaxHeight()
              .background(accentColor),
        )
      }
    }
  }
}

@Composable
private fun GitHubUrlConfigDialog(
  currentUrl: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Boolean,
) {
  var urlInput by rememberSaveable(currentUrl) { mutableStateOf(currentUrl) }
  var isInvalid by remember { mutableStateOf(false) }

  val submit = {
    val valid = onConfirm(urlInput)
    isInvalid = !valid
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurface,
    titleContentColor = TextPrimary,
    textContentColor = TextSecondary,
    shape = RoundedCornerShape(20.dp),
    title = {
      Text(
        text = stringResource(R.string.dialog_github_url_title),
        style = MaterialTheme.typography.titleMedium,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.dialog_github_url_description),
          style = MaterialTheme.typography.bodyMedium,
          color = TextSecondary,
        )

        OutlinedTextField(
          value = urlInput,
          onValueChange = {
            urlInput = it
            if (isInvalid) isInvalid = false
          },
          label = { Text(stringResource(R.string.dialog_github_url_label)) },
          placeholder = {
            Text(
              text = stringResource(R.string.dialog_github_url_placeholder),
              fontFamily = JetBrainsMonoFontFamily,
            )
          },
          isError = isInvalid,
          supportingText =
            if (isInvalid) {
              {
                Text(
                  text = stringResource(R.string.dialog_github_url_invalid),
                  color = StatusError,
                )
              }
            } else {
              null
            },
          singleLine = true,
          textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
          keyboardOptions =
            KeyboardOptions(
              keyboardType = KeyboardType.Uri,
              imeAction = ImeAction.Done,
            ),
          keyboardActions = KeyboardActions(onDone = { submit() }),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = AiStudioBlue,
              unfocusedBorderColor = ObsidianBorder,
              focusedLabelColor = AiStudioBlue,
              unfocusedLabelColor = TextSecondary,
              focusedTextColor = TextPrimary,
              unfocusedTextColor = TextPrimary,
              cursorColor = AiStudioBlue,
              focusedContainerColor = ObsidianBackground,
              unfocusedContainerColor = ObsidianBackground,
              errorBorderColor = StatusError,
              errorLabelColor = StatusError,
            ),
          modifier =
            Modifier
              .fillMaxWidth()
              .testTag("github_url_input"),
        )
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
          onClick = {
            urlInput = BrowserTab.GITHUB.initialUrl
            isInvalid = false
          },
          modifier = Modifier.testTag("github_url_reset_button"),
        ) {
          Text(
            text = stringResource(R.string.action_reset),
            color = TextSecondary,
          )
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("github_url_cancel_button"),
        ) {
          Text(
            text = stringResource(R.string.action_cancel),
            color = TextSecondary,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = submit,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = AiStudioBlue,
            contentColor = ObsidianBackground,
          ),
        modifier = Modifier.testTag("github_url_save_button"),
      ) {
        Text(text = stringResource(R.string.action_save))
      }
    },
  )
}

@Composable
private fun SegmentedTabSwitcher(
  activeTab: BrowserTab,
  onSelectTab: (BrowserTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(ObsidianSurface)
          .border(BorderStroke(1.dp, ObsidianBorder), RoundedCornerShape(14.dp))
          .padding(3.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BrowserTabPill(
          label = stringResource(R.string.tab_ai_studio),
          icon = Icons.Rounded.AutoAwesome,
          selected = activeTab == BrowserTab.AI_STUDIO,
          activeBackground = AiStudioBlueContainer,
          activeBorder = AiStudioBlueBorder,
          activeIconTint = AiStudioBlue,
          testTag = "tab_ai_studio",
          onClick = { onSelectTab(BrowserTab.AI_STUDIO) },
          modifier = Modifier.weight(1f),
        )

        BrowserTabPill(
          label = stringResource(R.string.tab_github),
          icon = Icons.Rounded.Code,
          selected = activeTab == BrowserTab.GITHUB,
          activeBackground = GitHubContainer,
          activeBorder = GitHubBorder,
          activeIconTint = GitHubLight,
          testTag = "tab_github",
          onClick = { onSelectTab(BrowserTab.GITHUB) },
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun BrowserTabPill(
  label: String,
  icon: ImageVector,
  selected: Boolean,
  activeBackground: Color,
  activeBorder: Color,
  activeIconTint: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor by
    animateColorAsState(
      targetValue = if (selected) activeBackground else Color.Transparent,
      animationSpec = tween(durationMillis = 180),
      label = "tabContainerColor",
    )
  val borderColor by
    animateColorAsState(
      targetValue = if (selected) activeBorder else Color.Transparent,
      animationSpec = tween(durationMillis = 180),
      label = "tabBorderColor",
    )
  val iconTint by
    animateColorAsState(
      targetValue = if (selected) activeIconTint else TextSecondary,
      animationSpec = tween(durationMillis = 180),
      label = "tabIconTint",
    )
  val labelColor by
    animateColorAsState(
      targetValue = if (selected) TextPrimary else TextSecondary,
      animationSpec = tween(durationMillis = 180),
      label = "tabLabelColor",
    )

  val pillShape = RoundedCornerShape(11.dp)
  val interactionSource = remember { MutableInteractionSource() }

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .heightIn(min = 40.dp)
        .clip(pillShape)
        .background(containerColor)
        .border(BorderStroke(1.dp, borderColor), pillShape)
        .testTag(testTag)
        .semantics { this.selected = selected }
        .clickable(
          interactionSource = interactionSource,
          indication = ripple(bounded = true, color = activeIconTint),
          role = Role.Tab,
          onClick = onClick,
        ),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = labelColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
