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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.data.model.Category
import com.example.data.model.Manufacturer
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.ui.AppViewModel
import com.example.ui.components.SelectablePill
import com.example.ui.components.StatusPill
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun AdminProductsTab(
    viewModel: AppViewModel,
    products: List<Product>,
    variants: List<ProductVariant>,
    categories: List<Category>,
    manufacturers: List<Manufacturer>
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var showProductDialog by remember { mutableStateOf(false) }
    var variantTargetProduct by remember { mutableStateOf<Product?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Button(
                onClick = {
                    editingProduct = Product(
                        categoryId = categories.firstOrNull()?.id.orEmpty(),
                        manufacturerId = manufacturers.firstOrNull()?.id.orEmpty(),
                        manufacturerName = manufacturers.firstOrNull()?.name.orEmpty()
                    )
                    showProductDialog = true
                },
                colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text(" ${strings.add} Product")
            }
        }
        items(products, key = { it.id }) { prod ->
            val pVars = variants.filter { it.productId == prod.id }
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${prod.nameEn} / ${prod.nameFa}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                            Text("SKU: ${prod.sku} • ${prod.manufacturerName} • ${pVars.size} variants", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row {
                            IconButton(onClick = { editingProduct = prod; showProductDialog = true }) {
                                Icon(Icons.Default.Edit, contentDescription = strings.edit, tint = IndustrialBlue)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    viewModel.catalogRepo.deleteProduct(prod.id)
                                        .onSuccess { viewModel.notify("Deleted ${prod.sku}") }
                                        .onFailure { viewModel.notify(it.message ?: "Error") }
                                }
                            }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = ErrorRed)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (prod.fusibleLink) StatusPill("Fusible Link", "warning")
                        if (prod.featured) StatusPill("Featured", "cyan")
                        if (prod.archived) StatusPill("Archived", "error")
                    }
                    OutlinedButton(onClick = { variantTargetProduct = prod }) {
                        Text("${strings.add} / Manage Variant (${pVars.size})")
                    }
                }
            }
        }
    }

    if (showProductDialog && editingProduct != null) {
        ProductEditorDialog(
            initial = editingProduct!!,
            categories = categories,
            manufacturers = manufacturers,
            onDismiss = { showProductDialog = false },
            onSave = { updated ->
                scope.launch {
                    viewModel.catalogRepo.saveProduct(updated)
                        .onSuccess { viewModel.notify("Product saved"); showProductDialog = false }
                        .onFailure { viewModel.notify(it.message ?: "Error") }
                }
            }
        )
    }

    if (variantTargetProduct != null) {
        VariantEditorDialog(
            product = variantTargetProduct!!,
            onDismiss = { variantTargetProduct = null },
            onSave = { v ->
                scope.launch {
                    viewModel.catalogRepo.saveVariant(v)
                        .onSuccess { viewModel.notify("Variant saved"); variantTargetProduct = null }
                        .onFailure { viewModel.notify(it.message ?: "Error") }
                }
            }
        )
    }
}

@Composable
private fun ProductEditorDialog(
    initial: Product,
    categories: List<Category>,
    manufacturers: List<Manufacturer>,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    val strings = LocalAppStrings.current
    var nameFa by remember { mutableStateOf(initial.nameFa) }
    var nameEn by remember { mutableStateOf(initial.nameEn) }
    var sku by remember { mutableStateOf(initial.sku) }
    var mpn by remember { mutableStateOf(initial.mpn.orEmpty()) }
    var catId by remember { mutableStateOf(initial.categoryId) }
    var mfgId by remember { mutableStateOf(initial.manufacturerId) }
    var mfgName by remember { mutableStateOf(initial.manufacturerName) }
    var basePrice by remember { mutableStateOf(if (initial.basePriceIrt > 0) initial.basePriceIrt.toString() else "") }
    var primaryUnit by remember { mutableStateOf(initial.primaryUnit) }
    var gauge by remember { mutableStateOf(initial.wireGaugeMm2.orEmpty()) }
    var awg by remember { mutableStateOf(initial.awg.orEmpty()) }
    var voltage by remember { mutableStateOf(initial.voltageRating.orEmpty()) }
    var temp by remember { mutableStateOf(initial.temperatureRange.orEmpty()) }
    var color by remember { mutableStateOf(initial.color.orEmpty()) }
    var material by remember { mutableStateOf(initial.conductorMaterial.orEmpty()) }
    var datasheetUrl by remember { mutableStateOf(initial.datasheetUrl.orEmpty()) }
    var imageUrl by remember { mutableStateOf(initial.imageUrl.orEmpty()) }
    var imageKey by remember { mutableStateOf(initial.imageKey ?: "hero") }
    var specsRaw by remember { mutableStateOf(initial.specs.entries.joinToString("\n") { "${it.key}=${it.value}" }) }
    var fusibleLink by remember { mutableStateOf(initial.fusibleLink) }
    var featured by remember { mutableStateOf(initial.featured) }
    var archived by remember { mutableStateOf(initial.archived) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id.isBlank()) "Add Product" else "Edit Product") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = nameFa, onValueChange = { nameFa = it }, label = { Text("Name (FA)*") }, singleLine = true)
                OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Name (EN)*") }, singleLine = true)
                OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("SKU*") }, singleLine = true)
                OutlinedTextField(value = mpn, onValueChange = { mpn = it }, label = { Text("MPN") }, singleLine = true)
                OutlinedTextField(value = basePrice, onValueChange = { basePrice = it }, label = { Text("Base Price (IRT)*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)

                Text("Category*", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories, key = { it.id }) { c ->
                        SelectablePill(
                            label = c.nameEn,
                            selected = catId == c.id,
                            onClick = { catId = c.id; if (c.fusibleLinkCategory) fusibleLink = true }
                        )
                    }
                }
                Text("Manufacturer*", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(manufacturers, key = { it.id }) { m ->
                        SelectablePill(
                            label = m.name,
                            selected = mfgId == m.id,
                            onClick = { mfgId = m.id; mfgName = m.name }
                        )
                    }
                }
                OutlinedTextField(value = mfgName, onValueChange = { mfgName = it }, label = { Text("Manufacturer Name*") }, singleLine = true)

                Text("Primary Unit", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("METER", "PIECE", "SET", "ROLL", "SPOOL")) { u ->
                        SelectablePill(label = u, selected = primaryUnit == u, onClick = { primaryUnit = u })
                    }
                }

                Text("Built-in Visual Key", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("hero", "fuse", "harness", "battery")) { k ->
                        SelectablePill(label = k, selected = imageKey == k, onClick = { imageKey = k })
                    }
                }

                OutlinedTextField(value = gauge, onValueChange = { gauge = it }, label = { Text("Cross-section mm²") }, singleLine = true)
                OutlinedTextField(value = awg, onValueChange = { awg = it }, label = { Text("AWG") }, singleLine = true)
                OutlinedTextField(value = voltage, onValueChange = { voltage = it }, label = { Text("Rated Voltage") }, singleLine = true)
                OutlinedTextField(value = temp, onValueChange = { temp = it }, label = { Text("Temp Range") }, singleLine = true)
                OutlinedTextField(value = color, onValueChange = { color = it }, label = { Text("Color") }, singleLine = true)
                OutlinedTextField(value = material, onValueChange = { material = it }, label = { Text("Conductor Material") }, singleLine = true)
                OutlinedTextField(value = datasheetUrl, onValueChange = { datasheetUrl = it }, label = { Text("Datasheet URL") }, singleLine = true)
                OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it }, label = { Text("Image URL (optional)") }, singleLine = true)
                OutlinedTextField(
                    value = specsRaw,
                    onValueChange = { specsRaw = it },
                    label = { Text("Dynamic Specs (key=value per line)") },
                    minLines = 3
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Fusible Link Wire")
                    Switch(checked = fusibleLink, onCheckedChange = { fusibleLink = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Featured")
                    Switch(checked = featured, onCheckedChange = { featured = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Archived")
                    Switch(checked = archived, onCheckedChange = { archived = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val specsMap = specsRaw.lines().mapNotNull { line ->
                        val idx = line.indexOf('=')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }.toMap()
                    onSave(
                        initial.copy(
                            nameFa = nameFa,
                            nameEn = nameEn,
                            sku = sku,
                            mpn = mpn.ifBlank { null },
                            categoryId = catId.ifBlank { "uncategorized" },
                            manufacturerId = mfgId.ifBlank { "unknown" },
                            manufacturerName = mfgName.ifBlank { "Unspecified" },
                            basePriceIrt = basePrice.toDoubleOrNull() ?: 0.0,
                            primaryUnit = primaryUnit,
                            wireGaugeMm2 = gauge.ifBlank { null },
                            awg = awg.ifBlank { null },
                            voltageRating = voltage.ifBlank { null },
                            temperatureRange = temp.ifBlank { null },
                            color = color.ifBlank { null },
                            conductorMaterial = material.ifBlank { null },
                            datasheetUrl = datasheetUrl.ifBlank { null },
                            imageUrl = imageUrl.ifBlank { null },
                            imageKey = imageKey,
                            specs = specsMap,
                            fusibleLink = fusibleLink,
                            featured = featured,
                            archived = archived
                        )
                    )
                },
                enabled = nameFa.isNotBlank() && nameEn.isNotBlank() && sku.isNotBlank()
            ) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}

@Composable
private fun VariantEditorDialog(
    product: Product,
    onDismiss: () -> Unit,
    onSave: (ProductVariant) -> Unit
) {
    val strings = LocalAppStrings.current
    var sku by remember { mutableStateOf("${product.sku}-V1") }
    var labelFa by remember { mutableStateOf("استاندارد") }
    var labelEn by remember { mutableStateOf("Standard") }
    var unit by remember { mutableStateOf(product.primaryUnit) }
    var price by remember { mutableStateOf(if (product.basePriceIrt > 0) product.basePriceIrt.toString() else "10000") }
    var wholesale by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("100") }
    var moq by remember { mutableStateOf("1") }
    var packaging by remember { mutableStateOf("") }
    var tiersRaw by remember { mutableStateOf("1-10=0\n11-100=0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Variant — ${product.sku}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = sku, onValueChange = { sku = it }, label = { Text("Variant SKU*") }, singleLine = true)
                OutlinedTextField(value = labelFa, onValueChange = { labelFa = it }, label = { Text("Label (FA)*") }, singleLine = true)
                OutlinedTextField(value = labelEn, onValueChange = { labelEn = it }, label = { Text("Label (EN)*") }, singleLine = true)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("METER", "PIECE", "SET", "ROLL", "SPOOL")) { u ->
                        SelectablePill(label = u, selected = unit == u, onClick = { unit = u })
                    }
                }
                OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Retail Price IRT*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = wholesale, onValueChange = { wholesale = it }, label = { Text("Wholesale Price IRT") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = stock, onValueChange = { stock = it.filter { c -> c.isDigit() } }, label = { Text("Stock*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = moq, onValueChange = { moq = it.filter { c -> c.isDigit() } }, label = { Text("MOQ*") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                OutlinedTextField(value = packaging, onValueChange = { packaging = it }, label = { Text("Packaging") }, singleLine = true)
                OutlinedTextField(
                    value = tiersRaw,
                    onValueChange = { tiersRaw = it },
                    label = { Text("Tiers: min-max=priceIrt (e.g. 11-100=45000)") },
                    minLines = 2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val retail = price.toDoubleOrNull() ?: 0.0
                    val tiers = tiersRaw.lines().mapNotNull { line ->
                        val eq = line.split("=")
                        if (eq.size != 2) return@mapNotNull null
                        val tp = eq[1].trim().toDoubleOrNull() ?: return@mapNotNull null
                        if (tp <= 0.0) return@mapNotNull null
                        val range = eq[0].trim().replace("+", "").split("-")
                        val minQ = range[0].trim().toLongOrNull() ?: return@mapNotNull null
                        val maxQ = range.getOrNull(1)?.trim()?.toLongOrNull()
                        mapOf<String, Any>(
                            "minQty" to minQ,
                            "unitPriceIrt" to tp
                        ) + (if (maxQ != null) mapOf("maxQty" to maxQ) else emptyMap())
                    }
                    onSave(
                        ProductVariant(
                            productId = product.id,
                            sku = sku,
                            mpn = product.mpn,
                            labelFa = labelFa,
                            labelEn = labelEn,
                            unitOfSale = unit,
                            priceIrt = retail,
                            wholesalePriceIrt = wholesale.toDoubleOrNull() ?: retail,
                            stock = stock.toLongOrNull() ?: 0L,
                            moq = (moq.toLongOrNull() ?: 1L).coerceAtLeast(1L),
                            packaging = packaging.ifBlank { null },
                            tiers = tiers,
                            active = true
                        )
                    )
                },
                enabled = sku.isNotBlank() && labelFa.isNotBlank() && labelEn.isNotBlank()
            ) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}

@Composable
fun AdminCategoriesTab(viewModel: AppViewModel, categories: List<Category>) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("+ Category") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            viewModel.catalogRepo.initializeStandardCategories()
                                .onSuccess { viewModel.notify("19 categories initialized") }
                        }
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("Init 19") }
            }
        }
        items(categories, key = { it.id }) { cat ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${cat.sortOrder}. ${cat.nameEn}", style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                        Text(cat.nameFa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (cat.fusibleLinkCategory) StatusPill("Fuse Wire", "warning")
                    IconButton(onClick = {
                        scope.launch { viewModel.catalogRepo.deleteCategory(cat.id) }
                    }) { Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = ErrorRed) }
                }
            }
        }
    }

    if (showDialog) {
        var nameFa by remember { mutableStateOf("") }
        var nameEn by remember { mutableStateOf("") }
        var slug by remember { mutableStateOf("") }
        var isFuse by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Add Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = nameFa, onValueChange = { nameFa = it }, label = { Text("Name (FA)*") })
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Name (EN)*") })
                    OutlinedTextField(value = slug, onValueChange = { slug = it }, label = { Text("Slug*") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Fusible Link Category")
                        Switch(checked = isFuse, onCheckedChange = { isFuse = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.catalogRepo.saveCategory(
                                Category(
                                    nameFa = nameFa,
                                    nameEn = nameEn,
                                    slug = slug,
                                    sortOrder = (categories.size + 1).toLong(),
                                    fusibleLinkCategory = isFuse
                                )
                            ).onSuccess { showDialog = false }
                        }
                    },
                    enabled = nameFa.isNotBlank() && nameEn.isNotBlank() && slug.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AdminManufacturersTab(viewModel: AppViewModel, manufacturers: List<Manufacturer>) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var showDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Button(
                onClick = { showDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("+ Manufacturer") }
        }
        items(manufacturers, key = { it.id }) { mfg ->
            Card(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mfg.name, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                        Text(mfg.country, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (mfg.verified) StatusPill(strings.verified, "success")
                    IconButton(onClick = { scope.launch { viewModel.catalogRepo.deleteManufacturer(mfg.id) } }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = strings.delete, tint = ErrorRed)
                    }
                }
            }
        }
    }

    if (showDialog) {
        var name by remember { mutableStateOf("") }
        var country by remember { mutableStateOf("") }
        var website by remember { mutableStateOf("") }
        var verified by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("Add Manufacturer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name*") })
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Country*") })
                    OutlinedTextField(value = website, onValueChange = { website = it }, label = { Text("Website") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Verified")
                        Switch(checked = verified, onCheckedChange = { verified = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            viewModel.catalogRepo.saveManufacturer(
                                Manufacturer(name = name, country = country, website = website.ifBlank { null }, verified = verified)
                            ).onSuccess { showDialog = false }
                        }
                    },
                    enabled = name.isNotBlank() && country.isNotBlank()
                ) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text(strings.cancel) } }
        )
    }
}
