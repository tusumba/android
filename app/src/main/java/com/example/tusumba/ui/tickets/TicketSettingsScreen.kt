package com.example.tusumba.ui.tickets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TicketSettingsScreen(
    userId: String?,
    onClose: () -> Unit,
) {
    val viewModel = userId?.let { hiltViewModel<TicketSettingsViewModel>(key = it) }
    val state = if (viewModel == null) {
        TicketSettingsState.LoadError(R.string.ticket_settings_sign_in)
    } else {
        val current by viewModel.state.collectAsStateWithLifecycle()
        current
    }
    val form = state as? TicketSettingsState.Form
    val saving = form?.saving == true
    BackHandler(enabled = saving) {}
    LaunchedEffect(state) {
        if (state == TicketSettingsState.Saved) onClose()
    }

    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.ticket_settings_title)) },
                    navigationIcon = {
                        TextButton(onClick = onClose, enabled = !saving) {
                            Text(stringResource(R.string.auth_back))
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
                    .verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state) {
                    TicketSettingsState.Loading, TicketSettingsState.Saved -> ContentLoading()
                    is TicketSettingsState.LoadError -> {
                        if (state.retry && viewModel != null) ContentError(state.message, viewModel::retry)
                        else ContentEmpty(state.message)
                    }
                    is TicketSettingsState.Form -> if (viewModel != null) {
                        TicketSettingsFields(state, viewModel, onClose)
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketSettingsFields(
    form: TicketSettingsState.Form,
    viewModel: TicketSettingsViewModel,
    onCancel: () -> Unit,
) {
    form.settings?.let { settings ->
        Text(stringResource(R.string.ticket_settings_available, settings.available))
        Text(stringResource(R.string.ticket_settings_allocated, form.allocated))
    }
    TicketSettingsField(
        form.price, viewModel::changePrice, R.string.ticket_settings_price,
        KeyboardType.Decimal, form.priceError, enabled = !form.saving,
    )
    TicketSettingsField(
        form.quantity, viewModel::changeQuantity, R.string.ticket_settings_quantity,
        KeyboardType.Number, form.quantityError, enabled = !form.saving,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.ticket_settings_sales_open))
        Switch(checked = form.salesOpen, onCheckedChange = viewModel::changeSalesOpen, enabled = !form.saving)
    }
    val message = form.saveError?.let { stringResource(it) } ?: form.validationMessage
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Button(onClick = viewModel::save, enabled = !form.saving) {
        Text(stringResource(if (form.saving) R.string.ticket_settings_saving else R.string.ticket_settings_save))
    }
    TextButton(onClick = onCancel, enabled = !form.saving) {
        Text(stringResource(R.string.ticket_settings_cancel))
    }
}

@Composable
private fun TicketSettingsField(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    keyboard: KeyboardType,
    error: Int?,
    enabled: Boolean,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        supportingText = error?.let { { Text(stringResource(it)) } },
        isError = error != null,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
    )
}
