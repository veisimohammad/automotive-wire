package com.example.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLog
import com.example.data.model.CurrencyConfig
import com.example.data.model.WebsiteSettings
import com.example.ui.AppViewModel
import com.example.ui.components.BrandLogo
import com.example.ui.components.BrandLogoVariant
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.i18n.formatTimestamp
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun AdminCurrenciesTab(viewModel: AppViewModel, currencies: List<CurrencyConfig>) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CurrencyConfig?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { editing = CurrencyConfig(code = "", nameFa = "", nameEn = "", symbol = "", irtPerUnit = 1.0, baseCurrency = false) },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("+ Currency") }
                OutlinedButton(
                    onClick = { scope.launch { viewModel.catalogRepo.initializeBaseCurrencies() } },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("Init Base") }
            }
        }
        items(currencies, key = { it.code }) { cur ->
            Card(
                onClick = { editing = cur },
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("${cur.code} (${cur.symbol}) — ${cur.nameEn}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        Text("1 ${cur.code} = ${cur.irtPerUnit} IRT • Updated: ${formatTimestamp(cur.rateUpdatedAt?.toDate(), lang)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(if (cur.baseCurrency) "BASE" else if (cur.visible) "VISIBLE" else "HIDDEN", if (cur.baseCurrency) "cyan" else "info")
                }
            }
        }
    }

    if (editing != null) {
        val c = editing!!
        var code by remember { mutableStateOf(c.code) }
        var nameFa by remember { mutableStateOf(c.nameFa) }
        var nameEn by remember { mutableStateOf(c.nameEn) }
        var symbol by remember { mutableStateOf(c.symbol) }
        var rate by remember { mutableStateOf(c.irtPerUnit.toString()) }
        var decimals by remember { mutableStateOf(c.decimals.toString()) }
        var rounding by remember { mutableStateOf(c.roundingStep.toString()) }
        var visible by remember { mutableStateOf(c.visible) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Currency Rate") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = code, onValueChange = { code = it.uppercase() }, label = { Text("Code (e.g. USD)*") })
                    OutlinedTextField(value = nameFa, onValueChange = { nameFa = it }, label = { Text("Name (FA)*") })
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Name (EN)*") })
                    OutlinedTextField(value = symbol, onValueChange = { symbol = it }, label = { Text("Symbol*") })
                    OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("IRT per 1 unit*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(value = decimals, onValueChange = { decimals = it.filter { ch -> ch.isDigit() } }, label = { Text("Decimals (0-4)") })
                    OutlinedTextField(value = rounding, onValueChange = { rounding = it }, label = { Text("Rounding Step") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Visible to customers")
                        Switch(checked = visible, onCheckedChange = { visible = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.catalogRepo.saveCurrency(
                                c.copy(
                                    code = code, nameFa = nameFa, nameEn = nameEn, symbol = symbol,
                                    irtPerUnit = rate.toDoubleOrNull() ?: 1.0,
                                    decimals = decimals.toLongOrNull() ?: 0L,
                                    roundingStep = rounding.toDoubleOrNull() ?: 0.0,
                                    visible = visible
                                )
                            ).onSuccess { viewModel.notify("Currency saved"); editing = null }
                        }
                    },
                    enabled = code.isNotBlank() && nameFa.isNotBlank() && nameEn.isNotBlank() && symbol.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AdminSettingsTab(viewModel: AppViewModel, settings: WebsiteSettings) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var storeNameFa by remember(settings) { mutableStateOf(settings.storeNameFa) }
    var storeNameEn by remember(settings) { mutableStateOf(settings.storeNameEn) }
    var taglineFa by remember(settings) { mutableStateOf(settings.taglineFa.orEmpty()) }
    var taglineEn by remember(settings) { mutableStateOf(settings.taglineEn.orEmpty()) }
    var logoVariant by remember(settings) { mutableStateOf(settings.logoVariant) }
    var customLogoUrl by remember(settings) { mutableStateOf(settings.customLogoUrl.orEmpty()) }
    var tax by remember(settings) { mutableStateOf(settings.taxPercent.toString()) }
    var shipping by remember(settings) { mutableStateOf(settings.flatShippingIrt.toString()) }
    var freeShip by remember(settings) { mutableStateOf(settings.freeShippingThresholdIrt.toString()) }
    var country by remember(settings) { mutableStateOf(settings.businessCountry.orEmpty()) }
    var paymentName by remember(settings) { mutableStateOf(settings.paymentProviderName.orEmpty()) }
    var paymentEnabled by remember(settings) { mutableStateOf(settings.paymentProviderEnabled) }
    var email by remember(settings) { mutableStateOf(settings.supportEmail.orEmpty()) }
    var phone by remember(settings) { mutableStateOf(settings.supportPhone.orEmpty()) }
    var aboutFa by remember(settings) { mutableStateOf(settings.aboutFa.orEmpty()) }
    var aboutEn by remember(settings) { mutableStateOf(settings.aboutEn.orEmpty()) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Live Brand Logo Preview (Light & Dark)
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Brand Logo Preview (Light & Dark)", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                    Box(modifier = Modifier.fillMaxWidth().background(Color.White, MaterialTheme.shapes.medium).padding(12.dp)) {
                        BrandLogo(storeNameEn.ifBlank { "Store" }, taglineEn, BrandLogoVariant.fromString(logoVariant), darkBackground = false, customLogoUrl = customLogoUrl.ifBlank { null })
                    }
                    Box(modifier = Modifier.fillMaxWidth().background(DeepNavy, MaterialTheme.shapes.medium).padding(12.dp)) {
                        BrandLogo(storeNameFa.ifBlank { "فروشگاه" }, taglineFa, BrandLogoVariant.fromString(logoVariant), darkBackground = true, customLogoUrl = customLogoUrl.ifBlank { null })
                    }
                }
            }
        }

        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = storeNameFa, onValueChange = { storeNameFa = it }, label = { Text(strings.storeNameFaLabel) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = storeNameEn, onValueChange = { storeNameEn = it }, label = { Text(strings.storeNameEnLabel) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = taglineFa, onValueChange = { taglineFa = it }, label = { Text("Tagline (FA)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = taglineEn, onValueChange = { taglineEn = it }, label = { Text("Tagline (EN)") }, modifier = Modifier.fillMaxWidth())

                    Text(strings.logoVariantLabel, style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("HORIZONTAL", "COMPACT", "MONOCHROME")) { v ->
                            SelectablePill(label = v, selected = logoVariant == v, onClick = { logoVariant = v })
                        }
                    }
                    OutlinedTextField(value = customLogoUrl, onValueChange = { customLogoUrl = it }, label = { Text(strings.customLogoUrlLabel) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tax, onValueChange = { tax = it }, label = { Text("Tax %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = shipping, onValueChange = { shipping = it }, label = { Text("Flat Shipping (IRT)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = freeShip, onValueChange = { freeShip = it }, label = { Text("Free Shipping Threshold (IRT)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Business Legal Country") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = paymentName, onValueChange = { paymentName = it }, label = { Text("Payment Provider Name") }, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Payment Provider Configured")
                        Switch(checked = paymentEnabled, onCheckedChange = { paymentEnabled = it })
                    }
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Support Email") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Support Phone") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = aboutFa, onValueChange = { aboutFa = it }, label = { Text("About Us (FA)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = aboutEn, onValueChange = { aboutEn = it }, label = { Text("About Us (EN)") }, minLines = 2, modifier = Modifier.fillMaxWidth())

                    Button(
                        onClick = {
                            scope.launch {
                                viewModel.catalogRepo.saveSettings(
                                    settings.copy(
                                        storeNameFa = storeNameFa,
                                        storeNameEn = storeNameEn,
                                        taglineFa = taglineFa.ifBlank { null },
                                        taglineEn = taglineEn.ifBlank { null },
                                        logoVariant = logoVariant,
                                        customLogoUrl = customLogoUrl.ifBlank { null },
                                        taxPercent = tax.toDoubleOrNull() ?: 0.0,
                                        flatShippingIrt = shipping.toDoubleOrNull() ?: 0.0,
                                        freeShippingThresholdIrt = freeShip.toDoubleOrNull() ?: 0.0,
                                        businessCountry = country.ifBlank { null },
                                        paymentProviderName = paymentName.ifBlank { null },
                                        paymentProviderEnabled = paymentEnabled,
                                        supportEmail = email.ifBlank { null },
                                        supportPhone = phone.ifBlank { null },
                                        aboutFa = aboutFa.ifBlank { null },
                                        aboutEn = aboutEn.ifBlank { null }
                                    )
                                ).onSuccess { viewModel.notify("Brand & store settings saved") }
                                    .onFailure { viewModel.notify(it.message ?: "Error") }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) { Text(strings.save, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
fun AdminAuditTab(logs: List<AuditLog>) {
    val lang = LocalAppLang.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(logs, key = { it.id }) { log ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${log.action} • ${log.entityType}", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                        Text(formatTimestamp(log.createdAt?.toDate(), lang), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                    Text("${log.actorEmail ?: log.actorUid} (${log.entityId})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
