package com.example.data

import com.example.data.model.AuditLog
import com.example.data.model.Category
import com.example.data.model.CurrencyConfig
import com.example.data.model.Manufacturer
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.STANDARD_CATEGORIES
import com.example.data.model.Vehicle
import com.example.data.model.VehicleCompatibility
import com.example.data.model.WebsiteSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CatalogRepository(private val db: FirebaseFirestore) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

    private fun sanitizeId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100).ifBlank { UUID.randomUUID().toString() }

    private fun <T> Flow<T>.logAndRethrow(path: String, op: OperationType): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exc = firestoreError ?: (error as? Exception)
            if (exc != null && auth.currentUser != null) {
                handleFirestoreError(exc, op, path)
            }
            throw error
        }

    // ---- Realtime Streams ----
    fun observeCategories(): Flow<List<Category>> =
        db.collection("categories").snapshots()
            .map { snap ->
                snap.toObjects(Category::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sortOrder }
            }
            .logAndRethrow("categories", OperationType.LIST)

    fun observeManufacturers(): Flow<List<Manufacturer>> =
        db.collection("manufacturers").snapshots()
            .map { snap ->
                snap.toObjects(Manufacturer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.name.lowercase() }
            }
            .logAndRethrow("manufacturers", OperationType.LIST)

    fun observeProducts(): Flow<List<Product>> =
        db.collection("products").snapshots()
            .map { snap ->
                snap.toObjects(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.featured }
            }
            .logAndRethrow("products", OperationType.LIST)

    fun observeVariants(): Flow<List<ProductVariant>> =
        db.collection("product_variants").snapshots()
            .map { snap ->
                snap.toObjects(ProductVariant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sku }
            }
            .logAndRethrow("product_variants", OperationType.LIST)

    fun observeVehicles(): Flow<List<Vehicle>> =
        db.collection("vehicles").snapshots()
            .map { snap ->
                snap.toObjects(Vehicle::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedWith(compareBy({ it.make }, { it.model }, { -it.year }))
            }
            .logAndRethrow("vehicles", OperationType.LIST)

    fun observeCompatibility(): Flow<List<VehicleCompatibility>> =
        db.collection("vehicle_compatibility").snapshots()
            .map { snap ->
                snap.toObjects(VehicleCompatibility::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .logAndRethrow("vehicle_compatibility", OperationType.LIST)

    fun observeCurrencies(): Flow<List<CurrencyConfig>> =
        db.collection("currencies").snapshots()
            .map { snap ->
                snap.toObjects(CurrencyConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.baseCurrency }
            }
            .logAndRethrow("currencies", OperationType.LIST)

    fun observeSettings(): Flow<WebsiteSettings> =
        db.collection("website_settings").document("global").snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(WebsiteSettings::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: WebsiteSettings(id = "global")
                } else {
                    WebsiteSettings(id = "global")
                }
            }
            .logAndRethrow("website_settings/global", OperationType.GET)

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        db.collection("audit_logs").snapshots()
            .map { snap ->
                snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("audit_logs", OperationType.LIST)

    private suspend fun writeAuditLog(action: String, entityType: String, entityId: String, summary: String) {
        try {
            val uid = auth.currentUser?.uid ?: return
            val docId = "log_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val payload = mapOf(
                "actorUid" to uid,
                "actorEmail" to auth.currentUser?.email,
                "action" to action.take(80),
                "entityType" to entityType.take(80),
                "entityId" to sanitizeId(entityId),
                "summary" to summary.take(500),
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("audit_logs").document(docId).set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "audit_logs")
        }
    }

    // ---- Admin Seeders (Structural skeletons only — no fabricated specs or fake reviews) ----
    suspend fun initializeStandardCategories(): Result<Unit> = runAdminMutation("categories", OperationType.WRITE) {
        val batch = db.batch()
        STANDARD_CATEGORIES.forEach { cat ->
            val ref = db.collection("categories").document(cat.id)
            val data = mapOf(
                "nameFa" to cat.nameFa,
                "nameEn" to cat.nameEn,
                "slug" to cat.slug,
                "sortOrder" to cat.sortOrder,
                "fusibleLinkCategory" to cat.fusibleLinkCategory,
                "imageKey" to cat.imageKey,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            batch.set(ref, data)
        }
        batch.commit().await()
        writeAuditLog("INIT_CATEGORIES", "categories", "standard_19", "Initialized 19 standard categories")
    }

    suspend fun initializeBaseCurrencies(): Result<Unit> = runAdminMutation("currencies", OperationType.WRITE) {
        val batch = db.batch()
        val items = listOf(
            mapOf(
                "code" to "IRT",
                "nameFa" to "تومان ایران",
                "nameEn" to "Iranian Toman",
                "symbol" to "IRT",
                "irtPerUnit" to 1.0,
                "decimals" to 0L,
                "roundingStep" to 1.0,
                "visible" to true,
                "baseCurrency" to true,
                "rateUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            mapOf(
                "code" to "USD",
                "nameFa" to "دلار آمریکا",
                "nameEn" to "US Dollar",
                "symbol" to "$",
                "irtPerUnit" to 60000.0,
                "decimals" to 2L,
                "roundingStep" to 0.01,
                "visible" to true,
                "baseCurrency" to false,
                "rateUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            mapOf(
                "code" to "EUR",
                "nameFa" to "یورو",
                "nameEn" to "Euro",
                "symbol" to "€",
                "irtPerUnit" to 65000.0,
                "decimals" to 2L,
                "roundingStep" to 0.01,
                "visible" to true,
                "baseCurrency" to false,
                "rateUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
        items.forEach { map ->
            val code = map["code"] as String
            batch.set(db.collection("currencies").document(code), map)
        }
        batch.commit().await()
        writeAuditLog("INIT_CURRENCIES", "currencies", "IRT_USD_EUR", "Initialized base currencies (update rates manually)")
    }

    // ---- Admin CRUD ----
    suspend fun saveCategory(category: Category): Result<String> {
        val docId = sanitizeId(category.id.ifBlank { "cat_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("categories/$docId", OperationType.WRITE) {
            val isNew = category.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "nameFa" to category.nameFa.trim().take(160),
                "nameEn" to category.nameEn.trim().take(160),
                "slug" to category.slug.trim().lowercase().take(100),
                "descriptionFa" to category.descriptionFa?.trim()?.take(800)?.ifBlank { null },
                "descriptionEn" to category.descriptionEn?.trim()?.take(800)?.ifBlank { null },
                "parentId" to category.parentId?.trim()?.ifBlank { null },
                "sortOrder" to category.sortOrder.coerceIn(0, 10000),
                "fusibleLinkCategory" to category.fusibleLinkCategory,
                "imageKey" to category.imageKey?.trim()?.ifBlank { null },
                "active" to category.active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("categories").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("categories").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "categories", docId, "Saved category ${category.nameEn}")
            docId
        }
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> =
        runAdminMutation("categories/$categoryId", OperationType.DELETE) {
            db.collection("categories").document(categoryId).delete().await()
            writeAuditLog("DELETE", "categories", categoryId, "Deleted category $categoryId")
        }

    suspend fun saveManufacturer(manufacturer: Manufacturer): Result<String> {
        val docId = sanitizeId(manufacturer.id.ifBlank { "mfg_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("manufacturers/$docId", OperationType.WRITE) {
            val isNew = manufacturer.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "name" to manufacturer.name.trim().take(160),
                "country" to manufacturer.country.trim().take(80),
                "website" to manufacturer.website?.trim()?.take(400)?.ifBlank { null },
                "descriptionFa" to manufacturer.descriptionFa?.trim()?.take(1000)?.ifBlank { null },
                "descriptionEn" to manufacturer.descriptionEn?.trim()?.take(1000)?.ifBlank { null },
                "logoUrl" to manufacturer.logoUrl?.trim()?.take(600)?.ifBlank { null },
                "verified" to manufacturer.verified,
                "active" to manufacturer.active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("manufacturers").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("manufacturers").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "manufacturers", docId, "Saved manufacturer ${manufacturer.name}")
            docId
        }
    }

    suspend fun deleteManufacturer(id: String): Result<Unit> =
        runAdminMutation("manufacturers/$id", OperationType.DELETE) {
            db.collection("manufacturers").document(id).delete().await()
            writeAuditLog("DELETE", "manufacturers", id, "Deleted manufacturer $id")
        }

    suspend fun saveProduct(product: Product): Result<String> {
        val docId = sanitizeId(product.id.ifBlank { "prd_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("products/$docId", OperationType.WRITE) {
            val isNew = product.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "nameFa" to product.nameFa.trim().take(240),
                "nameEn" to product.nameEn.trim().take(240),
                "sku" to product.sku.trim().uppercase().take(80),
                "mpn" to product.mpn?.trim()?.take(80)?.ifBlank { null },
                "categoryId" to product.categoryId.trim(),
                "manufacturerId" to product.manufacturerId.trim(),
                "manufacturerName" to product.manufacturerName.trim().take(160),
                "descriptionFa" to product.descriptionFa?.trim()?.take(3000)?.ifBlank { null },
                "descriptionEn" to product.descriptionEn?.trim()?.take(3000)?.ifBlank { null },
                "imageKey" to product.imageKey?.trim()?.ifBlank { null },
                "imageUrl" to product.imageUrl?.trim()?.take(600)?.ifBlank { null },
                "datasheetUrl" to product.datasheetUrl?.trim()?.take(600)?.ifBlank { null },
                "fusibleLink" to product.fusibleLink,
                "featured" to product.featured,
                "archived" to product.archived,
                "basePriceIrt" to product.basePriceIrt.coerceAtLeast(0.0),
                "minOrderQty" to product.minOrderQty.coerceAtLeast(1L),
                "primaryUnit" to product.primaryUnit,
                "wireGaugeMm2" to product.wireGaugeMm2?.trim()?.take(40)?.ifBlank { null },
                "awg" to product.awg?.trim()?.take(40)?.ifBlank { null },
                "voltageRating" to product.voltageRating?.trim()?.take(60)?.ifBlank { null },
                "temperatureRange" to product.temperatureRange?.trim()?.take(80)?.ifBlank { null },
                "color" to product.color?.trim()?.take(60)?.ifBlank { null },
                "conductorMaterial" to product.conductorMaterial?.trim()?.take(80)?.ifBlank { null },
                "specs" to product.specs.entries.take(40).associate { it.key.trim() to it.value.trim() },
                "tags" to product.tags.take(12).filter { it.isNotBlank() },
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("products").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("products").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "products", docId, "Saved product ${product.sku}")
            docId
        }
    }

    suspend fun deleteProduct(productId: String): Result<Unit> =
        runAdminMutation("products/$productId", OperationType.DELETE) {
            db.collection("products").document(productId).delete().await()
            writeAuditLog("DELETE", "products", productId, "Deleted product $productId")
        }

    suspend fun saveVariant(variant: ProductVariant): Result<String> {
        val docId = sanitizeId(variant.id.ifBlank { "var_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("product_variants/$docId", OperationType.WRITE) {
            val isNew = variant.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "productId" to variant.productId.trim(),
                "sku" to variant.sku.trim().uppercase().take(80),
                "mpn" to variant.mpn?.trim()?.take(80)?.ifBlank { null },
                "labelFa" to variant.labelFa.trim().take(160),
                "labelEn" to variant.labelEn.trim().take(160),
                "unitOfSale" to variant.unitOfSale,
                "priceIrt" to variant.priceIrt.coerceAtLeast(0.0),
                "wholesalePriceIrt" to variant.wholesalePriceIrt.coerceAtLeast(0.0),
                "stock" to variant.stock.coerceAtLeast(0L),
                "moq" to variant.moq.coerceAtLeast(1L),
                "packaging" to variant.packaging?.trim()?.take(160)?.ifBlank { null },
                "tiers" to variant.tiers.take(10),
                "active" to variant.active,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("product_variants").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("product_variants").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "product_variants", docId, "Saved variant ${variant.sku}")
            docId
        }
    }

    suspend fun saveVehicle(vehicle: Vehicle): Result<String> {
        val docId = sanitizeId(vehicle.id.ifBlank { "veh_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("vehicles/$docId", OperationType.WRITE) {
            val isNew = vehicle.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "make" to vehicle.make.trim().take(80),
                "model" to vehicle.model.trim().take(100),
                "year" to vehicle.year.coerceIn(1950, 2035),
                "generation" to vehicle.generation?.trim()?.take(80)?.ifBlank { null },
                "engine" to vehicle.engine?.trim()?.take(120)?.ifBlank { null },
                "fuelType" to vehicle.fuelType?.trim()?.take(60)?.ifBlank { null },
                "displacement" to vehicle.displacement?.trim()?.take(40)?.ifBlank { null },
                "vehicleCategory" to vehicle.vehicleCategory.trim().take(80),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("vehicles").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("vehicles").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "vehicles", docId, "Saved vehicle ${vehicle.displayLabel()}")
            docId
        }
    }

    suspend fun saveCompatibility(compat: VehicleCompatibility): Result<String> {
        val docId = sanitizeId(compat.id.ifBlank { "cmp_${UUID.randomUUID().toString().take(8)}" })
        return runAdminMutationValue("vehicle_compatibility/$docId", OperationType.WRITE) {
            val isNew = compat.id.isBlank()
            val payload = mutableMapOf<String, Any?>(
                "productId" to compat.productId,
                "productSku" to compat.productSku,
                "vehicleId" to compat.vehicleId,
                "vehicleLabel" to compat.vehicleLabel.take(200),
                "position" to compat.position?.trim()?.take(120)?.ifBlank { null },
                "notesFa" to compat.notesFa?.trim()?.take(500)?.ifBlank { null },
                "notesEn" to compat.notesEn?.trim()?.take(500)?.ifBlank { null },
                "verified" to compat.verified,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (isNew) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                db.collection("vehicle_compatibility").document(docId).set(payload.filterValues { it != null }).await()
            } else {
                db.collection("vehicle_compatibility").document(docId).update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
            writeAuditLog(if (isNew) "CREATE" else "UPDATE", "vehicle_compatibility", docId, "Linked ${compat.productSku} <-> ${compat.vehicleLabel}")
            docId
        }
    }

    suspend fun saveCurrency(currency: CurrencyConfig): Result<Unit> {
        val code = sanitizeId(currency.code.uppercase()).take(10)
        return runAdminMutation("currencies/$code", OperationType.WRITE) {
            val payload = mapOf(
                "code" to code,
                "nameFa" to currency.nameFa.trim().take(80),
                "nameEn" to currency.nameEn.trim().take(80),
                "symbol" to currency.symbol.trim().take(12),
                "irtPerUnit" to currency.irtPerUnit.coerceAtLeast(0.0001),
                "decimals" to currency.decimals.coerceIn(0, 4),
                "roundingStep" to currency.roundingStep.coerceAtLeast(0.0),
                "visible" to currency.visible,
                "baseCurrency" to currency.baseCurrency,
                "rateUpdatedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("currencies").document(code).set(payload).await()
            writeAuditLog("UPSERT", "currencies", code, "Updated currency $code rate=${currency.irtPerUnit} IRT")
        }
    }

    suspend fun saveSettings(settings: WebsiteSettings): Result<Unit> =
        runAdminMutation("website_settings/global", OperationType.WRITE) {
            val payload = mapOf(
                "storeNameFa" to settings.storeNameFa.trim().take(120),
                "storeNameEn" to settings.storeNameEn.trim().take(120),
                "taglineFa" to settings.taglineFa?.trim()?.take(240)?.ifBlank { null },
                "taglineEn" to settings.taglineEn?.trim()?.take(240)?.ifBlank { null },
                "logoVariant" to settings.logoVariant,
                "customLogoUrl" to settings.customLogoUrl?.trim()?.take(600)?.ifBlank { null },
                "defaultLanguage" to settings.defaultLanguage,
                "taxPercent" to settings.taxPercent.coerceIn(0.0, 100.0),
                "flatShippingIrt" to settings.flatShippingIrt.coerceAtLeast(0.0),
                "freeShippingThresholdIrt" to settings.freeShippingThresholdIrt.coerceAtLeast(0.0),
                "businessCountry" to settings.businessCountry?.trim()?.take(80)?.ifBlank { null },
                "paymentProviderEnabled" to settings.paymentProviderEnabled,
                "paymentProviderName" to settings.paymentProviderName?.trim()?.take(100)?.ifBlank { null },
                "supportEmail" to settings.supportEmail?.trim()?.take(200)?.ifBlank { null },
                "supportPhone" to settings.supportPhone?.trim()?.take(50)?.ifBlank { null },
                "heroHeadlineFa" to settings.heroHeadlineFa?.trim()?.take(200)?.ifBlank { null },
                "heroHeadlineEn" to settings.heroHeadlineEn?.trim()?.take(200)?.ifBlank { null },
                "heroSubtitleFa" to settings.heroSubtitleFa?.trim()?.take(500)?.ifBlank { null },
                "heroSubtitleEn" to settings.heroSubtitleEn?.trim()?.take(500)?.ifBlank { null },
                "aboutFa" to settings.aboutFa?.trim()?.take(4000)?.ifBlank { null },
                "aboutEn" to settings.aboutEn?.trim()?.take(4000)?.ifBlank { null },
                "shippingPolicyFa" to settings.shippingPolicyFa?.trim()?.take(4000)?.ifBlank { null },
                "shippingPolicyEn" to settings.shippingPolicyEn?.trim()?.take(4000)?.ifBlank { null },
                "privacyPolicyFa" to settings.privacyPolicyFa?.trim()?.take(4000)?.ifBlank { null },
                "privacyPolicyEn" to settings.privacyPolicyEn?.trim()?.take(4000)?.ifBlank { null },
                "termsFa" to settings.termsFa?.trim()?.take(4000)?.ifBlank { null },
                "termsEn" to settings.termsEn?.trim()?.take(4000)?.ifBlank { null },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("website_settings").document("global").set(payload).await()
            writeAuditLog("UPDATE", "website_settings", "global", "Updated store name, logo, and settings")
        }

    private suspend fun runAdminMutation(
        path: String,
        op: OperationType,
        block: suspend () -> Unit
    ): Result<Unit> = try {
        requireUserId()
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private suspend fun <T> runAdminMutationValue(
        path: String,
        op: OperationType,
        block: suspend () -> T
    ): Result<T> = try {
        requireUserId()
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }
}
