package com.example.data

import com.example.data.model.CartItem
import com.example.data.model.CustomerAddress
import com.example.data.model.OrderRecord
import com.example.data.model.OrderStatusHistory
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.data.model.QuotationRecord
import com.example.data.model.UserProfile
import com.example.data.model.WebsiteSettings
import com.example.data.model.WishlistItem
import com.example.data.model.effectiveUnitPrice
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

class CustomerRepository(private val db: FirebaseFirestore) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in with Google.")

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

    // ---- Profile ----
    suspend fun ensureUserProfile(userId: String, displayName: String?, email: String?): Result<Unit> =
        try {
            val uid = requireUserId()
            check(uid == userId)
            val ref = db.collection("users").document(userId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to userId,
                    "email" to email?.take(200),
                    "displayName" to (displayName?.trim()?.take(120)?.ifBlank { "Customer" } ?: "Customer"),
                    "accountType" to "RETAIL",
                    "wholesaleStatus" to "NONE",
                    "role" to "CUSTOMER",
                    "discountPercent" to 0.0,
                    "preferredLang" to "FA",
                    "preferredCurrency" to "IRT",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId")
            Result.failure(e)
        }

    fun observeProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId).snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .logAndRethrow("users/$userId", OperationType.GET)

    fun observeAllCustomers(): Flow<List<UserProfile>> =
        db.collection("users").snapshots()
            .map { snap ->
                snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("users", OperationType.LIST)

    suspend fun updateProfile(
        userId: String,
        displayName: String,
        phone: String?,
        companyName: String?,
        taxId: String?,
        preferredLang: String,
        preferredCurrency: String
    ): Result<Unit> = runMutation("users/$userId", OperationType.UPDATE) {
        val uid = requireUserId()
        check(uid == userId)
        val payload = mapOf(
            "displayName" to displayName.trim().take(120).ifBlank { "Customer" },
            "phone" to phone?.trim()?.take(40)?.ifBlank { null },
            "companyName" to companyName?.trim()?.take(160)?.ifBlank { null },
            "taxId" to taxId?.trim()?.take(80)?.ifBlank { null },
            "preferredLang" to preferredLang,
            "preferredCurrency" to preferredCurrency,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        db.collection("users").document(userId).update(payload as Map<String, Any>).await()
    }

    suspend fun applyForWholesale(
        userId: String,
        companyName: String,
        taxId: String?,
        phone: String
    ): Result<Unit> = runMutation("users/$userId", OperationType.UPDATE) {
        val uid = requireUserId()
        check(uid == userId)
        require(companyName.isNotBlank()) { "Company name is required" }
        val payload = mapOf(
            "wholesaleStatus" to "PENDING",
            "companyName" to companyName.trim().take(160),
            "taxId" to taxId?.trim()?.take(80)?.ifBlank { null },
            "phone" to phone.trim().take(40),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        db.collection("users").document(userId).update(payload as Map<String, Any>).await()
    }

    suspend fun adminSetWholesaleDecision(
        targetUserId: String,
        approved: Boolean,
        discountPercent: Double
    ): Result<Unit> = runMutation("users/$targetUserId", OperationType.UPDATE) {
        requireUserId()
        val payload = mapOf(
            "accountType" to if (approved) "WHOLESALE" else "RETAIL",
            "wholesaleStatus" to if (approved) "APPROVED" else "REJECTED",
            "discountPercent" to if (approved) discountPercent.coerceIn(0.0, 80.0) else 0.0,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("users").document(targetUserId).update(payload).await()
    }

    // ---- Cart ----
    fun observeCart(userId: String): Flow<List<CartItem>> =
        db.collection("users").document(userId).collection("cart").snapshots()
            .map { snap -> snap.toObjects(CartItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .logAndRethrow("users/$userId/cart", OperationType.LIST)

    suspend fun addToCart(
        userId: String,
        product: Product,
        variant: ProductVariant,
        quantity: Long,
        isWholesaleApproved: Boolean
    ): Result<Unit> = runMutation("users/$userId/cart/${variant.id}", OperationType.WRITE) {
        val uid = requireUserId()
        check(uid == userId)
        val safeQty = quantity.coerceAtLeast(variant.moq.coerceAtLeast(1L))
        val unitPrice = variant.effectiveUnitPrice(safeQty, isWholesaleApproved)
        val ref = db.collection("users").document(userId).collection("cart").document(variant.id)
        val existing = ref.get().await()
        if (existing.exists()) {
            val prevQty = existing.getLong("quantity") ?: 0L
            val newQty = (prevQty + safeQty).coerceAtMost(100000L)
            val newPrice = variant.effectiveUnitPrice(newQty, isWholesaleApproved)
            ref.update(
                mapOf(
                    "quantity" to newQty,
                    "unitPriceIrt" to newPrice,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            val payload = mapOf(
                "variantId" to variant.id,
                "productId" to product.id,
                "productNameFa" to product.nameFa.take(240),
                "productNameEn" to product.nameEn.take(240),
                "sku" to variant.sku.take(80),
                "mpn" to (variant.mpn ?: product.mpn)?.take(80),
                "unitOfSale" to variant.unitOfSale,
                "quantity" to safeQty,
                "unitPriceIrt" to unitPrice,
                "moq" to variant.moq.coerceAtLeast(1L),
                "imageKey" to product.imageKey,
                "imageUrl" to product.imageUrl,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
        }
    }

    suspend fun updateCartQty(userId: String, variantId: String, quantity: Long, unitPriceIrt: Double): Result<Unit> =
        runMutation("users/$userId/cart/$variantId", OperationType.UPDATE) {
            val uid = requireUserId()
            check(uid == userId)
            val ref = db.collection("users").document(userId).collection("cart").document(variantId)
            if (quantity <= 0L) {
                ref.delete().await()
            } else {
                ref.update(
                    mapOf(
                        "quantity" to quantity.coerceAtMost(100000L),
                        "unitPriceIrt" to unitPriceIrt.coerceAtLeast(0.0),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }

    suspend fun removeCartItem(userId: String, variantId: String): Result<Unit> =
        runMutation("users/$userId/cart/$variantId", OperationType.DELETE) {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(userId).collection("cart").document(variantId).delete().await()
        }

    // ---- Addresses ----
    fun observeAddresses(userId: String): Flow<List<CustomerAddress>> =
        db.collection("users").document(userId).collection("addresses").snapshots()
            .map { snap -> snap.toObjects(CustomerAddress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .logAndRethrow("users/$userId/addresses", OperationType.LIST)

    suspend fun saveAddress(userId: String, addr: CustomerAddress): Result<Unit> =
        runMutation("users/$userId/addresses", OperationType.WRITE) {
            val uid = requireUserId()
            check(uid == userId)
            val id = addr.id.ifBlank { "addr_${UUID.randomUUID().toString().take(8)}" }
            val ref = db.collection("users").document(userId).collection("addresses").document(id)
            val payload = mutableMapOf<String, Any?>(
                "label" to addr.label.trim().take(80),
                "recipientName" to addr.recipientName.trim().take(120),
                "phone" to addr.phone.trim().take(40),
                "country" to addr.country.trim().take(80).ifBlank { "Iran" },
                "province" to addr.province.trim().take(80).ifBlank { null },
                "city" to addr.city.trim().take(80),
                "postalCode" to addr.postalCode?.trim()?.take(30)?.ifBlank { null },
                "streetAddress" to addr.streetAddress.trim().take(400),
                "defaultAddr" to addr.defaultAddr,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (addr.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                ref.set(payload.filterValues { it != null }).await()
            } else {
                ref.update(payload.filterValues { it != null } as Map<String, Any>).await()
            }
        }

    suspend fun deleteAddress(userId: String, addressId: String): Result<Unit> =
        runMutation("users/$userId/addresses/$addressId", OperationType.DELETE) {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(userId).collection("addresses").document(addressId).delete().await()
        }

    // ---- Wishlist ----
    fun observeWishlist(userId: String): Flow<List<WishlistItem>> =
        db.collection("users").document(userId).collection("wishlist").snapshots()
            .map { snap -> snap.toObjects(WishlistItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .logAndRethrow("users/$userId/wishlist", OperationType.LIST)

    suspend fun toggleWishlist(userId: String, product: Product, isSaved: Boolean): Result<Unit> =
        runMutation("users/$userId/wishlist/${product.id}", OperationType.WRITE) {
            val uid = requireUserId()
            check(uid == userId)
            val ref = db.collection("users").document(userId).collection("wishlist").document(product.id)
            if (isSaved) {
                ref.delete().await()
            } else {
                val payload = mapOf(
                    "productId" to product.id,
                    "productNameFa" to product.nameFa.take(240),
                    "productNameEn" to product.nameEn.take(240),
                    "sku" to product.sku.take(80),
                    "imageKey" to product.imageKey,
                    "imageUrl" to product.imageUrl,
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
        }

    // ---- Orders (Transactional Stock Check & Authoritative Price Recalculation) ----
    fun observeUserOrders(userId: String): Flow<List<OrderRecord>> =
        db.collection("orders")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("orders", OperationType.LIST)

    fun observeAllOrders(): Flow<List<OrderRecord>> =
        db.collection("orders").snapshots()
            .map { snap ->
                snap.toObjects(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("orders", OperationType.LIST)

    suspend fun placeOrderTransactionally(
        userId: String,
        cartItems: List<CartItem>,
        shippingAddress: String,
        customerNotes: String?,
        currencyCode: String,
        settings: WebsiteSettings,
        isWholesaleApproved: Boolean
    ): Result<String> = try {
        val uid = requireUserId()
        check(uid == userId)
        require(cartItems.isNotEmpty()) { "Cart is empty" }
        require(shippingAddress.trim().length >= 5) { "Please provide a complete shipping address" }

        val orderId = "ord_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val orderNumber = "AW-${(System.currentTimeMillis() % 1000000L).toString().padStart(6, '0')}"

        db.runTransaction { tx ->
            val lineMaps = mutableListOf<Map<String, Any>>()
            var subtotal = 0.0

            val variantSnaps = cartItems.map { item ->
                val ref = db.collection("product_variants").document(item.variantId)
                Triple(item, ref, tx.get(ref))
            }

            variantSnaps.forEach { (item, ref, snap) ->
                if (!snap.exists()) throw IllegalStateException("Variant ${item.sku} no longer exists")
                val variant = snap.toObject(ProductVariant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Failed to read variant ${item.sku}")
                if (item.quantity < variant.moq) {
                    throw IllegalStateException("Minimum order quantity for ${variant.sku} is ${variant.moq}")
                }
                if (variant.stock < item.quantity) {
                    throw IllegalStateException("Insufficient stock for ${variant.sku} (available: ${variant.stock})")
                }
                // Authoritative price from Firestore variant record (never trust client snapshot)
                val unitPrice = variant.effectiveUnitPrice(item.quantity, isWholesaleApproved)
                val lineTotal = unitPrice * item.quantity
                subtotal += lineTotal

                lineMaps.add(
                    mapOf(
                        "variantId" to item.variantId,
                        "productId" to item.productId,
                        "sku" to variant.sku,
                        "nameFa" to item.productNameFa,
                        "nameEn" to item.productNameEn,
                        "unitOfSale" to variant.unitOfSale,
                        "quantity" to item.quantity,
                        "unitPriceIrt" to unitPrice,
                        "lineTotalIrt" to lineTotal
                    )
                )
                tx.update(
                    ref,
                    mapOf(
                        "stock" to (variant.stock - item.quantity).coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            val tax = subtotal * (settings.taxPercent.coerceIn(0.0, 100.0) / 100.0)
            val shipping = if (settings.freeShippingThresholdIrt > 0.0 && subtotal >= settings.freeShippingThresholdIrt) {
                0.0
            } else {
                settings.flatShippingIrt.coerceAtLeast(0.0)
            }
            val total = subtotal + tax + shipping

            val orderPayload = mapOf(
                "userId" to userId,
                "orderNumber" to orderNumber,
                "status" to "PENDING_REVIEW",
                "paymentStatus" to "UNPAID_AWAITING_GATEWAY",
                "currencyCode" to currencyCode,
                "subtotalIrt" to subtotal,
                "taxIrt" to tax,
                "shippingIrt" to shipping,
                "totalIrt" to total,
                "shippingAddress" to shippingAddress.trim().take(600),
                "customerNotes" to customerNotes?.trim()?.take(1000)?.ifBlank { null },
                "stockDeducted" to true,
                "items" to lineMaps,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            tx.set(db.collection("orders").document(orderId), orderPayload)

            cartItems.forEach { item ->
                tx.delete(db.collection("users").document(userId).collection("cart").document(item.variantId))
            }
            orderNumber
        }.await()

        Result.success(orderNumber)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "orders")
        Result.failure(e)
    }

    suspend fun cancelOrderByCustomer(orderId: String): Result<Unit> =
        runMutation("orders/$orderId", OperationType.UPDATE) {
            requireUserId()
            db.collection("orders").document(orderId).update(
                mapOf("status" to "CANCELLED", "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    fun observeUserOrderHistory(userId: String): Flow<List<OrderStatusHistory>> =
        db.collection("order_status_history")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(OrderStatusHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("order_status_history", OperationType.LIST)

    fun observeAllOrderHistory(): Flow<List<OrderStatusHistory>> =
        db.collection("order_status_history").snapshots()
            .map { snap ->
                snap.toObjects(OrderStatusHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("order_status_history", OperationType.LIST)

    suspend fun adminUpdateOrder(
        orderId: String,
        orderUserId: String,
        previousStatus: String?,
        status: String,
        paymentStatus: String,
        shippingCompany: String?,
        trackingNumber: String?,
        adminNotes: String?,
        statusNote: String? = null
    ): Result<Unit> = runMutation("orders/$orderId", OperationType.UPDATE) {
        val actorUid = requireUserId()
        val cleanCompany = shippingCompany?.trim()?.take(120)?.ifBlank { null }
        val cleanTracking = trackingNumber?.trim()?.take(120)?.ifBlank { null }
        val cleanNotes = adminNotes?.trim()?.take(1000)?.ifBlank { null }
        val cleanStatusNote = statusNote?.trim()?.take(500)?.ifBlank { null }

        val orderRef = db.collection("orders").document(orderId)
        val historyRef = db.collection("order_status_history").document("hst_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}")

        val orderPayload = mapOf(
            "status" to status,
            "paymentStatus" to paymentStatus,
            "shippingCompany" to cleanCompany,
            "trackingNumber" to cleanTracking,
            "adminNotes" to cleanNotes,
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        val historyPayload = mapOf(
            "orderId" to orderId,
            "userId" to orderUserId,
            "actorUid" to actorUid,
            "previousStatus" to previousStatus,
            "newStatus" to status,
            "shippingCompany" to cleanCompany,
            "trackingNumber" to cleanTracking,
            "note" to cleanStatusNote,
            "createdAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        val batch = db.batch()
        batch.update(orderRef, orderPayload as Map<String, Any>)
        batch.set(historyRef, historyPayload)
        batch.commit().await()
    }

    // ---- Quotations (RFQ) ----
    fun observeUserQuotations(userId: String): Flow<List<QuotationRecord>> =
        db.collection("quotations")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(QuotationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("quotations", OperationType.LIST)

    fun observeAllQuotations(): Flow<List<QuotationRecord>> =
        db.collection("quotations").snapshots()
            .map { snap ->
                snap.toObjects(QuotationRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("quotations", OperationType.LIST)

    suspend fun submitQuotation(
        userId: String,
        companyName: String?,
        contactName: String,
        contactEmail: String?,
        contactPhone: String?,
        productSummary: String,
        requestedQty: Long,
        customLengthNote: String?
    ): Result<String> = try {
        val uid = requireUserId()
        check(uid == userId)
        val docId = "rfq_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val quoteNumber = "RFQ-${(System.currentTimeMillis() % 1000000L).toString().padStart(6, '0')}"
        val payload = mapOf(
            "userId" to userId,
            "quoteNumber" to quoteNumber,
            "companyName" to companyName?.trim()?.take(160)?.ifBlank { null },
            "contactName" to contactName.trim().take(120),
            "contactEmail" to contactEmail?.trim()?.take(200)?.ifBlank { null },
            "contactPhone" to contactPhone?.trim()?.take(40)?.ifBlank { null },
            "productSummary" to productSummary.trim().take(2000),
            "requestedQty" to requestedQty.coerceAtLeast(1L),
            "customLengthNote" to customLengthNote?.trim()?.take(500)?.ifBlank { null },
            "status" to "SUBMITTED",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        db.collection("quotations").document(docId).set(payload).await()
        Result.success(quoteNumber)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "quotations")
        Result.failure(e)
    }

    suspend fun adminUpdateQuotation(
        quoteId: String,
        status: String,
        quotedTotalIrt: Double?,
        adminNotes: String?
    ): Result<Unit> = runMutation("quotations/$quoteId", OperationType.UPDATE) {
        requireUserId()
        val payload = mapOf(
            "status" to status,
            "quotedTotalIrt" to quotedTotalIrt?.coerceAtLeast(0.0),
            "adminNotes" to adminNotes?.trim()?.take(1500)?.ifBlank { null },
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }
        db.collection("quotations").document(quoteId).update(payload as Map<String, Any>).await()
    }

    private suspend fun runMutation(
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
}
