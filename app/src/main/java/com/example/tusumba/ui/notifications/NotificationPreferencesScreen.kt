package com.example.tusumba.ui.notifications

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction

@Composable
fun NotificationPreferencesScreen(
    userId: String?,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    deviceSettings: (@Composable () -> Unit)? = null,
    viewModel: NotificationPreferencesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(userId, viewModel) {
        viewModel.onResume(userId)
        onPauseOrDispose { }
    }
    val content = when {
        userId == null -> NotificationPreferencesContent.SignInRequired
        userId != state.userId -> NotificationPreferencesContent.Loading
        else -> state.content
    }
    NotificationPreferencesScreenContent(
        content = content,
        onBackClick = onBackClick,
        onSignIn = onSignIn,
        onReload = viewModel::load,
        onSave = viewModel::save,
        onPushChange = viewModel::setPush,
        onEmailChange = viewModel::setEmail,
        deviceSettings = deviceSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationPreferencesScreenContent(
    content: NotificationPreferencesContent,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    onReload: () -> Unit,
    onSave: () -> Unit,
    onPushChange: (Boolean) -> Unit,
    onEmailChange: (Boolean) -> Unit,
    deviceSettings: (@Composable () -> Unit)? = null,
) {
    val saving = (content as? NotificationPreferencesContent.Editing)?.saving == true
    BackHandler(enabled = saving) {}
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notification_preferences_title)) },
                navigationIcon = {
                    TextButton(onClick = onBackClick, enabled = !saving) { Text(stringResource(R.string.auth_back)) }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (content) {
                NotificationPreferencesContent.SignInRequired -> ContentEmpty(
                    R.string.notification_preferences_sign_in,
                    action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                )
                NotificationPreferencesContent.Loading -> ContentLoading()
                NotificationPreferencesContent.LoadFailed -> ContentError(R.string.notification_preferences_load_error, onReload)
                is NotificationPreferencesContent.Editing -> {
                    PreferenceSwitch(
                        stringResource(R.string.notification_preferences_push), content.draft.pushEnabled,
                        !content.saving, onPushChange,
                    )
                    PreferenceSwitch(
                        stringResource(R.string.notification_preferences_email), content.draft.emailEnabled,
                        !content.saving, onEmailChange,
                    )
                    Button(onClick = onSave, enabled = content.dirty && !content.saving) {
                        Text(stringResource(if (content.saving) R.string.notification_preferences_saving else R.string.notification_preferences_save))
                    }
                    if (content.saveFailed) {
                        Text(
                            stringResource(R.string.notifications_update_error),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (content.saveConfirmed) {
                        Text(
                            stringResource(R.string.notification_preferences_saved),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
            when {
                content == NotificationPreferencesContent.SignInRequired -> Unit
                content is NotificationPreferencesContent.Editing && !content.saved.pushEnabled -> {
                    Text(stringResource(R.string.notifications_disabled))
                }
                deviceSettings != null -> {
                    HorizontalDivider()
                    deviceSettings()
                }
            }
        }
    }
}

@Composable
private fun PreferenceSwitch(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
