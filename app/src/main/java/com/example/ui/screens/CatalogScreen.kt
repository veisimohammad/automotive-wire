package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.Category
import com.example.data.model.CurrencyConfig
import com.example.data.model.Manufacturer
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.ui.CatalogFilter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ProductCard
import com.example.ui.components.SelectablePill
import com.example.ui.components.StoreSearchBar
import com.example.ui.i18n.AppLang
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    products: List<Product>,
    variants: List<ProductVariant>,
    categories: List<Category>,
    manufacturers: List<Manufacturer>,
    activeCurrency: CurrencyConfig?,
    filter: CatalogFilter,
    isAdmin: Boolean,
    onUpdateFilter: ((CatalogFilter) -> CatalogFilter) -> Unit,
    onClearFilters: () -> Unit,
    onSelectProduct: (String) -> Unit,
    onOpenAdmin: () -> Unit
) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    var showFilterSheet by remember { mutableStateOf(false) }

    val inStockProductIds = remember(variants) {
        variants.filter { it.active && it.stock > 0L }.map { it.productId }.toSet()
    }

    val activeFilterCount = remember(filter) {
        listOfNotNull(
            filter.categoryId,
            filter.manufacturerId,
            filter.wireGaugeMm2?.takeIf { it.isNotBlank() },
            filter.awg?.takeIf { it.isNotBlank() },
            filter.voltageRating?.takeIf { it.isNotBlank() },
            filter.temperatureRange?.takeIf { it.isNotBlank() },
            filter.color?.takeIf { it.isNotBlank() },
            filter.conductorMaterial?.takeIf { it.isNotBlank() },
            filter.vehicleId
        ).size + (if (filter.inStockOnly) 1 else 0) + (if (filter.fusibleLinkOnly) 1 else 0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.allProductsTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = DeepNavy
                )
                if (activeFilterCount > 0 || filter.query.isNotBlank()) {
                    TextButton(onClick = onClearFilters) {
                        Text(strings.clearFilters)
                    }
                }
            }
            StoreSearchBar(
                query = filter.query,
                onQueryChange = { q -> onUpdateFilter { it.copy(query = q) } },
                onFilterClick = { showFilterSheet = true },
                activeFilterCount = activeFilterCount
            )
            Text(
                text = strings.skuPriorityNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SelectablePill(
                        label = strings.fusibleLinkOnly,
                        selected = filter.fusibleLinkOnly,
                        onClick = { onUpdateFilter { it.copy(fusibleLinkOnly = !it.fusibleLinkOnly) } }
                    )
                }
                item {
                    SelectablePill(
                        label = strings.availabilityOnly,
                        selected = filter.inStockOnly,
                        onClick = { onUpdateFilter { it.copy(inStockOnly = !it.inStockOnly) } }
                    )
                }
                items(categories.filter { it.active }, key = { it.id }) { cat ->
                    SelectablePill(
                        label = if (lang == AppLang.FA) cat.nameFa else cat.nameEn,
                        selected = filter.categoryId == cat.id,
                        onClick = {
                            onUpdateFilter {
                                it.copy(categoryId = if (it.categoryId == cat.id) null else cat.id)
                            }
                        }
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        if (products.isEmpty()) {
            Column(modifier = Modifier.padding(16.dp)) {
                EmptyStateCard(
                    title = if (activeFilterCount > 0 || filter.query.isNotBlank()) strings.noResults else strings.emptyCatalogTitle,
                    body = if (activeFilterCount > 0 || filter.query.isNotBlank()) strings.clearFilters else strings.emptyCatalogBody,
                    icon = Icons.Default.FilterListOff,
                    actionLabel = when {
                        activeFilterCount > 0 || filter.query.isNotBlank() -> strings.clearFilters
                        isAdmin -> strings.openAdminSetup
                        else -> null
                    },
                    onAction = when {
                        activeFilterCount > 0 || filter.query.isNotBlank() -> onClearFilters
                        isAdmin -> onOpenAdmin
                        else -> null
                    }
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(products.chunked(2), key = { row -> row.joinToString("_") { it.id } }) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { prod ->
                            ProductCard(
                                product = prod,
                                currency = activeCurrency,
                                hasStock = prod.id in inStockProductIds,
                                onClick = { onSelectProduct(prod.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var draft by remember(filter) { mutableStateOf(filter) }

        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(strings.filter, style = MaterialTheme.typography.headlineSmall, color = DeepNavy)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.fusibleLinkOnly, style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = draft.fusibleLinkOnly,
                        onCheckedChange = { draft = draft.copy(fusibleLinkOnly = it) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.availabilityOnly, style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = draft.inStockOnly,
                        onCheckedChange = { draft = draft.copy(inStockOnly = it) }
                    )
                }

                if (manufacturers.isNotEmpty()) {
                    Text(strings.manufacturerLabel, style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(manufacturers, key = { it.id }) { mfg ->
                            SelectablePill(
                                label = mfg.name,
                                selected = draft.manufacturerId == mfg.id,
                                onClick = {
                                    draft = draft.copy(manufacturerId = if (draft.manufacturerId == mfg.id) null else mfg.id)
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = draft.wireGaugeMm2.orEmpty(),
                    onValueChange = { draft = draft.copy(wireGaugeMm2 = it.ifBlank { null }) },
                    label = { Text(strings.gaugeMm2Label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.awg.orEmpty(),
                    onValueChange = { draft = draft.copy(awg = it.ifBlank { null }) },
                    label = { Text(strings.awgLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.voltageRating.orEmpty(),
                    onValueChange = { draft = draft.copy(voltageRating = it.ifBlank { null }) },
                    label = { Text(strings.voltageLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.temperatureRange.orEmpty(),
                    onValueChange = { draft = draft.copy(temperatureRange = it.ifBlank { null }) },
                    label = { Text(strings.tempRangeLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.color.orEmpty(),
                    onValueChange = { draft = draft.copy(color = it.ifBlank { null }) },
                    label = { Text(strings.colorLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = draft.conductorMaterial.orEmpty(),
                    onValueChange = { draft = draft.copy(conductorMaterial = it.ifBlank { null }) },
                    label = { Text(strings.materialLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onClearFilters()
                            showFilterSheet = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(strings.clearFilters)
                    }
                    Button(
                        onClick = {
                            onUpdateFilter { draft }
                            showFilterSheet = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(strings.apply)
                    }
                }
            }
        }
    }
}
