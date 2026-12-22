package com.example.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.payment.PaymentCurrencyUnit
import com.example.data.payment.PaymentEnvironment
import com.example.data.payment.PaymentEventLog
import com.example.data.payment.PaymentProviderConfig
import com.example.data.payment.PaymentRecord
import com.example.data.payment.RefundRecord
import com.example.data.payment.RefundStatus
import com.example.data.payment.SandboxPaymentGateway
import com.example.ui.AppViewModel
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.i18n.formatMoney
import com.example.ui.i18n.formatTimestamp
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberSoft
import kotlinx.coroutines.launch

@Composable
fun AdminPaymentsTab(
    viewModel: AppViewModel,
    providers: List<PaymentProviderConfig>,
    payments: List<PaymentRecord>,
    events: List<PaymentEventLog>,
    refunds: List<RefundRecord>
) {
    val strings = LocalAppStrings.current
    val lang = LocalAppLang.current
    val scope = rememberCoroutineScope()

    var editingProvider by remember { mutableStateOf<PaymentProviderConfig?>(null) }
    var showNewProviderDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Security Banner
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = WarningAmberSoft),
                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(strings.productionLockedWarning, style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                    Text(
                        text = "Store base currency: IRT (Toman). Store only secret env var names — never real merchant credentials.",
                        style = MaterialTheme.typography.labelSmall,
                        color = DeepNavy
                    )
                }
            }
        }

        // Provider Config Header & Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.providersSection, style = MaterialTheme.typography.titleMedium, color = DeepNavy, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { showNewProviderDialog = true },
                    modifier = Modifier.testTag("admin_add_provider_button")
                ) {
                    Text(strings.add)
                }
            }
        }

        if (providers.isEmpty()) {
            item {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.paymentRepo.initializeDefaultSandboxProvider()
                                .onSuccess { viewModel.notify("Sandbox provider initialized") }
                                .onFailure { viewModel.notify(it.message ?: "Error") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("seed_sandbox_provider_button")
                ) {
                    Text(strings.seedSandboxProvider)
                }
            }
        } else {
            items(providers, key = { it.id }) { p ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${p.displayNameEn} (${p.providerKey})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = if (p.enabled) p.environment else "DISABLED",
                                tone = if (!p.enabled) "error" else if (p.environment == "SANDBOX") "warning" else "success"
                            )
                        }
                        Text("Merchant Ref: ${p.merchantIdRef.ifBlank { "—" }} • Env Var: ${p.secretEnvVarName.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Unit: ${p.currencyUnit} (×${p.irtMultiplier}) • Range: ${p.minAmountProviderUnit}–${p.maxAmountProviderUnit}", style = MaterialTheme.typography.labelSmall, color = IndustrialBlue)
                        Text("Callback: ${p.callbackUrl.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editingProvider = p }, modifier = Modifier.height(48.dp)) {
                                Text(strings.edit)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        viewModel.paymentRepo.saveProviderConfig(p.copy(enabled = !p.enabled))
                                            .onSuccess { viewModel.notify("Provider updated") }
                                            .onFailure { viewModel.notify(it.message ?: "Blocked") }
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(if (p.enabled) "Disable" else "Enable")
                            }
                        }
                    }
                }
            }
        }

        // Refunds Queue
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("${strings.refundsSection} (${refunds.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
        }
        if (refunds.isEmpty()) {
            item {
                Text(strings.noResults, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(refunds, key = { it.id }) { rfnd ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${rfnd.orderNumber} • ${rfnd.transactionId.takeLast(8)}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                            StatusPill(
                                label = rfnd.status,
                                tone = when (rfnd.status) {
                                    "COMPLETED" -> "success"
                                    "REJECTED" -> "error"
                                    else -> "warning"
                                }
                            )
                        }
                        Text("${formatMoney(rfnd.amountIrt, null, lang)} (${rfnd.providerAmount} ${rfnd.currencyUnit})", style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                        Text("Reason: ${rfnd.reason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!rfnd.providerRefundRef.isNullOrBlank()) {
                            Text("Ref: ${rfnd.providerRefundRef}", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                        }
                        if (rfnd.status in listOf("REQUESTED", "APPROVED")) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val unit = runCatching { PaymentCurrencyUnit.valueOf(rfnd.currencyUnit) }.getOrDefault(PaymentCurrencyUnit.IRT)
                                        scope.launch {
                                            viewModel.paymentRepo.adminProcessRefund(
                                                refund = rfnd,
                                                newStatus = RefundStatus.COMPLETED,
                                                adminNotes = "Approved and executed via sandbox adapter",
                                                gateway = SandboxPaymentGateway(currencyUnit = unit)
                                            ).onSuccess { viewModel.notify("Refund completed") }
                                                .onFailure { viewModel.notify(it.message ?: "Error") }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Approve & Refund")
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            viewModel.paymentRepo.adminProcessRefund(
                                                refund = rfnd,
                                                newStatus = RefundStatus.REJECTED,
                                                adminNotes = "Rejected by administrator",
                                                gateway = SandboxPaymentGateway()
                                            ).onSuccess { viewModel.notify("Refund rejected") }
                                                .onFailure { viewModel.notify(it.message ?: "Error") }
                                        }
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Reject", color = ErrorRed)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Transaction History
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("${strings.transactionsSection} (${payments.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
        }
        items(payments.take(30), key = { it.id }) { pay ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(pay.orderNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        StatusPill(
                            label = "${pay.status} (${pay.verificationStatus})",
                            tone = when (pay.status) {
                                "VERIFIED", "REFUNDED", "PARTIALLY_REFUNDED" -> "success"
                                "FAILED", "CANCELLED", "EXPIRED" -> "error"
                                else -> "info"
                            }
                        )
                    }
                    Text("TXN: ${pay.transactionId} • ${pay.providerKey} [${pay.environment}]", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${formatMoney(pay.amountIrt, null, lang)} → ${pay.providerAmount} ${pay.currencyUnit} | Stock Deducted: ${pay.stockDeducted}",
                        style = MaterialTheme.typography.bodySmall,
                        color = IndustrialBlue
                    )
                    if (!pay.providerRefId.isNullOrBlank()) {
                        Text("Provider Ref: ${pay.providerRefId}", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                    }
                    if (!pay.verificationMessage.isNullOrBlank()) {
                        Text(pay.verificationMessage, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(formatTimestamp(pay.createdAt?.toDate(), lang), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Sanitized Event Log
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text("${strings.paymentEventsSection} (${events.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
        }
        items(events.take(40), key = { it.id }) { evt ->
            Card(
                shape = MaterialTheme.shapes.small,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${evt.eventType} [${evt.environment}]", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        Text(evt.status, style = MaterialTheme.typography.labelSmall, color = IndustrialBlue)
                    }
                    Text(evt.payloadSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${evt.transactionId} • ${formatTimestamp(evt.createdAt?.toDate(), lang)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showNewProviderDialog || editingProvider != null) {
        PaymentProviderDialog(
            initial = editingProvider,
            onDismiss = {
                showNewProviderDialog = false
                editingProvider = null
            },
            onSave = { updated ->
                scope.launch {
                    viewModel.paymentRepo.saveProviderConfig(updated)
                        .onSuccess {
                            viewModel.notify("Provider saved")
                            showNewProviderDialog = false
                            editingProvider = null
                        }
                        .onFailure { viewModel.notify(it.message ?: "Validation failed") }
                }
            }
        )
    }
}

@Composable
private fun PaymentProviderDialog(
    initial: PaymentProviderConfig?,
    onDismiss: () -> Unit,
    onSave: (PaymentProviderConfig) -> Unit
) {
    val strings = LocalAppStrings.current
    var key by remember(initial) { mutableStateOf(initial?.providerKey ?: "") }
    var nameFa by remember(initial) { mutableStateOf(initial?.displayNameFa ?: "") }
    var nameEn by remember(initial) { mutableStateOf(initial?.displayNameEn ?: "") }
    var merchantIdRef by remember(initial) { mutableStateOf(initial?.merchantIdRef ?: "") }
    var secretEnvVar by remember(initial) { mutableStateOf(initial?.secretEnvVarName ?: "PSP_MERCHANT_SECRET") }
    var callbackUrl by remember(initial) { mutableStateOf(initial?.callbackUrl ?: "") }
    var env by remember(initial) { mutableStateOf(initial?.environment ?: PaymentEnvironment.SANDBOX.name) }
    var currencyUnit by remember(initial) { mutableStateOf(initial?.currencyUnit ?: PaymentCurrencyUnit.IRT.name) }
    var minAmt by remember(initial) { mutableStateOf((initial?.minAmountProviderUnit ?: 1000L).toString()) }
    var maxAmt by remember(initial) { mutableStateOf((initial?.maxAmountProviderUnit ?: 500_000_000_000L).toString()) }
    var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) strings.addPaymentProvider else strings.edit) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Provider Key (e.g. psp_iran)") }, singleLine = true)
                OutlinedTextField(value = nameFa, onValueChange = { nameFa = it }, label = { Text("Display Name (FA)") }, singleLine = true)
                OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Display Name (EN)") }, singleLine = true)
                OutlinedTextField(value = merchantIdRef, onValueChange = { merchantIdRef = it }, label = { Text("Merchant Identifier (Ref only)") }, singleLine = true)
                OutlinedTextField(value = secretEnvVar, onValueChange = { secretEnvVar = it }, label = { Text("Server Secret Env Var Name") }, singleLine = true)
                OutlinedTextField(value = callbackUrl, onValueChange = { callbackUrl = it }, label = { Text("Callback URL") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentEnvironment.entries.forEach { e ->
                        SelectablePill(label = e.name, selected = env == e.name, onClick = { env = e.name })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentCurrencyUnit.entries.forEach { u ->
                        SelectablePill(label = "${u.name} (×${u.defaultIrtMultiplier.toInt()})", selected = currencyUnit == u.name, onClick = { currencyUnit = u.name })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = minAmt, onValueChange = { minAmt = it }, label = { Text("Min Unit") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = maxAmt, onValueChange = { maxAmt = it }, label = { Text("Max Unit") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Enabled", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
                if (env == PaymentEnvironment.PRODUCTION.name) {
                    Text(strings.productionLockedWarning, style = MaterialTheme.typography.labelSmall, color = ErrorRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val unitEnum = PaymentCurrencyUnit.valueOf(currencyUnit)
                    onSave(
                        PaymentProviderConfig(
                            id = initial?.id.orEmpty(),
                            providerKey = key,
                            displayNameFa = nameFa,
                            displayNameEn = nameEn,
                            merchantIdRef = merchantIdRef,
                            secretEnvVarName = secretEnvVar,
                            callbackUrl = callbackUrl,
                            environment = env,
                            currencyUnit = currencyUnit,
                            irtMultiplier = unitEnum.defaultIrtMultiplier,
                            minAmountProviderUnit = minAmt.toLongOrNull() ?: 1000L,
                            maxAmountProviderUnit = maxAmt.toLongOrNull() ?: 500_000_000_000L,
                            enabled = enabled,
                            verifiedForProduction = initial?.verifiedForProduction ?: false,
                            sortOrder = initial?.sortOrder ?: 10L
                        )
                    )
                },
                enabled = key.trim().length >= 2 && nameFa.isNotBlank() && nameEn.isNotBlank()
            ) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
