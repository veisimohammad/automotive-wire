package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Category
import com.example.data.model.CurrencyConfig
import com.example.data.model.Manufacturer
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.STANDARD_CATEGORIES
import com.example.data.model.WebsiteSettings
import com.example.ui.components.BrandLogo
import com.example.ui.components.BrandLogoVariant
import com.example.ui.components.CategoryTile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LanguageTogglePill
import com.example.ui.components.ProductCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.StoreSearchBar
import com.example.ui.i18n.AppLang
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.LocalAppLang
import com.example.ui.theme.LocalAppStrings
import com.example.ui.theme.WarningAmber

@Composable
fun HomeScreen(
    settings: WebsiteSettings,
    categories: List<Category>,
    manufacturers: List<Manufacturer>,
    products: List<Product>,
    variants: List<ProductVariant>,
    currencies: List<CurrencyConfig>,
    activeCurrency: CurrencyConfig?,
    isAdmin: Boolean,
    onSelectLanguage: (AppLang) -> Unit,
    onSelectCurrency: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onBrowseCatalog: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onSelectManufacturer: (String) -> Unit,
    onSelectProduct: (String) -> Unit,
    onOpenRfq: () -> Unit,
    onOpenWholesale: () -> Unit,
    onOpenAdmin: () -> Unit,
    onOpenInfoPage: (String) -> Unit
) {
    val lang = LocalAppLang.current
    val strings = LocalAppStrings.current
    var searchText by remember { mutableStateOf("") }
    var currencyMenuExpanded by remember { mutableStateOf(false) }

    val storeName = if (lang == AppLang.FA) settings.storeNameFa.ifBlank { strings.defaultStoreName }
    else settings.storeNameEn.ifBlank { strings.defaultStoreName }
    val heroHeadline = if (lang == AppLang.FA) settings.heroHeadlineFa?.ifBlank { null } ?: strings.heroDefaultHeadline
    else settings.heroHeadlineEn?.ifBlank { null } ?: strings.heroDefaultHeadline
    val heroSubtitle = if (lang == AppLang.FA) settings.heroSubtitleFa?.ifBlank { null } ?: strings.heroDefaultSubtitle
    else settings.heroSubtitleEn?.ifBlank { null } ?: strings.heroDefaultSubtitle

    val featuredProducts = remember(products) {
        val visible = products.filter { !it.archived }
        visible.filter { it.featured }.ifEmpty { visible }.take(8)
    }
    val inStockProductIds = remember(variants) {
        variants.filter { it.active && it.stock > 0L }.map { it.productId }.toSet()
    }
    val displayCategories = remember(categories) {
        if (categories.isNotEmpty()) categories.filter { it.active }
        else STANDARD_CATEGORIES.map {
            Category(
                id = it.id,
                nameFa = it.nameFa,
                nameEn = it.nameEn,
                slug = it.slug,
                sortOrder = it.sortOrder,
                fusibleLinkCategory = it.fusibleLinkCategory,
                imageKey = it.imageKey,
                active = true
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 1. Header with configurable logo, currency & language switcher
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DeepNavy)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BrandLogo(
                        storeName = storeName,
                        variant = BrandLogoVariant.fromString(settings.logoVariant),
                        darkBackground = true,
                        customLogoUrl = settings.customLogoUrl,
                        symbolSize = 36.dp,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Surface(
                                onClick = { currencyMenuExpanded = true },
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("currency_switcher_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CurrencyExchange,
                                        contentDescription = strings.currencyLabel,
                                        tint = ElectricCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = activeCurrency?.code ?: "IRT",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = currencyMenuExpanded,
                                onDismissRequest = { currencyMenuExpanded = false }
                            ) {
                                val visibleCurrencies = currencies.filter { it.visible }
                                if (visibleCurrencies.isEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text("IRT (Base)") },
                                        onClick = {
                                            onSelectCurrency("IRT")
                                            currencyMenuExpanded = false
                                        }
                                    )
                                } else {
                                    visibleCurrencies.forEach { cur ->
                                        DropdownMenuItem(
                                            text = {
                                                Text("${cur.code} — ${if (lang == AppLang.FA) cur.nameFa else cur.nameEn}")
                                            },
                                            onClick = {
                                                onSelectCurrency(cur.code)
                                                currencyMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        LanguageTogglePill(
                            currentLang = lang,
                            onToggle = onSelectLanguage,
                            darkBackground = true
                        )
                    }
                }

                // 2. Search Bar with SKU & MPN priority
                StoreSearchBar(
                    query = searchText,
                    onQueryChange = { searchText = it },
                    onFilterClick = { onSearchSubmit(searchText) }
                )
                if (searchText.isNotBlank()) {
                    TextButton(
                        onClick = { onSearchSubmit(searchText) },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(strings.browseCatalog, color = ElectricCyan)
                    }
                }
            }
        }

        // 3. Hero Section
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = DeepNavy),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(256.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_automotive_wire_1797941904868),
                        contentDescription = heroHeadline,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        DeepNavy.copy(alpha = 0.55f),
                                        DeepNavy.copy(alpha = 0.90f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(label = strings.heroEyebrow, tone = "cyan")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = heroHeadline,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = heroSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.86f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onBrowseCatalog,
                                    shape = MaterialTheme.shapes.medium,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = DeepNavy
                                    ),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("hero_browse_catalog_button")
                                ) {
                                    Text(strings.browseCatalog, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onOpenRfq,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("hero_rfq_button")
                                ) {
                                    Text(strings.requestQuote)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Dedicated Fuse Wire Spotlight Card
        item {
            Card(
                onClick = {
                    val fuseCat = displayCategories.firstOrNull { it.fusibleLinkCategory }
                    if (fuseCat != null) onSelectCategory(fuseCat.id) else onBrowseCatalog()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("fuse_wire_spotlight_card"),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_cat_fuse_wire_1797941906273),
                        contentDescription = strings.fusibleLinkBadge,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = strings.fusibleLinkBadge,
                                style = MaterialTheme.typography.titleMedium,
                                color = DeepNavy
                            )
                        }
                        Text(
                            text = strings.fusibleLinkNoticeBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 5. Categories Horizontal Showcase (all 19 standard categories)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = strings.categoriesTitle,
                    actionText = strings.viewAll,
                    onActionClick = onBrowseCatalog,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(displayCategories, key = { it.id }) { cat ->
                        CategoryTile(
                            category = cat,
                            onClick = { onSelectCategory(cat.id) },
                            modifier = Modifier.width(164.dp)
                        )
                    }
                }
            }
        }

        // 6. Featured Products (or honest empty state)
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionHeader(
                    title = strings.featuredProductsTitle,
                    actionText = if (featuredProducts.isNotEmpty()) strings.viewAll else null,
                    onActionClick = if (featuredProducts.isNotEmpty()) onBrowseCatalog else null
                )
                if (featuredProducts.isEmpty()) {
                    EmptyStateCard(
                        title = strings.emptyCatalogTitle,
                        body = strings.emptyCatalogBody,
                        actionLabel = if (isAdmin) strings.openAdminSetup else null,
                        onAction = if (isAdmin) onOpenAdmin else null
                    )
                } else {
                    featuredProducts.chunked(2).forEach { pair ->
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

        // 7. Verified Manufacturers (shown only when real records exist)
        if (manufacturers.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = strings.manufacturersTitle,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(manufacturers.filter { it.active }, key = { it.id }) { mfg ->
                            Surface(
                                onClick = { onSelectManufacturer(mfg.id) },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Factory,
                                        contentDescription = null,
                                        tint = IndustrialBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(mfg.name, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                                        Text(mfg.country, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 8. Wholesale & RFQ Banners
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = IndustrialBlue.copy(alpha = 0.12f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.BusinessCenter, contentDescription = null, tint = IndustrialBlue)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(strings.wholesaleBannerTitle, style = MaterialTheme.typography.titleMedium, color = DeepNavy)
                            Text(strings.wholesaleBannerBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(
                                onClick = onOpenWholesale,
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(strings.applyWholesale, color = IndustrialBlue, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = DeepNavy)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.RequestQuote,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(32.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(strings.rfqBannerTitle, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(strings.rfqBannerBody, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                            Button(
                                onClick = onOpenRfq,
                                shape = MaterialTheme.shapes.medium,
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DeepNavy),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(strings.requestQuote, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // 9. Engineering Standards & Quality Transparency
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(title = strings.qualityTitle)
                strings.qualityItems.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { (title, desc) ->
                            Card(
                                modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.VerifiedUser,
                                        contentDescription = null,
                                        tint = IndustrialBlue,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(title, style = MaterialTheme.typography.titleSmall, color = DeepNavy)
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 10. Footer
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BrandLogo(
                        storeName = storeName,
                        tagline = if (lang == AppLang.FA) settings.taglineFa else settings.taglineEn,
                        variant = BrandLogoVariant.fromString(settings.logoVariant),
                        customLogoUrl = settings.customLogoUrl,
                        symbolSize = 32.dp
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FooterLink(strings.aboutUs) { onOpenInfoPage("about") }
                            FooterLink(strings.contactUs) { onOpenInfoPage("contact") }
                            FooterLink(strings.faq) { onOpenInfoPage("faq") }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            FooterLink(strings.datasheets) { onOpenInfoPage("datasheets") }
                            FooterLink(strings.shippingReturns) { onOpenInfoPage("shipping") }
                            FooterLink(strings.privacyPolicy) { onOpenInfoPage("privacy") }
                            FooterLink(strings.termsConditions) { onOpenInfoPage("terms") }
                        }
                    }
                    Text(
                        text = strings.currencyDisplayDisclaimer,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FooterLink(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = IndustrialBlue
        )
    }
}
