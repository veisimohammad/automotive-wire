package com.example.data.payment

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class PaymentEnvironment { SANDBOX, PRODUCTION }

enum class PaymentCurrencyUnit(val defaultIrtMultiplier: Double) {
    IRT(1.0),
    IRR(10.0)
}

enum class PaymentStatus {
    INITIATED,
    PENDING_REDIRECT,
    CALLBACK_RECEIVED,
    VERIFIED,
    FAILED,
    CANCELLED,
    EXPIRED,
    DUPLICATE,
    PARTIALLY_REFUNDED,
    REFUNDED
}

enum class VerificationStatus {
    PENDING,
    VERIFIED,
    FAILED,
    MISMATCH,
    DUPLICATE,
    CANCELLED,
    EXPIRED
}

enum class RefundStatus {
    REQUESTED,
    APPROVED,
    PROCESSING,
    COMPLETED,
    REJECTED
}

/**
 * Non-secret payment provider configuration stored in `payment_providers`.
 * Merchant credentials and API keys MUST NEVER be stored in this document;
 * only `secretEnvVarName` references a backend environment variable / secret manager key.
 */
@Keep
@IgnoreExtraProperties
data class PaymentProviderConfig(
    @DocumentId val id: String = "",
    val providerKey: String = "",
    val displayNameFa: String = "",
    val displayNameEn: String = "",
    val merchantIdRef: String = "",
    val secretEnvVarName: String = "",
    val callbackUrl: String = "",
    val environment: String = PaymentEnvironment.SANDBOX.name,
    val currencyUnit: String = PaymentCurrencyUnit.IRT.name,
    val irtMultiplier: Double = 1.0,
    val minAmountProviderUnit: Long = 1000L,
    val maxAmountProviderUnit: Long = 500_000_000_000L,
    val enabled: Boolean = false,
    val verifiedForProduction: Boolean = false,
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentRecord(
    @DocumentId val id: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val userId: String = "",
    val transactionId: String = "",
    val idempotencyKey: String = "",
    val providerKey: String = "",
    val environment: String = PaymentEnvironment.SANDBOX.name,
    val status: String = PaymentStatus.INITIATED.name,
    val amountIrt: Double = 0.0,
    val currencyUnit: String = PaymentCurrencyUnit.IRT.name,
    val irtMultiplier: Double = 1.0,
    val providerAmount: Long = 0L,
    val refundedAmountIrt: Double = 0.0,
    val providerRefId: String? = null,
    val sessionAuthority: String? = null,
    val verificationStatus: String = VerificationStatus.PENDING.name,
    val verificationMessage: String? = null,
    val stockDeducted: Boolean = false,
    val expiresAtEpochMs: Long = 0L,
    val callbackReceivedAt: Timestamp? = null,
    val verifiedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentEventLog(
    @DocumentId val id: String = "",
    val paymentId: String = "",
    val orderId: String = "",
    val userId: String = "",
    val actorUid: String = "",
    val transactionId: String = "",
    val providerKey: String = "",
    val environment: String = PaymentEnvironment.SANDBOX.name,
    val eventType: String = "",
    val status: String = "",
    val payloadSummary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RefundRecord(
    @DocumentId val id: String = "",
    val paymentId: String = "",
    val orderId: String = "",
    val orderNumber: String = "",
    val userId: String = "",
    val transactionId: String = "",
    val amountIrt: Double = 0.0,
    val currencyUnit: String = PaymentCurrencyUnit.IRT.name,
    val providerAmount: Long = 0L,
    val reason: String = "",
    val status: String = RefundStatus.REQUESTED.name,
    val providerRefundRef: String? = null,
    val requestedByUid: String = "",
    val processedByUid: String? = null,
    val adminNotes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

/** Names of forbidden credential keys that must never appear in Firestore documents. */
val FORBIDDEN_CREDENTIAL_FIELD_NAMES = setOf(
    "secret",
    "apikey",
    "api_key",
    "merchantsecret",
    "merchant_secret",
    "privatekey",
    "private_key",
    "password",
    "token",
    "accesstoken",
    "access_token",
    "pin",
    "cvv",
    "cvv2",
    "pan",
    "cardnumber",
    "card_number"
)
