package com.example.ui.screens.admin

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLog
import com.example.data.model.Category
import com.example.data.model.CurrencyConfig
import com.example.data.model.Manufacturer
import com.example.data.model.OrderRecord
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.QuotationRecord
import com.example.data.model.UserProfile
import com.example.data.model.Vehicle
import com.example.data.model.VehicleCompatibility
import com.example.data.model.WebsiteSettings
import com.example.data.payment.PaymentEventLog
import com.example.data.payment.PaymentProviderConfig
import com.example.data.payment.PaymentRecord
import com.example.data.payment.RefundRecord
import com.example.ui.AppViewModel
import com.example.ui.components.SelectablePill
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

enum class AdminTab {
    OVERVIEW,
    PRODUCTS,
    CATEGORIES,
    MANUFACTURERS,
    VEHICLES,
    ORDERS,
    PAYMENTS,
    QUOTATIONS,
    CUSTOMERS,
    CURRENCIES,
    SETTINGS,
    AUDIT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    viewModel: AppViewModel,
    settings: WebsiteSettings,
    categories: List<Category>,
    manufacturers: List<Manufacturer>,
    products: List<Product>,
    variants: List<ProductVariant>,
    vehicles: List<Vehicle>,
    compatibility: List<VehicleCompatibility>,
    orders: List<OrderRecord>,
    quotations: List<QuotationRecord>,
    customers: List<UserProfile>,
    currencies: List<CurrencyConfig>,
    auditLogs: List<AuditLog>,
    paymentProviders: List<PaymentProviderConfig>,
    payments: List<PaymentRecord>,
    paymentEvents: List<PaymentEventLog>,
    refunds: List<RefundRecord>,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(AdminTab.OVERVIEW) }

    val tabLabels = mapOf(
        AdminTab.OVERVIEW to strings.adminOverview,
        AdminTab.PRODUCTS to strings.adminProducts,
        AdminTab.CATEGORIES to strings.adminCategories,
        AdminTab.MANUFACTURERS to strings.adminManufacturers,
        AdminTab.VEHICLES to strings.adminVehicles,
        AdminTab.ORDERS to strings.adminOrders,
        AdminTab.PAYMENTS to strings.adminPayments,
        AdminTab.QUOTATIONS to strings.adminQuotations,
        AdminTab.CUSTOMERS to strings.adminCustomers,
        AdminTab.CURRENCIES to strings.adminCurrencies,
        AdminTab.SETTINGS to strings.adminSettings,
        AdminTab.AUDIT to strings.adminAuditLogs
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.adminPanelTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
            ) {
                items(AdminTab.entries, key = { it.name }) { tab ->
                    SelectablePill(
                        label = tabLabels[tab] ?: tab.name,
                        selected = activeTab == tab,
                        onClick = { activeTab = tab }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            when (activeTab) {
                AdminTab.OVERVIEW -> AdminOverviewTab(
                    productsCount = products.size,
                    variantsCount = variants.size,
                    categoriesCount = categories.size,
                    manufacturersCount = manufacturers.size,
                    vehiclesCount = vehicles.size,
                    ordersCount = orders.size,
                    quotationsCount = quotations.size,
                    customersCount = customers.size,
                    currenciesCount = currencies.size,
                    pendingWholesaleCount = customers.count { it.wholesaleStatus == "PENDING" },
                    onSeedCategories = {
                        scope.launch {
                            viewModel.catalogRepo.initializeStandardCategories()
                                .onSuccess { viewModel.notify("19 categories initialized") }
                                .onFailure { viewModel.notify(it.message ?: "Error") }
                        }
                    },
                    onSeedCurrencies = {
                        scope.launch {
                            viewModel.catalogRepo.initializeBaseCurrencies()
                                .onSuccess { viewModel.notify("IRT / USD / EUR initialized") }
                                .onFailure { viewModel.notify(it.message ?: "Error") }
                        }
                    },
                    onJumpToTab = { activeTab = it }
                )

                AdminTab.PRODUCTS -> AdminProductsTab(
                    viewModel = viewModel,
                    products = products,
                    variants = variants,
                    categories = categories,
                    manufacturers = manufacturers
                )

                AdminTab.CATEGORIES -> AdminCategoriesTab(viewModel, categories)
                AdminTab.MANUFACTURERS -> AdminManufacturersTab(viewModel, manufacturers)
                AdminTab.VEHICLES -> AdminVehiclesTab(viewModel, vehicles, products, compatibility)
                AdminTab.ORDERS -> AdminOrdersTab(viewModel, orders, currencies.firstOrNull { it.baseCurrency })
                AdminTab.PAYMENTS -> AdminPaymentsTab(viewModel, paymentProviders, payments, paymentEvents, refunds)
                AdminTab.QUOTATIONS -> AdminQuotationsTab(viewModel, quotations)
                AdminTab.CUSTOMERS -> AdminCustomersTab(viewModel, customers)
                AdminTab.CURRENCIES -> AdminCurrenciesTab(viewModel, currencies)
                AdminTab.SETTINGS -> AdminSettingsTab(viewModel, settings)
                AdminTab.AUDIT -> AdminAuditTab(auditLogs)
            }
        }
    }
}

@Composable
private fun AdminOverviewTab(
    productsCount: Int,
    variantsCount: Int,
    categoriesCount: Int,
    manufacturersCount: Int,
    vehiclesCount: Int,
    ordersCount: Int,
    quotationsCount: Int,
    customersCount: Int,
    currenciesCount: Int,
    pendingWholesaleCount: Int,
    onSeedCategories: () -> Unit,
    onSeedCurrencies: () -> Unit,
    onJumpToTab: (AdminTab) -> Unit
) {
    val strings = LocalAppStrings.current
    val kpis = listOf(
        Triple(strings.adminProducts, "$productsCount / $variantsCount var", AdminTab.PRODUCTS),
        Triple(strings.adminCategories, "$categoriesCount", AdminTab.CATEGORIES),
        Triple(strings.adminManufacturers, "$manufacturersCount", AdminTab.MANUFACTURERS),
        Triple(strings.adminVehicles, "$vehiclesCount", AdminTab.VEHICLES),
        Triple(strings.adminOrders, "$ordersCount", AdminTab.ORDERS),
        Triple(strings.adminQuotations, "$quotationsCount", AdminTab.QUOTATIONS),
        Triple(strings.adminCustomers, "$customersCount ($pendingWholesaleCount pending)", AdminTab.CUSTOMERS),
        Triple(strings.adminCurrencies, "$currenciesCount", AdminTab.CURRENCIES)
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.adminOverview, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                    Button(
                        onClick = onSeedCategories,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(strings.seedStandardCategories)
                    }
                    OutlinedButton(
                        onClick = onSeedCurrencies,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(strings.seedDefaultCurrencies)
                    }
                }
            }
        }
        items(kpis.chunked(2)) { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, value, tab) ->
                    Card(
                        onClick = { onJumpToTab(tab) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
