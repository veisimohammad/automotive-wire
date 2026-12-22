package com.example.data.payment

import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.data.model.CartItem
import com.example.data.model.OrderRecord
import com.example.data.model.ProductVariant
import com.example.data.model.WebsiteSettings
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

data class PendingPaymentSession(
    val orderId: String,
    val orderNumber: String,
    val paymentId: String,
    val transactionId: String,
    val idempotencyKey: String,
    val providerKey: String,
    val environment: PaymentEnvironment,
    val amountIrt: Double,
    val providerAmount: Long,
    val currencyUnit: PaymentCurrencyUnit,
    val sessionAuthority: String,
    val expiresAtEpochMs: Long
)

sealed interface PaymentFinalizeOutcome {
    data class Verified(val orderNumber: String, val providerRefId: String) : PaymentFinalizeOutcome
    data class DuplicateIgnored(val orderNumber: String) : PaymentFinalizeOutcome
    data class NonPaid(val status: String, val message: String) : PaymentFinalizeOutcome
}

class PaymentRepository(private val db: FirebaseFirestore) {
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

    // ---- Observers ----
    fun observeProviders(): Flow<List<PaymentProviderConfig>> =
        db.collection("payment_providers").snapshots()
            .map { snap ->
                snap.toObjects(PaymentProviderConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.sortOrder }
            }
            .logAndRethrow("payment_providers", OperationType.LIST)

    fun observeUserPayments(userId: String): Flow<List<PaymentRecord>> =
        db.collection("payments")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("payments", OperationType.LIST)

    fun observeAllPayments(): Flow<List<PaymentRecord>> =
        db.collection("payments").snapshots()
            .map { snap ->
                snap.toObjects(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("payments", OperationType.LIST)

    fun observeAllEvents(): Flow<List<PaymentEventLog>> =
        db.collection("payment_events").snapshots()
            .map { snap ->
                snap.toObjects(PaymentEventLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("payment_events", OperationType.LIST)

    fun observeUserRefunds(userId: String): Flow<List<RefundRecord>> =
        db.collection("refunds")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(RefundRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("refunds", OperationType.LIST)

    fun observeAllRefunds(): Flow<List<RefundRecord>> =
        db.collection("refunds").snapshots()
            .map { snap ->
                snap.toObjects(RefundRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .logAndRethrow("refunds", OperationType.LIST)

    // ---- Admin Provider Config (Non-secret metadata only) ----
    suspend fun initializeDefaultSandboxProvider(): Result<Unit> = runMutation("payment_providers/sandbox_irt", OperationType.WRITE) {
        requireUserId()
        val ref = db.collection("payment_providers").document("sandbox_irt")
        val existing = ref.get().await()
        if (!existing.exists()) {
            val payload = mapOf(
                "providerKey" to "sandbox_irt",
                "displayNameFa" to "درگاه آزمایشی ایران (Sandbox - تومان)",
                "displayNameEn" to "Iranian Sandbox Gateway (No Real Charge)",
                "merchantIdRef" to "SANDBOX-MERCHANT-REF",
                "secretEnvVarName" to "PSP_MERCHANT_SECRET",
                "callbackUrl" to "https://example.invalid/payment/callback",
                "environment" to PaymentEnvironment.SANDBOX.name,
                "currencyUnit" to PaymentCurrencyUnit.IRT.name,
                "irtMultiplier" to 1.0,
                "minAmountProviderUnit" to 1000L,
                "maxAmountProviderUnit" to 500_000_000_000L,
                "enabled" to true,
                "verifiedForProduction" to false,
                "sortOrder" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
        }
    }

    suspend fun saveProviderConfig(config: PaymentProviderConfig): Result<Unit> =
        runMutation("payment_providers", OperationType.WRITE) {
            requireUserId()
            val cleanKey = config.providerKey.trim().lowercase().replace(Regex("[^a-z0-9_\\-]"), "_")
            require(cleanKey.length >= 2) { "Provider key must be at least 2 characters." }
            require(config.displayNameFa.isNotBlank() && config.displayNameEn.isNotBlank()) {
                "Provider Persian and English display names are required."
            }
            val env = runCatching { PaymentEnvironment.valueOf(config.environment.uppercase()) }
                .getOrElse { PaymentEnvironment.SANDBOX }
            val unit = runCatching { PaymentCurrencyUnit.valueOf(config.currencyUnit.uppercase()) }
                .getOrElse { PaymentCurrencyUnit.IRT }
            val requiredMultiplier = unit.defaultIrtMultiplier

            if (env == PaymentEnvironment.PRODUCTION && config.enabled && !config.verifiedForProduction) {
                throw IllegalStateException(
                    "Production payment processing cannot be enabled until verified merchant credentials are configured on your server."
                )
            }
            val minAmt = config.minAmountProviderUnit.coerceAtLeast(1L)
            val maxAmt = config.maxAmountProviderUnit.coerceAtLeast(minAmt)
            val docId = config.id.ifBlank { cleanKey }
            val ref = db.collection("payment_providers").document(docId)
            val payload = mutableMapOf<String, Any?>(
                "providerKey" to cleanKey,
                "displayNameFa" to config.displayNameFa.trim().take(120),
                "displayNameEn" to config.displayNameEn.trim().take(120),
                "merchantIdRef" to config.merchantIdRef.trim().take(120),
                "secretEnvVarName" to config.secretEnvVarName.trim().take(100),
                "callbackUrl" to config.callbackUrl.trim().take(400),
                "environment" to env.name,
                "currencyUnit" to unit.name,
                "irtMultiplier" to requiredMultiplier,
                "minAmountProviderUnit" to minAmt,
                "maxAmountProviderUnit" to maxAmt,
                "enabled" to config.enabled,
                "verifiedForProduction" to config.verifiedForProduction,
                "sortOrder" to config.sortOrder.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (config.id.isBlank()) {
                payload["createdAt"] = FieldValue.serverTimestamp()
                ref.set(payload.filterValues { it != null }).await()
            } else {
                val existing = ref.get().await()
                if (existing.exists()) {
                    ref.update(payload.filterValues { it != null } as Map<String, Any>).await()
                } else {
                    payload["createdAt"] = FieldValue.serverTimestamp()
                    ref.set(payload.filterValues { it != null }).await()
                }
            }
        }

    // ---- Step 1-4: Authoritative Total Recalculation, Pending Order, Payment & Session ----
    suspend fun createPendingOrderAndInitiateSession(
        userId: String,
        cartItems: List<CartItem>,
        shippingAddress: String,
        customerNotes: String?,
        displayCurrencyCode: String,
        settings: WebsiteSettings,
        provider: PaymentProviderConfig,
        gateway: PaymentGateway,
        isWholesaleApproved: Boolean
    ): Result<PendingPaymentSession> = try {
        val uid = requireUserId()
        check(uid == userId)
        require(cartItems.isNotEmpty()) { "Cart is empty." }
        require(shippingAddress.trim().length >= 5) { "Please enter a complete shipping address." }
        require(provider.enabled) { "Selected payment provider is disabled." }

        val env = PaymentEnvironment.valueOf(provider.environment.uppercase())
        if (env == PaymentEnvironment.PRODUCTION && !provider.verifiedForProduction) {
            throw IllegalStateException("Production payment gateway is locked until server-side credentials are verified.")
        }
        val unit = PaymentCurrencyUnit.valueOf(provider.currencyUnit.uppercase())

        // Step 1: Recalculate totals authoritatively from Firestore variants (do NOT deduct stock yet!)
        val lineMaps = mutableListOf<Map<String, Any>>()
        var subtotal = 0.0
        for (item in cartItems) {
            val snap = db.collection("product_variants").document(item.variantId).get().await()
            if (!snap.exists()) throw IllegalStateException("Variant ${item.sku} no longer exists.")
            val variant = snap.toObject(ProductVariant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: throw IllegalStateException("Unable to read variant ${item.sku}.")
            if (item.quantity < variant.moq) {
                throw IllegalStateException("Minimum order quantity for ${variant.sku} is ${variant.moq}.")
            }
            if (variant.stock < item.quantity) {
                throw IllegalStateException("Insufficient stock for ${variant.sku} (available: ${variant.stock}).")
            }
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
        }

        val tax = subtotal * (settings.taxPercent.coerceIn(0.0, 100.0) / 100.0)
        val shipping = if (settings.freeShippingThresholdIrt > 0.0 && subtotal >= settings.freeShippingThresholdIrt) {
            0.0
        } else {
            settings.flatShippingIrt.coerceAtLeast(0.0)
        }
        val totalIrt = subtotal + tax + shipping

        // Provider-specific currency conversion and validation
        val converted = PaymentAmountConverter.irtToProviderAmount(
            amountIrt = totalIrt,
            currencyUnit = unit,
            irtMultiplier = provider.irtMultiplier,
            minAmountProviderUnit = provider.minAmountProviderUnit,
            maxAmountProviderUnit = provider.maxAmountProviderUnit
        )
        if (converted is PaymentAmountConverter.ConversionResult.Invalid) {
            throw IllegalStateException(converted.reason)
        }
        val validAmount = converted as PaymentAmountConverter.ConversionResult.Valid

        // Step 2 & 3: Create pending order (stockDeducted=false) and payment (INITIATED) atomically
        val nowMs = System.currentTimeMillis()
        val orderId = "ord_${nowMs}_${UUID.randomUUID().toString().take(4)}"
        val orderNumber = "AW-${(nowMs % 1000000L).toString().padStart(6, '0')}"
        val paymentId = "pay_${nowMs}_${UUID.randomUUID().toString().take(4)}"
        val transactionId = "TXN-${nowMs}-${UUID.randomUUID().toString().take(6).uppercase()}"
        val idempotencyKey = "IDEM-${orderId}-${UUID.randomUUID().toString().take(8)}"

        val orderPayload = mapOf(
            "userId" to userId,
            "orderNumber" to orderNumber,
            "status" to "PENDING_PAYMENT",
            "paymentStatus" to "UNPAID_AWAITING_GATEWAY",
            "currencyCode" to displayCurrencyCode,
            "subtotalIrt" to subtotal,
            "taxIrt" to tax,
            "shippingIrt" to shipping,
            "totalIrt" to totalIrt,
            "shippingAddress" to shippingAddress.trim().take(600),
            "customerNotes" to customerNotes?.trim()?.take(1000)?.ifBlank { null },
            "stockDeducted" to false,
            "paymentId" to paymentId,
            "paymentProviderKey" to provider.providerKey,
            "paymentCurrencyUnit" to unit.name,
            "items" to lineMaps,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        ).filterValues { it != null }

        val paymentPayload = mapOf(
            "orderId" to orderId,
            "orderNumber" to orderNumber,
            "userId" to userId,
            "transactionId" to transactionId,
            "idempotencyKey" to idempotencyKey,
            "providerKey" to provider.providerKey,
            "environment" to env.name,
            "status" to PaymentStatus.INITIATED.name,
            "amountIrt" to validAmount.amountIrt,
            "currencyUnit" to validAmount.currencyUnit.name,
            "irtMultiplier" to validAmount.multiplier,
            "providerAmount" to validAmount.providerAmount,
            "refundedAmountIrt" to 0.0,
            "verificationStatus" to VerificationStatus.PENDING.name,
            "stockDeducted" to false,
            "expiresAtEpochMs" to (nowMs + 15L * 60L * 1000L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

        val batch = db.batch()
        batch.set(db.collection("orders").document(orderId), orderPayload)
        batch.set(db.collection("payments").document(paymentId), paymentPayload)
        batch.commit().await()

        logPaymentEvent(
            paymentId = paymentId,
            orderId = orderId,
            userId = userId,
            transactionId = transactionId,
            providerKey = provider.providerKey,
            environment = env.name,
            eventType = "PAYMENT_INITIATED",
            status = PaymentStatus.INITIATED.name,
            summary = "Pending order $orderNumber created; ${validAmount.providerAmount} ${unit.name} (from ${validAmount.amountIrt.toLong()} IRT)"
        )

        // Step 4: Request payment session from configured gateway
        val sessionResult = gateway.initiateSession(
            PaymentSessionRequest(
                paymentId = paymentId,
                orderId = orderId,
                orderNumber = orderNumber,
                transactionId = transactionId,
                idempotencyKey = idempotencyKey,
                amountIrt = validAmount.amountIrt,
                providerAmount = validAmount.providerAmount,
                currencyUnit = unit,
                callbackUrl = provider.callbackUrl,
                description = "Order $orderNumber"
            )
        )

        when (sessionResult) {
            is PaymentInitiationResult.SessionReady -> {
                db.collection("payments").document(paymentId).update(
                    mapOf(
                        "status" to PaymentStatus.PENDING_REDIRECT.name,
                        "sessionAuthority" to sessionResult.sessionAuthority,
                        "expiresAtEpochMs" to sessionResult.expiresAtEpochMs,
                        "verificationMessage" to PaymentSanitizer.sanitizeText(sessionResult.message, 400),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                logPaymentEvent(
                    paymentId = paymentId,
                    orderId = orderId,
                    userId = userId,
                    transactionId = transactionId,
                    providerKey = provider.providerKey,
                    environment = env.name,
                    eventType = "SESSION_CREATED",
                    status = PaymentStatus.PENDING_REDIRECT.name,
                    summary = "Session ready authority=${sessionResult.sessionAuthority}"
                )
                Result.success(
                    PendingPaymentSession(
                        orderId = orderId,
                        orderNumber = orderNumber,
                        paymentId = paymentId,
                        transactionId = transactionId,
                        idempotencyKey = idempotencyKey,
                        providerKey = provider.providerKey,
                        environment = env,
                        amountIrt = validAmount.amountIrt,
                        providerAmount = validAmount.providerAmount,
                        currencyUnit = unit,
                        sessionAuthority = sessionResult.sessionAuthority,
                        expiresAtEpochMs = sessionResult.expiresAtEpochMs
                    )
                )
            }

            is PaymentInitiationResult.Rejected -> {
                db.collection("payments").document(paymentId).update(
                    mapOf(
                        "status" to PaymentStatus.FAILED.name,
                        "verificationStatus" to VerificationStatus.FAILED.name,
                        "verificationMessage" to PaymentSanitizer.sanitizeText("${sessionResult.code}: ${sessionResult.message}", 400),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                logPaymentEvent(
                    paymentId = paymentId,
                    orderId = orderId,
                    userId = userId,
                    transactionId = transactionId,
                    providerKey = provider.providerKey,
                    environment = env.name,
                    eventType = "SESSION_REJECTED",
                    status = PaymentStatus.FAILED.name,
                    summary = "${sessionResult.code}: ${sessionResult.message}"
                )
                Result.failure(IllegalStateException(sessionResult.message))
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "payments")
        Result.failure(e)
    }

    // ---- Step 6-10: Callback Handling, Verification, Atomic Update & Exactly-Once Stock Deduction ----
    suspend fun verifyAndFinalizePayment(
        paymentId: String,
        callback: PaymentCallbackPayload,
        gateway: PaymentGateway
    ): Result<PaymentFinalizeOutcome> = try {
        val uid = requireUserId()
        val paymentRef = db.collection("payments").document(paymentId)
        val snap = paymentRef.get().await()
        if (!snap.exists()) throw IllegalStateException("Payment record not found.")
        val payment = snap.toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Failed to decode payment record.")

        val unit = PaymentCurrencyUnit.valueOf(payment.currencyUnit)
        val alreadyTerminalPaid = payment.status in setOf(
            PaymentStatus.VERIFIED.name,
            PaymentStatus.PARTIALLY_REFUNDED.name,
            PaymentStatus.REFUNDED.name
        )

        // Idempotency guard: duplicate callback on an already-verified payment does NOT deduct stock again
        if (alreadyTerminalPaid) {
            logPaymentEvent(
                paymentId = paymentId,
                orderId = payment.orderId,
                userId = payment.userId,
                transactionId = payment.transactionId,
                providerKey = payment.providerKey,
                environment = payment.environment,
                eventType = "DUPLICATE_CALLBACK",
                status = PaymentStatus.DUPLICATE.name,
                summary = "Ignored duplicate callback for already-verified transaction ${payment.transactionId}"
            )
            return Result.success(PaymentFinalizeOutcome.DuplicateIgnored(payment.orderNumber))
        }

        // Record callback receipt (sanitized)
        logPaymentEvent(
            paymentId = paymentId,
            orderId = payment.orderId,
            userId = payment.userId,
            transactionId = payment.transactionId,
            providerKey = payment.providerKey,
            environment = payment.environment,
            eventType = "CALLBACK_RECEIVED",
            status = PaymentStatus.CALLBACK_RECEIVED.name,
            summary = PaymentSanitizer.sanitizeMap(
                callback.rawParams + mapOf(
                    "status" to (callback.statusParam ?: ""),
                    "amount" to (callback.reportedAmount?.toString() ?: "")
                )
            )
        )

        val isExpired = payment.expiresAtEpochMs > 0L && System.currentTimeMillis() > payment.expiresAtEpochMs

        // Step 7 & 8: Verify directly with provider gateway (NEVER trust callback parameters alone!)
        val verification = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = paymentId,
                orderId = payment.orderId,
                transactionId = payment.transactionId,
                expectedProviderAmount = payment.providerAmount,
                expectedCurrencyUnit = unit,
                sessionAuthority = payment.sessionAuthority,
                callback = callback,
                isAlreadyVerified = alreadyTerminalPaid,
                isExpired = isExpired
            )
        )

        when (verification) {
            is PaymentVerificationResult.Verified -> {
                // Double-check amount & currency strictly before starting Firestore transaction
                if (verification.transactionId != payment.transactionId ||
                    verification.orderId != payment.orderId ||
                    !PaymentAmountConverter.validateVerifiedAmount(
                        expectedAmount = payment.providerAmount,
                        actualAmount = verification.verifiedAmount,
                        expectedCurrency = unit,
                        actualCurrency = verification.currencyUnit.name
                    )
                ) {
                    throw IllegalStateException("Verified response failed integrity validation.")
                }

                // Step 9 & 10: Atomic update of payment, order, and exactly-once stock deduction
                val outcome = db.runTransaction { tx ->
                    val curPaySnap = tx.get(paymentRef)
                    val curPay = curPaySnap.toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: throw IllegalStateException("Payment disappeared during transaction.")
                    if (curPay.stockDeducted || curPay.status == PaymentStatus.VERIFIED.name) {
                        return@runTransaction PaymentFinalizeOutcome.DuplicateIgnored(curPay.orderNumber)
                    }

                    val orderRef = db.collection("orders").document(curPay.orderId)
                    val orderSnap = tx.get(orderRef)
                    val order = orderSnap.toObject(OrderRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: throw IllegalStateException("Linked order not found.")

                    if (!order.stockDeducted) {
                        val variantReads = order.items.map { item ->
                            val variantId = item["variantId"] as? String
                                ?: throw IllegalStateException("Order line missing variantId.")
                            val qty = (item["quantity"] as? Number)?.toLong()
                                ?: throw IllegalStateException("Order line missing quantity.")
                            val vRef = db.collection("product_variants").document(variantId)
                            Triple(vRef, qty, tx.get(vRef))
                        }

                        variantReads.forEach { (vRef, qty, vSnap) ->
                            val variant = vSnap.toObject(ProductVariant::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                                ?: throw IllegalStateException("Variant missing during finalization.")
                            if (variant.stock < qty) {
                                throw IllegalStateException("Insufficient stock for ${variant.sku} during payment finalization.")
                            }
                            tx.update(
                                vRef,
                                mapOf(
                                    "stock" to (variant.stock - qty).coerceAtLeast(0L),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    }

                    tx.update(
                        paymentRef,
                        mapOf(
                            "status" to PaymentStatus.VERIFIED.name,
                            "verificationStatus" to VerificationStatus.VERIFIED.name,
                            "providerRefId" to verification.providerRefId,
                            "verificationMessage" to PaymentSanitizer.sanitizeText(verification.message, 400),
                            "stockDeducted" to true,
                            "callbackReceivedAt" to FieldValue.serverTimestamp(),
                            "verifiedAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    tx.update(
                        orderRef,
                        mapOf(
                            "status" to "CONFIRMED",
                            "paymentStatus" to "PAID",
                            "stockDeducted" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    // Clear purchased cart items owned by this user
                    if (uid == order.userId) {
                        order.items.forEach { item ->
                            val variantId = item["variantId"] as? String ?: return@forEach
                            tx.delete(db.collection("users").document(uid).collection("cart").document(variantId))
                        }
                    }

                    PaymentFinalizeOutcome.Verified(order.orderNumber, verification.providerRefId)
                }.await()

                if (outcome is PaymentFinalizeOutcome.Verified) {
                    logPaymentEvent(
                        paymentId = paymentId,
                        orderId = payment.orderId,
                        userId = payment.userId,
                        transactionId = payment.transactionId,
                        providerKey = payment.providerKey,
                        environment = payment.environment,
                        eventType = "PAYMENT_VERIFIED",
                        status = PaymentStatus.VERIFIED.name,
                        summary = "Verified ref=${outcome.providerRefId}; stock deducted once."
                    )
                }
                Result.success(outcome)
            }

            is PaymentVerificationResult.Duplicate -> {
                logPaymentEvent(
                    paymentId = paymentId,
                    orderId = payment.orderId,
                    userId = payment.userId,
                    transactionId = payment.transactionId,
                    providerKey = payment.providerKey,
                    environment = payment.environment,
                    eventType = "DUPLICATE_CALLBACK",
                    status = PaymentStatus.DUPLICATE.name,
                    summary = verification.message
                )
                Result.success(PaymentFinalizeOutcome.DuplicateIgnored(payment.orderNumber))
            }

            is PaymentVerificationResult.Cancelled -> {
                updateNonPaidStatus(payment, PaymentStatus.CANCELLED, VerificationStatus.CANCELLED, verification.message)
                Result.success(PaymentFinalizeOutcome.NonPaid(PaymentStatus.CANCELLED.name, verification.message))
            }

            is PaymentVerificationResult.Expired -> {
                updateNonPaidStatus(payment, PaymentStatus.EXPIRED, VerificationStatus.EXPIRED, verification.message)
                Result.success(PaymentFinalizeOutcome.NonPaid(PaymentStatus.EXPIRED.name, verification.message))
            }

            is PaymentVerificationResult.AmountMismatch -> {
                updateNonPaidStatus(payment, PaymentStatus.FAILED, VerificationStatus.MISMATCH, verification.message)
                Result.success(PaymentFinalizeOutcome.NonPaid(VerificationStatus.MISMATCH.name, verification.message))
            }

            is PaymentVerificationResult.Failed -> {
                updateNonPaidStatus(payment, PaymentStatus.FAILED, VerificationStatus.FAILED, "${verification.code}: ${verification.message}")
                Result.success(PaymentFinalizeOutcome.NonPaid(PaymentStatus.FAILED.name, verification.message))
            }

            is PaymentVerificationResult.Error -> {
                updateNonPaidStatus(payment, PaymentStatus.FAILED, VerificationStatus.FAILED, verification.message)
                Result.success(PaymentFinalizeOutcome.NonPaid(PaymentStatus.FAILED.name, verification.message))
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, "payments/$paymentId")
        Result.failure(e)
    }

    private suspend fun updateNonPaidStatus(
        payment: PaymentRecord,
        payStatus: PaymentStatus,
        verStatus: VerificationStatus,
        message: String
    ) {
        val safeMsg = PaymentSanitizer.sanitizeText(message, 400)
        db.collection("payments").document(payment.id).update(
            mapOf(
                "status" to payStatus.name,
                "verificationStatus" to verStatus.name,
                "verificationMessage" to safeMsg,
                "callbackReceivedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        logPaymentEvent(
            paymentId = payment.id,
            orderId = payment.orderId,
            userId = payment.userId,
            transactionId = payment.transactionId,
            providerKey = payment.providerKey,
            environment = payment.environment,
            eventType = "VERIFICATION_${verStatus.name}",
            status = payStatus.name,
            summary = safeMsg
        )
    }

    // ---- Auditable Refund Workflow ----
    suspend fun requestRefund(
        order: OrderRecord,
        amountIrt: Double,
        reason: String
    ): Result<String> = try {
        val uid = requireUserId()
        require(reason.trim().length >= 3) { "Refund reason must be at least 3 characters." }
        val paymentId = order.paymentId
            ?: throw IllegalStateException("No payment transaction is linked to this order.")
        val paySnap = db.collection("payments").document(paymentId).get().await()
        val payment = paySnap.toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Payment record not found.")

        val remainingIrt = (payment.amountIrt - payment.refundedAmountIrt).coerceAtLeast(0.0)
        require(amountIrt > 0.0 && amountIrt <= remainingIrt) {
            "Refund amount must be between 1 and ${remainingIrt.toLong()} IRT."
        }
        val unit = PaymentCurrencyUnit.valueOf(payment.currencyUnit)
        val converted = PaymentAmountConverter.irtToProviderAmount(
            amountIrt = amountIrt,
            currencyUnit = unit,
            irtMultiplier = payment.irtMultiplier,
            minAmountProviderUnit = 1L
        )
        if (converted is PaymentAmountConverter.ConversionResult.Invalid) {
            throw IllegalStateException(converted.reason)
        }
        val valid = converted as PaymentAmountConverter.ConversionResult.Valid

        val refundId = "rfnd_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val payload = mapOf(
            "paymentId" to payment.id,
            "orderId" to order.id,
            "orderNumber" to order.orderNumber,
            "userId" to order.userId,
            "transactionId" to payment.transactionId,
            "amountIrt" to valid.amountIrt,
            "currencyUnit" to valid.currencyUnit.name,
            "providerAmount" to valid.providerAmount,
            "reason" to PaymentSanitizer.sanitizeText(reason, 500),
            "status" to RefundStatus.REQUESTED.name,
            "requestedByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        db.collection("refunds").document(refundId).set(payload).await()

        logPaymentEvent(
            paymentId = payment.id,
            orderId = order.id,
            userId = order.userId,
            transactionId = payment.transactionId,
            providerKey = payment.providerKey,
            environment = payment.environment,
            eventType = "REFUND_REQUESTED",
            status = RefundStatus.REQUESTED.name,
            summary = "Requested ${valid.amountIrt.toLong()} IRT refund: ${PaymentSanitizer.sanitizeText(reason, 120)}"
        )
        Result.success(refundId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.CREATE, "refunds")
        Result.failure(e)
    }

    suspend fun adminProcessRefund(
        refund: RefundRecord,
        newStatus: RefundStatus,
        adminNotes: String?,
        gateway: PaymentGateway
    ): Result<Unit> = runMutation("refunds/${refund.id}", OperationType.UPDATE) {
        val adminUid = requireUserId()
        val paymentRef = db.collection("payments").document(refund.paymentId)
        val paySnap = paymentRef.get().await()
        val payment = paySnap.toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: throw IllegalStateException("Linked payment not found.")

        var providerRefundRef: String? = refund.providerRefundRef
        if (newStatus == RefundStatus.COMPLETED && refund.status != RefundStatus.COMPLETED.name) {
            val unit = PaymentCurrencyUnit.valueOf(refund.currencyUnit)
            val result = gateway.requestRefund(
                PaymentRefundRequest(
                    paymentId = payment.id,
                    orderId = payment.orderId,
                    transactionId = payment.transactionId,
                    providerRefId = payment.providerRefId,
                    refundAmountIrt = refund.amountIrt,
                    refundProviderAmount = refund.providerAmount,
                    currencyUnit = unit,
                    reason = refund.reason,
                    idempotencyKey = "RFND-${refund.id}"
                )
            )
            when (result) {
                is PaymentRefundResult.Completed -> providerRefundRef = result.providerRefundRef
                is PaymentRefundResult.Pending -> providerRefundRef = result.providerRefundRef
                is PaymentRefundResult.Rejected -> throw IllegalStateException(result.message)
            }

            db.runTransaction { tx ->
                val curPay = tx.get(paymentRef)
                    .toObject(PaymentRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Payment missing.")
                val newRefunded = (curPay.refundedAmountIrt + refund.amountIrt).coerceAtMost(curPay.amountIrt)
                val fullRefund = newRefunded >= curPay.amountIrt
                val payStatus = if (fullRefund) PaymentStatus.REFUNDED.name else PaymentStatus.PARTIALLY_REFUNDED.name
                val orderPayStatus = if (fullRefund) "REFUNDED" else "PARTIALLY_REFUNDED"

                tx.update(
                    paymentRef,
                    mapOf(
                        "refundedAmountIrt" to newRefunded,
                        "status" to payStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    db.collection("orders").document(refund.orderId),
                    mapOf(
                        "paymentStatus" to orderPayStatus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    db.collection("refunds").document(refund.id),
                    mapOf(
                        "status" to RefundStatus.COMPLETED.name,
                        "processedByUid" to adminUid,
                        "providerRefundRef" to providerRefundRef,
                        "adminNotes" to adminNotes?.trim()?.take(500)?.ifBlank { null },
                        "updatedAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null } as Map<String, Any>
                )
            }.await()
        } else {
            val payload = mapOf(
                "status" to newStatus.name,
                "processedByUid" to adminUid,
                "adminNotes" to adminNotes?.trim()?.take(500)?.ifBlank { null },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("refunds").document(refund.id).update(payload as Map<String, Any>).await()
        }

        logPaymentEvent(
            paymentId = payment.id,
            orderId = payment.orderId,
            userId = payment.userId,
            transactionId = payment.transactionId,
            providerKey = payment.providerKey,
            environment = payment.environment,
            eventType = "REFUND_${newStatus.name}",
            status = newStatus.name,
            summary = "Admin refund decision ${newStatus.name} (${refund.amountIrt.toLong()} IRT) ref=${providerRefundRef ?: "—"}"
        )
    }

    private suspend fun logPaymentEvent(
        paymentId: String,
        orderId: String,
        userId: String,
        transactionId: String,
        providerKey: String,
        environment: String,
        eventType: String,
        status: String,
        summary: String
    ) {
        val actor = auth.currentUser?.uid ?: return
        val eventId = "evt_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
        val payload = mapOf(
            "paymentId" to paymentId,
            "orderId" to orderId,
            "userId" to userId,
            "actorUid" to actor,
            "transactionId" to transactionId,
            "providerKey" to providerKey,
            "environment" to environment,
            "eventType" to eventType.take(80),
            "status" to status.take(60),
            "payloadSummary" to PaymentSanitizer.sanitizeText(summary, 500),
            "createdAt" to FieldValue.serverTimestamp()
        )
        runCatching { db.collection("payment_events").document(eventId).set(payload).await() }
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
