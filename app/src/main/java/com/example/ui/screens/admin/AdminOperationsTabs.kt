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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.ALL_ORDER_STATUSES
import com.example.data.model.CurrencyConfig
import com.example.data.model.OrderRecord
import com.example.data.model.Product
import com.example.data.model.QuotationRecord
import com.example.data.model.UserProfile
import com.example.data.model.Vehicle
import com.example.data.model.VehicleCompatibility
import com.example.ui.AppViewModel
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.i18n.formatMoney
import com.example.ui.i18n.localizedOrderStatus
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun AdminVehiclesTab(
    viewModel: AppViewModel,
    vehicles: List<Vehicle>,
    products: List<Product>,
    compatibility: List<VehicleCompatibility>
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var showVehicleDialog by remember { mutableStateOf(false) }
    var linkTargetVehicle by remember { mutableStateOf<Vehicle?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Button(
                onClick = { showVehicleDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("+ Add Vehicle") }
        }
        items(vehicles, key = { it.id }) { v ->
            val links = compatibility.filter { it.vehicleId == v.id }
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(v.displayLabel(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                    Text("${v.vehicleCategory} • ${links.size} linked products", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { linkTargetVehicle = v }) { Text("Link Verified Product") }
                }
            }
        }
    }

    if (showVehicleDialog) {
        var make by remember { mutableStateOf("") }
        var model by remember { mutableStateOf("") }
        var year by remember { mutableStateOf("2024") }
        var engine by remember { mutableStateOf("") }
        var fuel by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("Passenger") }
        AlertDialog(
            onDismissRequest = { showVehicleDialog = false },
            title = { Text("Add Vehicle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = make, onValueChange = { make = it }, label = { Text("Make*") })
                    OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Model*") })
                    OutlinedTextField(value = year, onValueChange = { year = it.filter { c -> c.isDigit() } }, label = { Text("Year*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = engine, onValueChange = { engine = it }, label = { Text("Engine") })
                    OutlinedTextField(value = fuel, onValueChange = { fuel = it }, label = { Text("Fuel Type") })
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category*") })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.catalogRepo.saveVehicle(
                                Vehicle(
                                    make = make, model = model, year = year.toLongOrNull() ?: 2024L,
                                    engine = engine.ifBlank { null }, fuelType = fuel.ifBlank { null },
                                    vehicleCategory = category
                                )
                            ).onSuccess { showVehicleDialog = false }
                        }
                    },
                    enabled = make.isNotBlank() && model.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showVehicleDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (linkTargetVehicle != null) {
        var selectedProduct by remember { mutableStateOf(products.firstOrNull()) }
        var position by remember { mutableStateOf("") }
        var verified by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { linkTargetVehicle = null },
            title = { Text("Link to ${linkTargetVehicle!!.displayLabel()}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(products, key = { it.id }) { p ->
                            SelectablePill(
                                label = p.sku,
                                selected = selectedProduct?.id == p.id,
                                onClick = { selectedProduct = p }
                            )
                        }
                    }
                    OutlinedTextField(value = position, onValueChange = { position = it }, label = { Text("Position / Circuit") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Verified Manufacturer Fitment")
                        Switch(checked = verified, onCheckedChange = { verified = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val p = selectedProduct ?: return@Button
                        val v = linkTargetVehicle ?: return@Button
                        scope.launch {
                            viewModel.catalogRepo.saveCompatibility(
                                VehicleCompatibility(
                                    productId = p.id,
                                    productSku = p.sku,
                                    vehicleId = v.id,
                                    vehicleLabel = v.displayLabel(),
                                    position = position.ifBlank { null },
                                    verified = verified
                                )
                            ).onSuccess { linkTargetVehicle = null }
                        }
                    },
                    enabled = selectedProduct != null
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { linkTargetVehicle = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AdminOrdersTab(
    viewModel: AppViewModel,
    orders: List<OrderRecord>,
    baseCurrency: CurrencyConfig?
) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<OrderRecord?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(orders, key = { it.id }) { ord ->
            Card(
                onClick = { editing = ord },
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ord.orderNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        StatusPill(localizedOrderStatus(ord.status, strings), if (ord.status == "DELIVERED") "success" else if (ord.status in listOf("CANCELLED", "PAYMENT_FAILED")) "error" else "info")
                    }
                    Text(formatMoney(ord.totalIrt, baseCurrency, lang), style = MaterialTheme.typography.bodyMedium)
                    Text(ord.shippingAddress, style = MaterialTheme.typography.bodySmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!ord.shippingCompany.isNullOrBlank() || !ord.trackingNumber.isNullOrBlank()) {
                        Text(
                            listOfNotNull(ord.shippingCompany, ord.trackingNumber).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    if (editing != null) {
        val ord = editing!!
        var status by remember { mutableStateOf(ord.status) }
        var paymentStatus by remember { mutableStateOf(ord.paymentStatus) }
        var shippingCompany by remember { mutableStateOf(ord.shippingCompany.orEmpty()) }
        var tracking by remember { mutableStateOf(ord.trackingNumber.orEmpty()) }
        var statusNote by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Manage ${ord.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ALL_ORDER_STATUSES) { s ->
                            SelectablePill(label = localizedOrderStatus(s, strings), selected = status == s, onClick = { status = s })
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("UNPAID_AWAITING_GATEWAY", "INVOICE_ISSUED", "PAID", "PARTIALLY_REFUNDED", "REFUNDED")) { ps ->
                            SelectablePill(label = ps, selected = paymentStatus == ps, onClick = { paymentStatus = ps })
                        }
                    }
                    OutlinedTextField(value = shippingCompany, onValueChange = { shippingCompany = it }, label = { Text(strings.shippingCompanyLabel) }, singleLine = true)
                    OutlinedTextField(value = tracking, onValueChange = { tracking = it }, label = { Text(strings.trackingNumberLabel) }, singleLine = true)
                    OutlinedTextField(value = statusNote, onValueChange = { statusNote = it }, label = { Text(strings.statusNoteLabel) }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        viewModel.customerRepo.adminUpdateOrder(
                            orderId = ord.id,
                            orderUserId = ord.userId,
                            previousStatus = ord.status,
                            status = status,
                            paymentStatus = paymentStatus,
                            shippingCompany = shippingCompany.ifBlank { null },
                            trackingNumber = tracking.ifBlank { null },
                            adminNotes = ord.adminNotes,
                            statusNote = statusNote.ifBlank { null }
                        ).onSuccess { viewModel.notify("Order updated & logged"); editing = null }
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AdminQuotationsTab(viewModel: AppViewModel, quotations: List<QuotationRecord>) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<QuotationRecord?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(quotations, key = { it.id }) { q ->
            Card(
                onClick = { editing = q },
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(q.quoteNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        StatusPill(q.status, if (q.status == "QUOTED") "success" else "info")
                    }
                    Text("${q.contactName} (${q.companyName ?: "Retail"}) • Qty: ${q.requestedQty}", style = MaterialTheme.typography.labelSmall)
                    Text(q.productSummary, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
    }

    if (editing != null) {
        val q = editing!!
        var status by remember { mutableStateOf(q.status) }
        var total by remember { mutableStateOf(q.quotedTotalIrt?.toString().orEmpty()) }
        var notes by remember { mutableStateOf(q.adminNotes.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Manage ${q.quoteNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("SUBMITTED", "REVIEWING", "QUOTED", "ACCEPTED", "REJECTED", "CANCELLED")) { s ->
                            SelectablePill(label = s, selected = status == s, onClick = { status = s })
                        }
                    }
                    OutlinedTextField(value = total, onValueChange = { total = it }, label = { Text("Quoted Total (IRT)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Admin Notes") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        viewModel.customerRepo.adminUpdateQuotation(q.id, status, total.toDoubleOrNull(), notes.ifBlank { null })
                            .onSuccess { viewModel.notify("Quotation updated"); editing = null }
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AdminCustomersTab(viewModel: AppViewModel, customers: List<UserProfile>) {
    val scope = rememberCoroutineScope()
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(customers, key = { it.id }) { c ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.displayName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                            Text(c.email.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill("${c.accountType} (${c.wholesaleStatus})", if (c.wholesaleStatus == "APPROVED") "success" else if (c.wholesaleStatus == "PENDING") "warning" else "info")
                    }
                    c.companyName?.takeIf { it.isNotBlank() }?.let { Text("Company: $it", style = MaterialTheme.typography.bodySmall) }
                    if (c.wholesaleStatus == "PENDING" || c.accountType == "WHOLESALE") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                scope.launch {
                                    viewModel.customerRepo.adminSetWholesaleDecision(c.id, true, 10.0)
                                        .onSuccess { viewModel.notify("Wholesale approved") }
                                }
                            }) { Text("Approve") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    viewModel.customerRepo.adminSetWholesaleDecision(c.id, false, 0.0)
                                        .onSuccess { viewModel.notify("Set Retail") }
                                }
                            }) { Text("Reject / Retail") }
                        }
                    }
                }
            }
        }
    }
}
