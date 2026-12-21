package com.example.tusumba.ui.purchases

import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import com.example.tusumba.ui.components.NavigationButton

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.catalog.Money
import com.example.tusumba.data.catalog.formatRubles
import com.example.tusumba.data.ticketing.model.Purchase
import com.example.tusumba.data.ticketing.model.PurchaseStatus
import com.example.tusumba.data.ticketing.model.TicketSettings
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentLoading
import java.net.URI
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PurchaseScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: PurchaseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.resume(userId)
        onPauseOrDispose { viewModel.pause() }
    }

    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val openError = stringResource(R.string.ticket_purchase_browser_error)

    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.ticket_purchase_title)) },
                    navigationIcon = { NavigationButton(onBack) },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val purchase = state.purchase
                val settings = state.settings
                val attempt = state.attempt
                val error = state.error
                when {
                    userId == null ||
                        state.userId == userId && error == R.string.ticket_purchase_sign_in -> {
                        Text(stringResource(R.string.ticket_purchase_sign_in))
                        Button(onSignIn) { Text(stringResource(R.string.auth_sign_in)) }
                    }
                    state.userId != userId -> ContentLoading()
                    else -> {
                        when {
                            purchase != null ->
                                PurchaseStatusPanel(
                                    purchase = purchase,
                                    busy = state.busy,
                                    openPayment = {
                                        if (!openPayment(context, purchase.confirmationUrl)) {
                                            scope.launch { snackbar.showSnackbar(openError) }
                                        }
                                    },
                                    onNewPurchase = viewModel::startNew,
                                )
                            attempt != null && attempt.purchaseId == null -> {
                                Text(
                                    stringResource(
                                        R.string.ticket_purchase_reserved_quantity,
                                        attempt.quantity,
                                    )
                                )
                                Button(onClick = viewModel::reserve, enabled = !state.busy) {
                                    Text(stringResource(R.string.ticket_purchase_retry_reservation))
                                }
                            }
                            settings != null && attempt == null ->
                                TicketQuantity(
                                    settings,
                                    state,
                                    viewModel::selectQuantity,
                                    viewModel::reserve,
                                )
                        }
                        if (
                            state.busy ||
                                purchase == null &&
                                    settings == null &&
                                    error == null &&
                                    attempt?.purchaseId != null
                        ) {
                            ContentLoading()
                        }
                        if (error != null) {
                            Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                            if (attempt == null || attempt.purchaseId != null) {
                                OutlinedButton(onClick = viewModel::reload, enabled = !state.busy) {
                                    Text(stringResource(R.string.ticket_purchase_refresh))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketQuantity(
    settings: TicketSettings,
    state: PurchaseState,
    onQuantity: (Int) -> Unit,
    onReserve: () -> Unit,
) {
    if (!settings.salesOpen || state.maxQuantity == 0) {
        Text(
            stringResource(
                if (settings.salesOpen) R.string.ticket_purchase_sold_out
                else R.string.ticket_purchase_closed
            )
        )
        return
    }

    Text(stringResource(R.string.ticket_purchase_available, settings.available))
    Text(
        stringResource(R.string.ticket_purchase_quantity),
        style = MaterialTheme.typography.titleMedium,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = { onQuantity(state.quantity - 1) },
            enabled = !state.busy && state.quantity > 1,
        ) {
            Text("−")
        }
        Text(state.quantity.toString())
        OutlinedButton(
            onClick = { onQuantity(state.quantity + 1) },
            enabled = !state.busy && state.quantity < state.maxQuantity,
        ) {
            Text("+")
        }
    }
    val total =
        Money(settings.price.amount.toLong() * state.quantity, settings.price.currency.value)
    Text(stringResource(R.string.ticket_purchase_total, total.formatRubles()))
    Button(onClick = onReserve, enabled = !state.busy) {
        Text(stringResource(R.string.ticket_purchase_reserve))
    }
}

@Composable
private fun PurchaseStatusPanel(
    purchase: Purchase,
    busy: Boolean,
    openPayment: () -> Unit,
    onNewPurchase: () -> Unit,
) {
    val total = Money(purchase.total.amount, purchase.total.currency.value)
    Text(stringResource(R.string.ticket_purchase_total, total.formatRubles()))
    val statusText =
        when (purchase.status) {
            PurchaseStatus.pending -> R.string.ticket_purchase_pending
            PurchaseStatus.paid -> R.string.ticket_purchase_paid
            PurchaseStatus.expired -> R.string.ticket_purchase_expired
            PurchaseStatus.failed -> R.string.ticket_purchase_failed
        }
    StatusBadge(stringResource(statusText), when (purchase.status) {
        PurchaseStatus.paid -> StatusTone.Positive
        PurchaseStatus.pending -> StatusTone.Attention
        else -> StatusTone.Negative
    })
    if (purchase.status == PurchaseStatus.pending) {
        val expires =
            purchase.expiresAt.atZoneSameInstant(ZoneId.systemDefault()).format(ReserveTimeFormat)
        Text(stringResource(R.string.ticket_purchase_expires, expires))
        if (purchase.confirmationUrl != null) {
            Button(onClick = openPayment, enabled = !busy) {
                Text(stringResource(R.string.ticket_purchase_open_payment))
            }
        }
    } else {
        OutlinedButton(onClick = onNewPurchase, enabled = !busy) {
            Text(stringResource(R.string.ticket_purchase_new))
        }
    }
}

private val ReserveTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

private fun openPayment(context: Context, url: URI?): Boolean {
    if (
        url == null ||
            !url.scheme.equals("https", ignoreCase = true) ||
            url.host.isNullOrBlank() ||
            url.rawUserInfo != null
    )
        return false

    return try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url.toASCIIString()))
                .addCategory(Intent.CATEGORY_BROWSABLE)
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
