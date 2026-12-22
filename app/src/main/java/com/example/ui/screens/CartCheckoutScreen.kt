package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.auth.DraftCheckoutInfo
import com.example.data.model.CartItem
import com.example.data.model.CurrencyConfig
import com.example.data.model.CustomerAddress
import com.example.data.model.ProductVariant
import com.example.data.model.WebsiteSettings
import com.example.data.model.effectiveUnitPrice
import com.example.data.payment.PaymentAmountConverter
import com.example.data.payment.PaymentCurrencyUnit
import com.example.data.payment.PaymentProviderConfig
import com.example.data.payment.PendingPaymentSession
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ProductVisual
import com.example.ui.components.SelectablePill
import com.example.ui.components.SpecTableRow
import com.example.ui.i18n.AppLang
import com.example.ui.i18n.formatMoney
import com.example.ui.i18n.formatNumber
import com.example.ui.i18n.localizedUnit
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberSoft

@Composable
fun CartCheckoutScreen(
    cartItems: List<CartItem>,
    variants: List<ProductVariant>,
    addresses: List<CustomerAddress>,
    settings: WebsiteSettings,
    activeCurrency: CurrencyConfig?,
    activeSandboxProvider: PaymentProviderConfig?,
    activePaymentSession: PendingPaymentSession?,
    isSignedIn: Boolean,
    isWholesaleApproved: Boolean,
    isSubmitting: Boolean,
    draftCheckout: DraftCheckoutInfo,
    onDraftCheckoutChange: (DraftCheckoutInfo) -> Unit,
    onUpdateQty: (CartItem, Long, Double) -> Unit,
    onRemoveItem: (CartItem) -> Unit,
    onSubmitOrder: (shippingAddress: String, notes: String?) -> Unit,
    onStartSandboxPayment: (shippingAddress: String, notes: String?, provider: PaymentProviderConfig) -> Unit,
    onSimulateSandboxCallback: (session: PendingPaymentSession, outcome: String) -> Unit,
    onDismissSandboxSession: () -> Unit,
    onRequireSignIn: () -> Unit,
    onBrowseCatalog: () -> Unit
) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current

    val shippingAddress = draftCheckout.formattedAddress()
    val notes = draftCheckout.notes

    val variantById = remember(variants) { variants.associateBy { it.id } }

    val computedSubtotal = remember(cartItems, variantById, isWholesaleApproved) {
        cartItems.sumOf { item ->
            val v = variantById[item.variantId]
            val unit = v?.effectiveUnitPrice(item.quantity, isWholesaleApproved) ?: item.unitPriceIrt
            unit * item.quantity
        }
    }
    val taxAmount = computedSubtotal * (settings.taxPercent.coerceIn(0.0, 100.0) / 100.0)
    val shippingAmount = if (cartItems.isEmpty() || (settings.freeShippingThresholdIrt > 0.0 && computedSubtotal >= settings.freeShippingThresholdIrt)) {
        0.0
    } else settings.flatShippingIrt.coerceAtLeast(0.0)
    val totalAmount = computedSubtotal + taxAmount + shippingAmount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(strings.cartTitle, style = MaterialTheme.typography.headlineMedium, color = DeepNavy)
        }

        if (cartItems.isEmpty()) {
            item {
                EmptyStateCard(
                    title = strings.emptyCartTitle,
                    body = strings.emptyCartBody,
                    icon = Icons.Default.ShoppingCart,
                    actionLabel = strings.browseCatalog,
                    onAction = onBrowseCatalog
                )
            }
        } else {
            items(cartItems, key = { it.variantId }) { item ->
                val v = variantById[item.variantId]
                val unitPrice = v?.effectiveUnitPrice(item.quantity, isWholesaleApproved) ?: item.unitPriceIrt
                val title = if (lang == AppLang.FA) item.productNameFa else item.productNameEn

                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProductVisual(
                            imageKey = item.imageKey,
                            imageUrl = item.imageUrl,
                            contentDescription = title,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(MaterialTheme.shapes.medium)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = DeepNavy,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onRemoveItem(item) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = ErrorRed)
                                }
                            }
                            Text(
                                text = "SKU: ${item.sku} • ${localizedUnit(item.unitOfSale, strings)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val next = (item.quantity - 1L).coerceAtLeast(item.moq)
                                            val nextPrice = v?.effectiveUnitPrice(next, isWholesaleApproved) ?: item.unitPriceIrt
                                            if (item.quantity > item.moq) onUpdateQty(item, next, nextPrice)
                                        }
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "-")
                                    }
                                    Text(formatNumber(item.quantity, lang), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    IconButton(
                                        onClick = {
                                            val maxStock = v?.stock ?: 100000L
                                            val next = item.quantity + 1L
                                            if (next <= maxStock) {
                                                val nextPrice = v?.effectiveUnitPrice(next, isWholesaleApproved) ?: item.unitPriceIrt
                                                onUpdateQty(item, next, nextPrice)
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "+")
                                    }
                                }
                                Text(
                                    text = formatMoney(unitPrice * item.quantity, activeCurrency, lang),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = DeepNavy
                                )
                            }
                        }
                    }
                }
            }

            // Payment Disabled Transparency Notice
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = WarningAmberSoft),
                    border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = WarningAmber)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!isSignedIn) {
                                Text(strings.signInRequiredForPaymentTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                                Text(strings.signInRequiredForPaymentBody, style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                            } else if (activeSandboxProvider != null) {
                                Text(strings.sandboxNoticeTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                                Text(strings.sandboxNoticeBody, style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                            } else {
                                Text(strings.paymentDisabledBanner, style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                            }
                            if (activeCurrency != null && activeCurrency.code != "IRT") {
                                Text(strings.currencyDisplayDisclaimer, style = MaterialTheme.typography.labelSmall, color = DeepNavy)
                            }
                        }
                    }
                }
            }

            // Shipping Address & Notes
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(strings.checkoutTitle, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        if (addresses.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(addresses, key = { it.id }) { addr ->
                                    SelectablePill(
                                        label = addr.label,
                                        selected = draftCheckout.streetAddress == addr.streetAddress && draftCheckout.city == addr.city,
                                        onClick = {
                                            onDraftCheckoutChange(
                                                draftCheckout.copy(
                                                    recipientName = addr.recipientName,
                                                    province = addr.province,
                                                    city = addr.city,
                                                    streetAddress = addr.streetAddress,
                                                    postalCode = addr.postalCode.orEmpty(),
                                                    recipientPhone = addr.phone
                                                )
                                            )
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = draftCheckout.recipientName,
                            onValueChange = { onDraftCheckoutChange(draftCheckout.copy(recipientName = it)) },
                            label = { Text(strings.recipientNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("checkout_recipient_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = draftCheckout.province,
                                onValueChange = { onDraftCheckoutChange(draftCheckout.copy(province = it)) },
                                label = { Text(strings.provinceLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("checkout_province_input")
                            )
                            OutlinedTextField(
                                value = draftCheckout.city,
                                onValueChange = { onDraftCheckoutChange(draftCheckout.copy(city = it)) },
                                label = { Text(strings.cityLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("checkout_city_input")
                            )
                        }
                        OutlinedTextField(
                            value = draftCheckout.streetAddress,
                            onValueChange = { onDraftCheckoutChange(draftCheckout.copy(streetAddress = it)) },
                            label = { Text(strings.shippingAddressLabel) },
                            placeholder = { Text(strings.selectOrEnterAddress) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth().testTag("checkout_address_input")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = draftCheckout.postalCode,
                                onValueChange = { onDraftCheckoutChange(draftCheckout.copy(postalCode = it)) },
                                label = { Text(strings.postalCodeLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("checkout_postal_input")
                            )
                            OutlinedTextField(
                                value = draftCheckout.recipientPhone,
                                onValueChange = { onDraftCheckoutChange(draftCheckout.copy(recipientPhone = it)) },
                                label = { Text(strings.recipientPhoneLabel) },
                                placeholder = { Text("09123456789") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("checkout_phone_input")
                            )
                        }
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { onDraftCheckoutChange(draftCheckout.copy(notes = it)) },
                            label = { Text(strings.orderNotesLabel) },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Summary & Submit
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SpecTableRow(strings.subtotalLabel, formatMoney(computedSubtotal, activeCurrency, lang), isOdd = false)
                        SpecTableRow("${strings.taxLabel} (${settings.taxPercent}%)", formatMoney(taxAmount, activeCurrency, lang), isOdd = true)
                        SpecTableRow(
                            strings.shippingLabel,
                            if (shippingAmount == 0.0) strings.freeLabel else formatMoney(shippingAmount, activeCurrency, lang),
                            isOdd = false
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.totalLabel, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                            Text(formatMoney(totalAmount, activeCurrency, lang), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        }
                        if (!isSignedIn) {
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = onRequireSignIn,
                                colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("checkout_signin_required_button")
                            ) {
                                Text(strings.signInToCheckoutButton, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            if (activeSandboxProvider != null) {
                                val unit = runCatching { PaymentCurrencyUnit.valueOf(activeSandboxProvider.currencyUnit) }.getOrDefault(PaymentCurrencyUnit.IRT)
                                val preview = PaymentAmountConverter.irtToProviderAmount(
                                    amountIrt = totalAmount,
                                    currencyUnit = unit,
                                    irtMultiplier = activeSandboxProvider.irtMultiplier,
                                    minAmountProviderUnit = activeSandboxProvider.minAmountProviderUnit,
                                    maxAmountProviderUnit = activeSandboxProvider.maxAmountProviderUnit
                                )
                                val previewText = when (preview) {
                                    is PaymentAmountConverter.ConversionResult.Valid ->
                                        "${formatNumber(preview.providerAmount, lang)} ${preview.currencyUnit.name} (×${preview.multiplier.toInt()})"
                                    is PaymentAmountConverter.ConversionResult.Invalid -> preview.reason
                                }
                                SpecTableRow(strings.providerAmountNotice, previewText, isOdd = true)
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = { onStartSandboxPayment(shippingAddress, notes.ifBlank { null }, activeSandboxProvider) },
                                    enabled = !isSubmitting && draftCheckout.isCompleteForCheckout(),
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DeepNavy),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("start_sandbox_payment_button")
                                ) {
                                    if (isSubmitting) {
                                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = DeepNavy, strokeWidth = 2.dp)
                                    } else {
                                        Text(strings.payWithSandbox, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { onSubmitOrder(shippingAddress, notes.ifBlank { null }) },
                                enabled = !isSubmitting && draftCheckout.isCompleteForCheckout(),
                                colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("submit_order_button")
                            ) {
                                if (isSubmitting) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                                } else {
                                    Text(strings.submitOrderRequest, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (activePaymentSession != null) {
        AlertDialog(
            onDismissRequest = onDismissSandboxSession,
            title = { Text(strings.sandboxCheckoutTitle, color = DeepNavy, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Order: ${activePaymentSession.orderNumber}", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                    Text("TXN: ${activePaymentSession.transactionId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Authority: ${activePaymentSession.sessionAuthority}", style = MaterialTheme.typography.labelSmall, color = IndustrialBlue)
                    Text(
                        "${formatMoney(activePaymentSession.amountIrt, null, lang)} → ${formatNumber(activePaymentSession.providerAmount, lang)} ${activePaymentSession.currencyUnit.name}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = DeepNavy
                    )
                    Text(strings.sandboxNoticeBody, style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                    HorizontalDivider()
                    Button(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "SUCCESS") },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sandbox_simulate_success")
                    ) { Text(strings.simulateSuccess) }
                    OutlinedButton(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "AMOUNT_MISMATCH") },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text(strings.simulateAmountMismatch) }
                    OutlinedButton(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "FAILED") },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text(strings.simulateFailure, color = ErrorRed) }
                    OutlinedButton(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "CANCELLED") },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text(strings.simulateCancelled) }
                    OutlinedButton(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "EXPIRED") },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text(strings.simulateExpired) }
                    OutlinedButton(
                        onClick = { onSimulateSandboxCallback(activePaymentSession, "DUPLICATE_TEST") },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text(strings.simulateDuplicateCallback) }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissSandboxSession) { Text(strings.close) }
            }
        )
    }
}
