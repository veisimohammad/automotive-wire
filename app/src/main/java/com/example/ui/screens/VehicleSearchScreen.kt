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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CurrencyConfig
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.Vehicle
import com.example.data.model.VehicleCompatibility
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ProductCard
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.SuccessGreen

@Composable
fun VehicleSearchScreen(
    vehicles: List<Vehicle>,
    compatibility: List<VehicleCompatibility>,
    products: List<Product>,
    variants: List<ProductVariant>,
    activeCurrency: CurrencyConfig?,
    isAdmin: Boolean,
    onSelectProduct: (String) -> Unit,
    onOpenAdmin: () -> Unit
) {
    val strings = LocalAppStrings.current
    var selectedMake by remember { mutableStateOf<String?>(null) }
    var selectedModel by remember { mutableStateOf<String?>(null) }
    var selectedYear by remember { mutableStateOf<Long?>(null) }
    var selectedVehicleId by remember { mutableStateOf<String?>(null) }

    val makes = remember(vehicles) { vehicles.map { it.make }.distinct().sorted() }
    val models = remember(vehicles, selectedMake) {
        vehicles.filter { selectedMake == null || it.make == selectedMake }
            .map { it.model }.distinct().sorted()
    }
    val years = remember(vehicles, selectedMake, selectedModel) {
        vehicles.filter {
            (selectedMake == null || it.make == selectedMake) &&
                (selectedModel == null || it.model == selectedModel)
        }.map { it.year }.distinct().sortedDescending()
    }
    val matchedVehicles = remember(vehicles, selectedMake, selectedModel, selectedYear) {
        vehicles.filter {
            (selectedMake == null || it.make == selectedMake) &&
                (selectedModel == null || it.model == selectedModel) &&
                (selectedYear == null || it.year == selectedYear)
        }
    }
    val verifiedProducts = remember(selectedVehicleId, compatibility, products) {
        if (selectedVehicleId == null) emptyList()
        else {
            val ids = compatibility
                .filter { it.vehicleId == selectedVehicleId && it.verified }
                .map { it.productId }
                .toSet()
            products.filter { it.id in ids && !it.archived }
        }
    }
    val inStockIds = remember(variants) {
        variants.filter { it.active && it.stock > 0L }.map { it.productId }.toSet()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(strings.vehicleSearchTitle, style = MaterialTheme.typography.headlineMedium, color = DeepNavy)
                Text(strings.vehicleSearchSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (vehicles.isEmpty()) {
            item {
                EmptyStateCard(
                    title = strings.emptyVehiclesTitle,
                    body = strings.emptyVehiclesBody,
                    icon = Icons.Default.DirectionsCar,
                    actionLabel = if (isAdmin) strings.openAdminSetup else null,
                    onAction = if (isAdmin) onOpenAdmin else null
                )
            }
        } else {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.makeLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                            if (selectedMake != null || selectedModel != null || selectedYear != null || selectedVehicleId != null) {
                                TextButton(onClick = {
                                    selectedMake = null
                                    selectedModel = null
                                    selectedYear = null
                                    selectedVehicleId = null
                                }) {
                                    Text(strings.clearFilters)
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(makes, key = { it }) { make ->
                                SelectablePill(
                                    label = make,
                                    selected = selectedMake == make,
                                    onClick = {
                                        selectedMake = if (selectedMake == make) null else make
                                        selectedModel = null
                                        selectedYear = null
                                        selectedVehicleId = null
                                    }
                                )
                            }
                        }
                        if (selectedMake != null && models.isNotEmpty()) {
                            Text(strings.modelLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(models, key = { it }) { model ->
                                    SelectablePill(
                                        label = model,
                                        selected = selectedModel == model,
                                        onClick = {
                                            selectedModel = if (selectedModel == model) null else model
                                            selectedYear = null
                                            selectedVehicleId = null
                                        }
                                    )
                                }
                            }
                        }
                        if (selectedModel != null && years.isNotEmpty()) {
                            Text(strings.yearLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(years, key = { it }) { yr ->
                                    SelectablePill(
                                        label = yr.toString(),
                                        selected = selectedYear == yr,
                                        onClick = {
                                            selectedYear = if (selectedYear == yr) null else yr
                                            selectedVehicleId = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(matchedVehicles, key = { it.id }) { v ->
                val isSelected = selectedVehicleId == v.id
                val verifiedCount = compatibility.count { it.vehicleId == v.id && it.verified }
                Card(
                    onClick = { selectedVehicleId = if (isSelected) null else v.id },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) IndustrialBlue else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(v.displayLabel(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = DeepNavy)
                            val meta = listOfNotNull(v.generation, v.fuelType, v.vehicleCategory).joinToString(" • ")
                            Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(
                            label = "$verifiedCount ${strings.verified}",
                            tone = if (verifiedCount > 0) "success" else "info"
                        )
                    }
                }
            }

            if (selectedVehicleId != null) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Verified, contentDescription = null, tint = SuccessGreen)
                        Text(strings.compatibleVehiclesLabel, style = MaterialTheme.typography.titleLarge, color = DeepNavy)
                    }
                }
                if (verifiedProducts.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = strings.noResults,
                            body = strings.noVerifiedCompatNote
                        )
                    }
                } else {
                    items(verifiedProducts.chunked(2), key = { row -> row.joinToString("_") { it.id } }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { prod ->
                                ProductCard(
                                    product = prod,
                                    currency = activeCurrency,
                                    hasStock = prod.id in inStockIds,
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
    }
}
