package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val BOOTSTRAPPED_ADMIN_EMAIL = "veisi.mohammad@gmail.com"

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val displayName: String = "",
    val phone: String? = null,
    val companyName: String? = null,
    val taxId: String? = null,
    val accountType: String = "RETAIL",
    val wholesaleStatus: String = "NONE",
    val role: String = "CUSTOMER",
    val discountPercent: Double = 0.0,
    val preferredLang: String = "FA",
    val preferredCurrency: String = "IRT",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Category(
    @DocumentId val id: String = "",
    val nameFa: String = "",
    val nameEn: String = "",
    val slug: String = "",
    val descriptionFa: String? = null,
    val descriptionEn: String? = null,
    val parentId: String? = null,
    val sortOrder: Long = 0L,
    val fusibleLinkCategory: Boolean = false,
    val imageKey: String? = null,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Manufacturer(
    @DocumentId val id: String = "",
    val name: String = "",
    val country: String = "",
    val website: String? = null,
    val descriptionFa: String? = null,
    val descriptionEn: String? = null,
    val logoUrl: String? = null,
    val verified: Boolean = false,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val nameFa: String = "",
    val nameEn: String = "",
    val sku: String = "",
    val mpn: String? = null,
    val categoryId: String = "",
    val manufacturerId: String = "",
    val manufacturerName: String = "",
    val descriptionFa: String? = null,
    val descriptionEn: String? = null,
    val imageKey: String? = null,
    val imageUrl: String? = null,
    val datasheetUrl: String? = null,
    val fusibleLink: Boolean = false,
    val featured: Boolean = false,
    val archived: Boolean = false,
    val basePriceIrt: Double = 0.0,
    val minOrderQty: Long = 1L,
    val primaryUnit: String = "METER",
    val wireGaugeMm2: String? = null,
    val awg: String? = null,
    val voltageRating: String? = null,
    val temperatureRange: String? = null,
    val color: String? = null,
    val conductorMaterial: String? = null,
    val specs: Map<String, String> = emptyMap(),
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProductVariant(
    @DocumentId val id: String = "",
    val productId: String = "",
    val sku: String = "",
    val mpn: String? = null,
    val labelFa: String = "",
    val labelEn: String = "",
    val unitOfSale: String = "METER",
    val priceIrt: Double = 0.0,
    val wholesalePriceIrt: Double = 0.0,
    val stock: Long = 0L,
    val moq: Long = 1L,
    val packaging: String? = null,
    val tiers: List<Map<String, Any>> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class PriceTier(
    val minQty: Long,
    val maxQty: Long?, // null = unlimited
    val unitPriceIrt: Double
)

fun ProductVariant.parsedTiers(): List<PriceTier> = tiers.mapNotNull { raw ->
    val minQty = (raw["minQty"] as? Number)?.toLong() ?: return@mapNotNull null
    val maxQty = (raw["maxQty"] as? Number)?.toLong()
    val price = (raw["unitPriceIrt"] as? Number)?.toDouble() ?: return@mapNotNull null
    PriceTier(minQty = minQty, maxQty = maxQty, unitPriceIrt = price)
}.sortedBy { it.minQty }

fun ProductVariant.effectiveUnitPrice(quantity: Long, isWholesaleApproved: Boolean): Double {
    val tierPrice = parsedTiers()
        .lastOrNull { quantity >= it.minQty && (it.maxQty == null || quantity <= it.maxQty) }
        ?.unitPriceIrt
    if (tierPrice != null && tierPrice >= 0.0) return tierPrice
    return if (isWholesaleApproved && wholesalePriceIrt > 0.0) wholesalePriceIrt else priceIrt
}

@Keep
@IgnoreExtraProperties
data class Vehicle(
    @DocumentId val id: String = "",
    val make: String = "",
    val model: String = "",
    val year: Long = 2024L,
    val generation: String? = null,
    val engine: String? = null,
    val fuelType: String? = null,
    val displacement: String? = null,
    val vehicleCategory: String = "Passenger",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun displayLabel(): String = buildString {
        append("$make $model ($year)")
        if (!engine.isNullOrBlank()) append(" • $engine")
        if (!displacement.isNullOrBlank()) append(" $displacement")
    }
}

@Keep
@IgnoreExtraProperties
data class VehicleCompatibility(
    @DocumentId val id: String = "",
    val productId: String = "",
    val productSku: String = "",
    val vehicleId: String = "",
    val vehicleLabel: String = "",
    val position: String? = null,
    val notesFa: String? = null,
    val notesEn: String? = null,
    val verified: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CartItem(
    @DocumentId val id: String = "",
    val variantId: String = "",
    val productId: String = "",
    val productNameFa: String = "",
    val productNameEn: String = "",
    val sku: String = "",
    val mpn: String? = null,
    val unitOfSale: String = "METER",
    val quantity: Long = 1L,
    val unitPriceIrt: Double = 0.0,
    val moq: Long = 1L,
    val imageKey: String? = null,
    val imageUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CustomerAddress(
    @DocumentId val id: String = "",
    val label: String = "",
    val recipientName: String = "",
    val phone: String = "",
    val country: String = "",
    val province: String = "",
    val city: String = "",
    val postalCode: String? = null,
    val streetAddress: String = "",
    val defaultAddr: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WishlistItem(
    @DocumentId val id: String = "",
    val productId: String = "",
    val productNameFa: String = "",
    val productNameEn: String = "",
    val sku: String = "",
    val imageKey: String? = null,
    val imageUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

/** The 10 canonical order tracking statuses required by the storefront and admin panel. */
val ALL_ORDER_STATUSES: List<String> = listOf(
    "PENDING_PAYMENT",
    "PAID",
    "PROCESSING",
    "READY_TO_SHIP",
    "SHIPPED",
    "DELIVERED",
    "CANCELLED",
    "PAYMENT_FAILED",
    "REFUND_PENDING",
    "REFUNDED"
)

@Keep
@IgnoreExtraProperties
data class OrderRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderNumber: String = "",
    val status: String = "PENDING_PAYMENT",
    val paymentStatus: String = "UNPAID_AWAITING_GATEWAY",
    val currencyCode: String = "IRT",
    val subtotalIrt: Double = 0.0,
    val taxIrt: Double = 0.0,
    val shippingIrt: Double = 0.0,
    val totalIrt: Double = 0.0,
    val shippingAddress: String = "",
    val shippingProvince: String? = null,
    val shippingCity: String? = null,
    val shippingPostalCode: String? = null,
    val recipientName: String? = null,
    val recipientPhone: String? = null,
    val shippingCompany: String? = null,
    val customerNotes: String? = null,
    val adminNotes: String? = null,
    val trackingNumber: String? = null,
    val stockDeducted: Boolean = false,
    val paymentId: String? = null,
    val paymentProviderKey: String? = null,
    val paymentCurrencyUnit: String? = null,
    val items: List<Map<String, Any>> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OrderStatusHistory(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val userId: String = "",
    val actorUid: String = "",
    val previousStatus: String? = null,
    val newStatus: String = "PENDING_PAYMENT",
    val shippingCompany: String? = null,
    val trackingNumber: String? = null,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QuotationRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val quoteNumber: String = "",
    val companyName: String? = null,
    val contactName: String = "",
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val productSummary: String = "",
    val requestedQty: Long = 1L,
    val customLengthNote: String? = null,
    val status: String = "SUBMITTED",
    val quotedTotalIrt: Double? = null,
    val adminNotes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CurrencyConfig(
    @DocumentId val id: String = "",
    val code: String = "IRT",
    val nameFa: String = "تومان ایران",
    val nameEn: String = "Iranian Toman",
    val symbol: String = "IRT",
    val irtPerUnit: Double = 1.0,
    val decimals: Long = 0L,
    val roundingStep: Double = 1.0,
    val visible: Boolean = true,
    val baseCurrency: Boolean = true,
    @ServerTimestamp val rateUpdatedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WebsiteSettings(
    @DocumentId val id: String = "",
    val storeNameFa: String = "فروشگاه تخصصی سیم و کابل خودرو",
    val storeNameEn: String = "Automotive Wire & Cable Supply",
    val taglineFa: String? = "تأمین بین‌المللی سیم، کابل، دسته سیم، سیم فیوز و کانکتور خودرو",
    val taglineEn: String? = "International automotive electrical wire & harness supply",
    val logoVariant: String = "HORIZONTAL",
    val customLogoUrl: String? = null,
    val defaultLanguage: String = "FA",
    val taxPercent: Double = 0.0,
    val flatShippingIrt: Double = 0.0,
    val freeShippingThresholdIrt: Double = 0.0,
    val businessCountry: String? = null,
    val paymentProviderEnabled: Boolean = false,
    val paymentProviderName: String? = null,
    val supportEmail: String? = null,
    val supportPhone: String? = null,
    val heroHeadlineFa: String? = null,
    val heroHeadlineEn: String? = null,
    val heroSubtitleFa: String? = null,
    val heroSubtitleEn: String? = null,
    val aboutFa: String? = null,
    val aboutEn: String? = null,
    val shippingPolicyFa: String? = null,
    val shippingPolicyEn: String? = null,
    val privacyPolicyFa: String? = null,
    val privacyPolicyEn: String? = null,
    val termsFa: String? = null,
    val termsEn: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String? = null,
    val action: String = "",
    val entityType: String = "",
    val entityId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class StandardCategoryTemplate(
    val id: String,
    val slug: String,
    val nameFa: String,
    val nameEn: String,
    val sortOrder: Long,
    val fusibleLinkCategory: Boolean = false,
    val imageKey: String? = null
)

/** The 19 standard automotive electrical categories explicitly specified in the requirements. */
val STANDARD_CATEGORIES: List<StandardCategoryTemplate> = listOf(
    StandardCategoryTemplate("cat_electrical_wires", "automotive-electrical-wires", "سیم‌های برق خودرو", "Automotive Electrical Wires", 1, imageKey = "hero"),
    StandardCategoryTemplate("cat_power_cables", "automotive-power-cables", "کابل‌های قدرت خودرو", "Automotive Power Cables", 2, imageKey = "battery"),
    StandardCategoryTemplate("cat_battery_cables", "battery-cables", "کابل‌های باتری", "Battery Cables", 3, imageKey = "battery"),
    StandardCategoryTemplate("cat_starter_alternator", "starter-alternator-cables", "کابل‌های استارت و دینام", "Starter and Alternator Cables", 4, imageKey = "battery"),
    StandardCategoryTemplate("cat_ground_wires", "ground-earthing-wires", "سیم‌های اتصال بدنه و ارت", "Ground and Earthing Wires", 5, imageKey = "battery"),
    StandardCategoryTemplate("cat_fuse_wire", "automotive-fusible-link-wires", "سیم فیوز خودرو (Fusible Link)", "Automotive Fusible Link Wires / Fuse Wires", 6, fusibleLinkCategory = true, imageKey = "fuse"),
    StandardCategoryTemplate("cat_wiring_harnesses", "automotive-wiring-harnesses", "دسته سیم خودرو", "Automotive Wiring Harnesses", 7, imageKey = "harness"),
    StandardCategoryTemplate("cat_engine_harnesses", "engine-wiring-harnesses", "دسته سیم موتور", "Engine Wiring Harnesses", 8, imageKey = "harness"),
    StandardCategoryTemplate("cat_dashboard_harnesses", "dashboard-wiring-harnesses", "دسته سیم داشبورد", "Dashboard Wiring Harnesses", 9, imageKey = "harness"),
    StandardCategoryTemplate("cat_body_harnesses", "body-wiring-harnesses", "دسته سیم بدنه", "Body Wiring Harnesses", 10, imageKey = "harness"),
    StandardCategoryTemplate("cat_door_harnesses", "door-wiring-harnesses", "دسته سیم درب", "Door Wiring Harnesses", 11, imageKey = "harness"),
    StandardCategoryTemplate("cat_lighting_harnesses", "lighting-wiring-harnesses", "دسته سیم روشنایی", "Lighting Wiring Harnesses", 12, imageKey = "harness"),
    StandardCategoryTemplate("cat_heavy_vehicle", "heavy-vehicle-wiring", "سیم‌کشی خودروهای سنگین", "Heavy Vehicle Wiring", 13, imageKey = "battery"),
    StandardCategoryTemplate("cat_commercial_cables", "commercial-vehicle-cables", "کابل‌های خودروهای تجاری", "Commercial Vehicle Cables", 14, imageKey = "battery"),
    StandardCategoryTemplate("cat_ev_hybrid", "ev-hybrid-wiring", "سیم‌کشی خودروهای برقی و هیبریدی", "Electric Vehicle and Hybrid Wiring", 15, imageKey = "hero"),
    StandardCategoryTemplate("cat_connectors", "automotive-connectors", "کانکتورهای خودرو", "Automotive Connectors", 16, imageKey = "harness"),
    StandardCategoryTemplate("cat_terminals", "electrical-terminals", "ترمینال‌ها و سرسیم‌های برقی", "Electrical Terminals", 17, imageKey = "battery"),
    StandardCategoryTemplate("cat_protection_tubes", "cable-protection-corrugated-tubes", "محافظ کابل و لوله خرطومی", "Cable Protection and Corrugated Tubes", 18, imageKey = "harness"),
    StandardCategoryTemplate("cat_accessories", "electrical-installation-accessories", "لوازم نصب و تجهیزات برق خودرو", "Electrical Installation Accessories", 19, imageKey = "fuse")
)
