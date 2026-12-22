package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Verified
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CurrencyConfig
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.VehicleCompatibility
import com.example.data.model.effectiveUnitPrice
import com.example.data.model.parsedTiers
import com.example.ui.components.ProductCard
import com.example.ui.components.ProductVisual
import com.example.ui.components.SelectablePill
import com.example.ui.components.SpecTableRow
import com.example.ui.components.StatusPill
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
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberSoft

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
    product: Product,
    variants: List<ProductVariant>,
    compatibility: List<VehicleCompatibility>,
    relatedProducts: List<Product>,
    allVariants: List<ProductVariant>,
    activeCurrency: CurrencyConfig?,
    isWholesaleApproved: Boolean,
    isWishlisted: Boolean,
    onBack: () -> Unit,
    onAddToCart: (Product, ProductVariant, Long) -> Unit,
    onToggleWishlist: (Product, Boolean) -> Unit,
    onRequestQuote: (String) -> Unit,
    onSelectRelated: (String) -> Unit
) {
    BackHandler { onBack() }

    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    val uriHandler = LocalUriHandler.current
    val title = if (lang == AppLang.FA) product.nameFa else product.nameEn
    val description = if (lang == AppLang.FA) product.descriptionFa else product.descriptionEn

    val activeVariants = remember(variants) {
        variants.filter { it.active }.ifEmpty {
            listOf(
                ProductVariant(
                    id = "${product.id}_default",
                    productId = product.id,
                    sku = product.sku,
                    mpn = product.mpn,
                    labelFa = localizedUnit(product.primaryUnit, strings),
                    labelEn = product.primaryUnit,
                    unitOfSale = product.primaryUnit,
                    priceIrt = product.basePriceIrt,
                    wholesalePriceIrt = product.basePriceIrt,
                    stock = 0L,
                    moq = product.minOrderQty.coerceAtLeast(1L),
                    active = true
                )
            )
        }
    }

    var selectedVariant by remember(product.id, activeVariants) { mutableStateOf(activeVariants.first()) }
    var quantity by remember(selectedVariant.id) { mutableLongStateOf(selectedVariant.moq.coerceAtLeast(1L)) }

    val unitPriceIrt = selectedVariant.effectiveUnitPrice(quantity, isWholesaleApproved)
    val tiers = remember(selectedVariant) { selectedVariant.parsedTiers() }
    val verifiedCompat = remember(compatibility, product.id) {
        compatibility.filter { it.productId == product.id && it.verified }
    }
    val hasRealVariant = variants.any { it.active }
    val canAdd = hasRealVariant && selectedVariant.stock >= quantity

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(product.sku, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.back)
                    }
                },
                actions = {
                    IconButton(onClick = { onToggleWishlist(product, isWishlisted) }) {
                        Icon(
                            imageVector = if (isWishlisted) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isWishlisted) strings.savedInWishlist else strings.saveToWishlist,
                            tint = if (isWishlisted) ErrorRed else MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { onRequestQuote("$title (SKU: ${selectedVariant.sku}, MPN: ${selectedVariant.mpn ?: product.mpn ?: "-"})") },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("pdp_rfq_button")
                    ) {
                        Icon(Icons.Default.RequestQuote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("RFQ")
                    }
                    Button(
                        onClick = { onAddToCart(product, selectedVariant, quantity) },
                        enabled = canAdd,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = DeepNavy),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pdp_add_to_cart_button")
                    ) {
                        Icon(Icons.Default.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (canAdd) strings.addToCart else strings.outOfStock, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Image Gallery Hero
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    ProductVisual(
                        imageKey = product.imageKey,
                        imageUrl = product.imageUrl,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (product.fusibleLink) {
                        StatusPill(
                            label = strings.fusibleLinkBadge,
                            tone = "warning",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                        )
                    }
                }
            }

            // Title, SKU, MPN, Manufacturer & Price
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = product.manufacturerName,
                            style = MaterialTheme.typography.labelLarge,
                            color = IndustrialBlue
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = DeepNavy
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("${strings.skuLabel}: ${selectedVariant.sku}", tone = "info")
                            (selectedVariant.mpn ?: product.mpn)?.takeIf { it.isNotBlank() }?.let {
                                StatusPill("${strings.mpnLabel}: $it", tone = "info")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = formatMoney(unitPriceIrt, activeCurrency, lang),
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = DeepNavy
                                )
                                Text(
                                    text = "/ ${localizedUnit(selectedVariant.unitOfSale, strings)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (activeCurrency != null && activeCurrency.code != "IRT") {
                                    Text(
                                        text = "Base: ${formatMoney(unitPriceIrt, null, lang)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            StatusPill(
                                label = if (selectedVariant.stock > 0) "${strings.inStock}: ${formatNumber(selectedVariant.stock, lang)}" else strings.outOfStock,
                                tone = if (selectedVariant.stock > 0) "success" else "error"
                            )
                        }
                        if (!description.isNullOrBlank()) {
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            // Fusible Link Technical Notice
            if (product.fusibleLink) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = WarningAmberSoft),
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = WarningAmber)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(strings.fusibleLinkNoticeTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = DeepNavy)
                                Text(strings.fusibleLinkNoticeBody, style = MaterialTheme.typography.bodySmall, color = DeepNavy)
                            }
                        }
                    }
                }
            }

            // Variant & Quantity Selector
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.variantsLabel, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(activeVariants, key = { it.id }) { variant ->
                                val label = if (lang == AppLang.FA) variant.labelFa else variant.labelEn
                                SelectablePill(
                                    label = "$label (${localizedUnit(variant.unitOfSale, strings)})",
                                    selected = selectedVariant.id == variant.id,
                                    onClick = { selectedVariant = variant }
                                )
                            }
                        }
                        selectedVariant.packaging?.takeIf { it.isNotBlank() }?.let { pkg ->
                            Text("${strings.packagingLabel}: $pkg", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(strings.quantityLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                                Text(
                                    text = "${strings.moqLabel}: ${formatNumber(selectedVariant.moq, lang)} ${localizedUnit(selectedVariant.unitOfSale, strings)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IconButton(
                                    onClick = { if (quantity > selectedVariant.moq) quantity-- }
                                ) {
                                    Icon(Icons.Default.Remove, contentDescription = "-")
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = formatNumber(quantity, lang),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { if (selectedVariant.stock == 0L || quantity < selectedVariant.stock) quantity++ }
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "+")
                                }
                            }
                        }
                        if (selectedVariant.wholesalePriceIrt > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(strings.wholesalePriceLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = formatMoney(selectedVariant.wholesalePriceIrt, activeCurrency, lang),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = SuccessGreen
                                )
                            }
                        }
                        if (tiers.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                            Text(strings.tieredPricingLabel, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                            tiers.forEachIndexed { idx, tier ->
                                val range = if (tier.maxQty != null) "${tier.minQty}–${tier.maxQty}" else "${tier.minQty}+"
                                SpecTableRow(
                                    label = "$range ${localizedUnit(selectedVariant.unitOfSale, strings)}",
                                    value = formatMoney(tier.unitPriceIrt, activeCurrency, lang),
                                    isOdd = idx % 2 == 1
                                )
                            }
                        }
                    }
                }
            }

            // Technical Specifications Table
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.techSpecsLabel, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        val coreRows = listOfNotNull(
                            product.wireGaugeMm2?.takeIf { it.isNotBlank() }?.let { strings.gaugeMm2Label to "$it mm²" },
                            product.awg?.takeIf { it.isNotBlank() }?.let { strings.awgLabel to it },
                            product.conductorMaterial?.takeIf { it.isNotBlank() }?.let { strings.materialLabel to it },
                            product.voltageRating?.takeIf { it.isNotBlank() }?.let { strings.voltageLabel to it },
                            product.temperatureRange?.takeIf { it.isNotBlank() }?.let { strings.tempRangeLabel to it },
                            product.color?.takeIf { it.isNotBlank() }?.let { strings.colorLabel to it },
                            strings.unitOfSaleLabel to localizedUnit(selectedVariant.unitOfSale, strings),
                            strings.skuLabel to selectedVariant.sku
                        ) + product.specs.entries.map { it.key to it.value }

                        coreRows.forEachIndexed { idx, (k, v) ->
                            SpecTableRow(label = k, value = v, isOdd = idx % 2 == 1)
                        }

                        if (!product.datasheetUrl.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { runCatching { uriHandler.openUri(product.datasheetUrl) } },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.openDatasheet)
                            }
                        }
                    }
                }
            }

            // Verified Vehicle Compatibility
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = IndustrialBlue)
                            Text(strings.compatibleVehiclesLabel, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                        }
                        if (verifiedCompat.isEmpty()) {
                            Text(
                                text = strings.noVerifiedCompatNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            verifiedCompat.forEach { compat ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(compat.vehicleLabel, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                                            compat.position?.takeIf { it.isNotBlank() }?.let {
                                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Icon(Icons.Default.Verified, contentDescription = strings.verified, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Related Products
            if (relatedProducts.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.relatedProductsLabel,
                            style = MaterialTheme.typography.titleLarge,
                            color = DeepNavy,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(relatedProducts, key = { it.id }) { rp ->
                                val hasStock = allVariants.any { it.productId == rp.id && it.active && it.stock > 0L }
                                ProductCard(
                                    product = rp,
                                    currency = activeCurrency,
                                    hasStock = hasStock,
                                    onClick = { onSelectRelated(rp.id) },
                                    modifier = Modifier.width(210.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
