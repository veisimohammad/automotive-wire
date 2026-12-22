package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CurrencyConfig
import com.example.data.model.CustomerAddress
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatusHistory
import com.example.data.model.Product
import com.example.data.model.QuotationRecord
import com.example.data.model.UserProfile
import com.example.data.model.WebsiteSettings
import com.example.data.model.WishlistItem
import com.example.data.payment.PaymentRecord
import com.example.data.payment.RefundRecord
import com.example.ui.components.LanguageTogglePill
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppLang
import com.example.ui.i18n.formatMoney
import com.example.ui.i18n.formatTimestamp
import com.example.ui.i18n.localizedOrderStatus
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import androidx.compose.ui.text.input.PasswordVisualTransformation

@Composable
fun AccountScreen(
    profile: UserProfile?,
    userEmail: String?,
    isSignedIn: Boolean,
    isAdmin: Boolean,
    orders: List<OrderRecord>,
    orderHistory: List<OrderStatusHistory>,
    payments: List<PaymentRecord>,
    refunds: List<RefundRecord>,
    quotations: List<QuotationRecord>,
    addresses: List<CustomerAddress>,
    wishlist: List<WishlistItem>,
    currencies: List<CurrencyConfig>,
    activeCurrency: CurrencyConfig?,
    onSelectLanguage: (AppLang) -> Unit,
    onSelectCurrency: (String) -> Unit,
    onUpdateProfile: (displayName: String, phone: String?, companyName: String?) -> Unit,
    onChangePassword: (currentPassword: String, newPassword: String) -> Unit,
    onApplyWholesale: (companyName: String, taxId: String?, phone: String) -> Unit,
    onSaveAddress: (CustomerAddress) -> Unit,
    onDeleteAddress: (String) -> Unit,
    onCancelOrder: (String) -> Unit,
    onRequestRefund: (order: OrderRecord, amountIrt: Double, reason: String) -> Unit,
    onRequireSignIn: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenRfq: () -> Unit,
    onOpenInfoPage: (String) -> Unit,
    onOpenAdmin: () -> Unit,
    onSignOut: () -> Unit
) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current

    var showWholesaleDialog by remember { mutableStateOf(false) }
    var showAddressDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var detailOrderTarget by remember { mutableStateOf<OrderRecord?>(null) }
    var refundOrderTarget by remember { mutableStateOf<OrderRecord?>(null) }
    val paymentByOrder = remember(payments) { payments.associateBy { it.orderId } }
    val historyByOrder = remember(orderHistory) { orderHistory.groupBy { it.orderId } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Profile Header
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = DeepNavy)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(36.dp))
                            Column {
                                Text(
                                    text = if (!isSignedIn) strings.guestAccountTitle else (profile?.displayName?.ifBlank { null } ?: (userEmail ?: strings.accountTitle)),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Text(
                                    text = if (!isSignedIn) strings.guestAccountBody else userEmail.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                                )
                            }
                        }
                        LanguageTogglePill(
                            currentLang = lang,
                            onToggle = onSelectLanguage,
                            darkBackground = true
                        )
                    }
                    if (!isSignedIn) {
                        Button(
                            onClick = onRequireSignIn,
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DeepNavy),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("account_guest_signin_button")
                        ) {
                            Text(strings.signInToCheckoutButton, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val tierLabel = when {
                                profile?.accountType == "WHOLESALE" && profile.wholesaleStatus == "APPROVED" -> strings.accountTypeWholesale
                                profile?.wholesaleStatus == "PENDING" -> strings.wholesalePending
                                profile?.wholesaleStatus == "REJECTED" -> strings.wholesaleRejected
                                else -> strings.accountTypeRetail
                            }
                            StatusPill(label = tierLabel, tone = "cyan")
                            if (isAdmin) {
                                StatusPill(label = "ADMIN", tone = "warning")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isAdmin) {
                                Button(
                                    onClick = onOpenAdmin,
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DeepNavy),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_admin_panel_button")
                                ) {
                                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.adminPanelTitle, fontWeight = FontWeight.Bold)
                                }
                            } else if (profile?.wholesaleStatus in listOf(null, "NONE", "REJECTED")) {
                                Button(
                                    onClick = { showWholesaleDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DeepNavy),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Default.BusinessCenter, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.applyWholesale, fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onSignOut,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = strings.signOut, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.signOut)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showEditProfileDialog = true },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("account_edit_profile_button")
                            ) {
                                Text(strings.editProfileButton, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { showChangePasswordDialog = true },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("account_change_password_button")
                            ) {
                                Text(strings.changePasswordButton, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Currency Switcher
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.currencyLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val visible = currencies.filter { it.visible }
                        if (visible.isEmpty()) {
                            item {
                                SelectablePill(label = "IRT", selected = true, onClick = { onSelectCurrency("IRT") })
                            }
                        } else {
                            items(visible, key = { it.code }) { cur ->
                                SelectablePill(
                                    label = "${cur.code} (${cur.symbol})",
                                    selected = activeCurrency?.code == cur.code,
                                    onClick = { onSelectCurrency(cur.code) }
                                )
                            }
                        }
                    }
                    activeCurrency?.rateUpdatedAt?.toDate()?.let { dt ->
                        Text(
                            text = "${strings.rateUpdatedAtLabel}: ${formatTimestamp(dt, lang)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = strings.currencyDisplayDisclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Orders Section (Signed-in only)
        if (isSignedIn) item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = IndustrialBlue)
                        Text("${strings.ordersSection} (${orders.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                    }
                    if (orders.isEmpty()) {
                        Text(strings.noResults, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        orders.take(10).forEach { ord ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(ord.orderNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                                        StatusPill(label = localizedOrderStatus(ord.status, strings), tone = if (ord.status == "DELIVERED") "success" else if (ord.status in listOf("CANCELLED", "PAYMENT_FAILED")) "error" else "info")
                                    }
                                    Text(formatMoney(ord.totalIrt, activeCurrency, lang), style = MaterialTheme.typography.bodyMedium, color = DeepNavy)
                                    val linkedPay = paymentByOrder[ord.id]
                                    if (linkedPay != null) {
                                        Text(
                                            text = "${strings.paymentStatusLabel}: ${linkedPay.status} (${linkedPay.verificationStatus}) • ${linkedPay.providerAmount} ${linkedPay.currencyUnit}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = IndustrialBlue
                                        )
                                    } else {
                                        Text(
                                            text = "${strings.paymentStatusLabel}: ${ord.paymentStatus}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(formatTimestamp(ord.createdAt?.toDate(), lang), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (!ord.shippingCompany.isNullOrBlank() || !ord.trackingNumber.isNullOrBlank()) {
                                        Text(
                                            listOfNotNull(ord.shippingCompany, ord.trackingNumber).joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = IndustrialBlue
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            onClick = { detailOrderTarget = ord },
                                            contentPadding = PaddingValues(0.dp),
                                            modifier = Modifier.testTag("order_details_${ord.id}")
                                        ) {
                                            Text(strings.orderDetailsTitle, color = DeepNavy)
                                        }
                                        if (ord.status in listOf("PENDING_REVIEW", "PENDING_PAYMENT")) {
                                            TextButton(onClick = { onCancelOrder(ord.id) }, contentPadding = PaddingValues(0.dp)) {
                                                Text(strings.cancel, color = ErrorRed)
                                            }
                                        }
                                        if (ord.paymentId != null && ord.paymentStatus in listOf("PAID", "PARTIALLY_REFUNDED")) {
                                            TextButton(onClick = { refundOrderTarget = ord }, contentPadding = PaddingValues(0.dp)) {
                                                Text(strings.requestRefund, color = IndustrialBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (refunds.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text("${strings.refundsSection} (${refunds.size})", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                            refunds.take(5).forEach { r ->
                                Text(
                                    text = "${r.orderNumber}: ${formatMoney(r.amountIrt, null, lang)} — ${r.status}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Payment History (Signed-in only)
        if (isSignedIn && payments.isNotEmpty()) item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${strings.paymentHistorySection} (${payments.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                    payments.take(10).forEach { pay ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${pay.orderNumber} • ${pay.transactionId}", style = MaterialTheme.typography.labelMedium, color = DeepNavy)
                                Text("${pay.providerAmount} ${pay.currencyUnit} • ${pay.verificationStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusPill(pay.status, if (pay.status == "VERIFIED") "success" else if (pay.status in listOf("FAILED", "CANCELLED", "EXPIRED")) "error" else "info")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // Quotations (RFQ) (Signed-in only)
        if (isSignedIn) item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.RequestQuote, contentDescription = null, tint = IndustrialBlue)
                            Text("${strings.quotationsSection} (${quotations.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        }
                        TextButton(onClick = onOpenRfq) { Text(strings.add) }
                    }
                    quotations.take(8).forEach { q ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(q.quoteNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    StatusPill(label = q.status, tone = if (q.status == "QUOTED") "success" else "info")
                                }
                                Text(q.productSummary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                q.quotedTotalIrt?.let {
                                    Text(formatMoney(it, activeCurrency, lang), style = MaterialTheme.typography.labelMedium, color = DeepNavy)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Saved Addresses (Signed-in only)
        if (isSignedIn) item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, tint = IndustrialBlue)
                            Text("${strings.addressesSection} (${addresses.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        }
                        TextButton(onClick = { showAddressDialog = true }) { Text(strings.add) }
                    }
                    addresses.forEach { addr ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(addr.label, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                                Text(listOfNotNull(addr.province.ifBlank { null }, addr.city.ifBlank { null }, addr.streetAddress).joinToString("، "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (!addr.postalCode.isNullOrBlank()) {
                                    Text("${strings.postalCodeLabel}: ${addr.postalCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { onDeleteAddress(addr.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = ErrorRed)
                            }
                        }
                    }
                }
            }
        }

        // Wishlist
        if (wishlist.isNotEmpty()) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Favorite, contentDescription = null, tint = ErrorRed)
                            Text("${strings.wishlistSection} (${wishlist.size})", style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        }
                        wishlist.forEach { w ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenProduct(w.productId) }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (lang == AppLang.FA) w.productNameFa else w.productNameEn, style = MaterialTheme.typography.bodyMedium)
                                Text(w.sku, style = MaterialTheme.typography.labelSmall, color = IndustrialBlue)
                            }
                        }
                    }
                }
            }
        }

        // Info Pages & Technical Resources
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(strings.infoPagesSection, style = MaterialTheme.typography.titleMedium, color = DeepNavy, modifier = Modifier.padding(bottom = 6.dp))
                    listOf(
                        "datasheets" to strings.datasheets,
                        "about" to strings.aboutUs,
                        "contact" to strings.contactUs,
                        "faq" to strings.faq,
                        "shipping" to strings.shippingReturns,
                        "privacy" to strings.privacyPolicy,
                        "terms" to strings.termsConditions
                    ).forEachIndexed { idx, (key, title) ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenInfoPage(key) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = IndustrialBlue, modifier = Modifier.size(18.dp))
                            Text(title, style = MaterialTheme.typography.bodyMedium, color = DeepNavy)
                        }
                    }
                }
            }
        }
    }

    if (showWholesaleDialog) {
        var company by remember { mutableStateOf(profile?.companyName.orEmpty()) }
        var taxId by remember { mutableStateOf(profile?.taxId.orEmpty()) }
        var phone by remember { mutableStateOf(profile?.phone.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showWholesaleDialog = false },
            title = { Text(strings.applyWholesale) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text(strings.companyNameLabel) }, singleLine = true)
                    OutlinedTextField(value = taxId, onValueChange = { taxId = it }, label = { Text("Tax / Reg ID") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.contactPhoneLabel) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onApplyWholesale(company, taxId.ifBlank { null }, phone)
                        showWholesaleDialog = false
                    },
                    enabled = company.isNotBlank() && phone.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showWholesaleDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showAddressDialog) {
        var label by remember { mutableStateOf("") }
        var recipient by remember { mutableStateOf(profile?.displayName.orEmpty()) }
        var phone by remember { mutableStateOf(profile?.phone.orEmpty()) }
        var province by remember { mutableStateOf("") }
        var city by remember { mutableStateOf("") }
        var postalCode by remember { mutableStateOf("") }
        var street by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddressDialog = false },
            title = { Text(strings.addressesSection) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }, singleLine = true)
                    OutlinedTextField(value = recipient, onValueChange = { recipient = it }, label = { Text(strings.recipientNameLabel) }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.recipientPhoneLabel) }, singleLine = true)
                    OutlinedTextField(value = province, onValueChange = { province = it }, label = { Text(strings.provinceLabel) }, singleLine = true)
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text(strings.cityLabel) }, singleLine = true)
                    OutlinedTextField(value = postalCode, onValueChange = { postalCode = it }, label = { Text(strings.postalCodeLabel) }, singleLine = true)
                    OutlinedTextField(value = street, onValueChange = { street = it }, label = { Text(strings.shippingAddressLabel) }, minLines = 2)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveAddress(
                            CustomerAddress(
                                label = label,
                                recipientName = recipient,
                                phone = phone,
                                country = "Iran",
                                province = province,
                                city = city,
                                postalCode = postalCode.ifBlank { null },
                                streetAddress = street,
                                defaultAddr = addresses.isEmpty()
                            )
                        )
                        showAddressDialog = false
                    },
                    enabled = label.isNotBlank() && recipient.isNotBlank() && province.isNotBlank() && city.isNotBlank() && street.length >= 3
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddressDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showEditProfileDialog) {
        var displayName by remember { mutableStateOf(profile?.displayName.orEmpty()) }
        var phone by remember { mutableStateOf(profile?.phone.orEmpty()) }
        var company by remember { mutableStateOf(profile?.companyName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = { Text(strings.editProfileButton) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text(strings.contactNameLabel) }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text(strings.mobileNumberLabel) }, singleLine = true)
                    OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text(strings.companyNameLabel) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateProfile(displayName, phone.ifBlank { null }, company.ifBlank { null })
                        showEditProfileDialog = false
                    },
                    enabled = displayName.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showEditProfileDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showChangePasswordDialog) {
        var currentPwd by remember { mutableStateOf("") }
        var newPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePasswordDialog = false },
            title = { Text(strings.changePasswordTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentPwd,
                        onValueChange = { currentPwd = it },
                        label = { Text(strings.currentPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPwd,
                        onValueChange = { newPwd = it },
                        label = { Text(strings.newPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangePassword(currentPwd, newPwd)
                        showChangePasswordDialog = false
                    },
                    enabled = currentPwd.isNotBlank() && newPwd.length >= 8
                ) { Text(strings.changePasswordButton) }
            },
            dismissButton = { TextButton(onClick = { showChangePasswordDialog = false }) { Text(strings.cancel) } }
        )
    }

    val detailOrder = detailOrderTarget
    if (detailOrder != null) {
        val timeline = historyByOrder[detailOrder.id].orEmpty().sortedBy { it.createdAt?.seconds ?: 0L }
        AlertDialog(
            onDismissRequest = { detailOrderTarget = null },
            title = { Text("${strings.orderDetailsTitle} — ${detailOrder.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(localizedOrderStatus(detailOrder.status, strings), if (detailOrder.status == "DELIVERED") "success" else "info")
                    Text("${strings.totalLabel}: ${formatMoney(detailOrder.totalIrt, activeCurrency, lang)}", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                    Text("${strings.shippingAddressLabel}: ${detailOrder.shippingAddress}", style = MaterialTheme.typography.bodySmall)
                    if (!detailOrder.shippingCompany.isNullOrBlank()) {
                        Text("${strings.shippingCompanyLabel}: ${detailOrder.shippingCompany}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!detailOrder.trackingNumber.isNullOrBlank()) {
                        Text("${strings.trackingNumberLabel}: ${detailOrder.trackingNumber}", style = MaterialTheme.typography.bodySmall, color = IndustrialBlue)
                    }
                    HorizontalDivider()
                    detailOrder.items.forEach { raw ->
                        val itemName = (if (lang == AppLang.FA) raw["nameFa"] else raw["nameEn"])?.toString() ?: raw["sku"]?.toString().orEmpty()
                        val qty = (raw["quantity"] as? Number)?.toLong() ?: 1L
                        val unit = (raw["unitPriceIrt"] as? Number)?.toDouble() ?: 0.0
                        Text("• $itemName × $qty (${formatMoney(unit, activeCurrency, lang)})", style = MaterialTheme.typography.labelSmall)
                    }
                    HorizontalDivider()
                    Text(strings.orderTrackingTimeline, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                    if (timeline.isEmpty()) {
                        Text(strings.noHistoryYet, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        timeline.forEach { h ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${localizedOrderStatus(h.newStatus, strings)} — ${formatTimestamp(h.createdAt?.toDate(), lang)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = DeepNavy
                                )
                                if (!h.shippingCompany.isNullOrBlank() || !h.trackingNumber.isNullOrBlank()) {
                                    Text(listOfNotNull(h.shippingCompany, h.trackingNumber).joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = IndustrialBlue)
                                }
                                if (!h.note.isNullOrBlank()) {
                                    Text(h.note.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailOrderTarget = null }) { Text(strings.close) }
            }
        )
    }

    val targetOrder = refundOrderTarget
    if (targetOrder != null) {
        var amountStr by remember(targetOrder) { mutableStateOf(targetOrder.totalIrt.toLong().toString()) }
        var reason by remember(targetOrder) { mutableStateOf("") }
        val amountVal = amountStr.toDoubleOrNull() ?: 0.0
        AlertDialog(
            onDismissRequest = { refundOrderTarget = null },
            title = { Text("${strings.requestRefund} — ${targetOrder.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountStr,
                        onValueChange = { amountStr = it },
                        label = { Text(strings.refundAmountLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(strings.refundReasonLabel) },
                        minLines = 2
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRequestRefund(targetOrder, amountVal, reason)
                        refundOrderTarget = null
                    },
                    enabled = amountVal > 0.0 && amountVal <= targetOrder.totalIrt && reason.trim().length >= 3
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { refundOrderTarget = null }) { Text(strings.cancel) } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoResourceScreen(
    pageKey: String,
    settings: WebsiteSettings,
    products: List<Product>,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    val uriHandler = LocalUriHandler.current

    val title = when (pageKey) {
        "about" -> strings.aboutUs
        "contact" -> strings.contactUs
        "faq" -> strings.faq
        "shipping" -> strings.shippingReturns
        "privacy" -> strings.privacyPolicy
        "terms" -> strings.termsConditions
        else -> strings.datasheets
    }
    val body = when (pageKey) {
        "about" -> (if (lang == AppLang.FA) settings.aboutFa else settings.aboutEn).orEmpty()
        "shipping" -> (if (lang == AppLang.FA) settings.shippingPolicyFa else settings.shippingPolicyEn).orEmpty()
        "privacy" -> (if (lang == AppLang.FA) settings.privacyPolicyFa else settings.privacyPolicyEn).orEmpty()
        "terms" -> (if (lang == AppLang.FA) settings.termsFa else settings.termsEn).orEmpty()
        "contact" -> buildString {
            settings.supportEmail?.takeIf { it.isNotBlank() }?.let { append("Email: $it\n") }
            settings.supportPhone?.takeIf { it.isNotBlank() }?.let { append("Phone: $it\n") }
            settings.businessCountry?.takeIf { it.isNotBlank() }?.let { append("Country: $it\n") }
        }
        "faq" -> if (lang == AppLang.FA) {
            "• سیم فیوز (Fusible Link) چه تفاوتی با سیم معمولی دارد؟\nسیم فیوز دارای مشخصات ذوب و حفاظتی تعریف‌شده توسط سازنده است و در دسته‌بندی مجزا قرار دارد.\n\n• آیا پرداخت آنلاین بین‌المللی فعال است؟\nخیر. تا زمان پیکربندی کشور فعالیت و درگاه پرداخت در پنل مدیریت، سفارش‌ها به‌صورت پیش‌فاکتور ثبت می‌شوند."
        } else {
            "• How is Fusible Link Wire different from standard automotive wire?\nFusible link wires have manufacturer-specified protective melt characteristics and live in a dedicated catalog category.\n\n• Is live international payment enabled?\nNo. Until business country, legal eligibility, and a payment provider are configured in Admin Settings, orders are created as order requests for review."
        }
        else -> ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (pageKey == "datasheets") {
                val withSheets = products.filter { !it.datasheetUrl.isNullOrBlank() }
                if (withSheets.isEmpty()) {
                    item {
                        Text(strings.noResults, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    items(withSheets, key = { it.id }) { p ->
                        Card(
                            onClick = { runCatching { uriHandler.openUri(p.datasheetUrl.orEmpty()) } },
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(if (lang == AppLang.FA) p.nameFa else p.nameEn, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                                    Text("SKU: ${p.sku} • ${p.manufacturerName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Icon(Icons.Default.Description, contentDescription = strings.openDatasheet, tint = IndustrialBlue)
                            }
                        }
                    }
                }
            } else {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = body.ifBlank {
                                if (lang == AppLang.FA) "محتوای این صفحه از بخش «برند و تنظیمات» در پنل مدیریت قابل ویرایش است."
                                else "Configure this page's content from Admin Panel → Brand & Settings."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}
