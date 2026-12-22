package com.example.data.payment

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * Provider-independent payment gateway contract.
 * Real production PSP implementations must live on a trusted server-side backend
 * (never calling merchant credentials directly from the Android client).
 */
interface PaymentGateway {
    val providerKey: String
    val environment: PaymentEnvironment
    val currencyUnit: PaymentCurrencyUnit
    val irtMultiplier: Double

    suspend fun initiateSession(request: PaymentSessionRequest): PaymentInitiationResult
    suspend fun verifyTransaction(request: PaymentVerificationRequest): PaymentVerificationResult
    suspend fun requestRefund(request: PaymentRefundRequest): PaymentRefundResult
}

data class PaymentSessionRequest(
    val paymentId: String,
    val orderId: String,
    val orderNumber: String,
    val transactionId: String,
    val idempotencyKey: String,
    val amountIrt: Double,
    val providerAmount: Long,
    val currencyUnit: PaymentCurrencyUnit,
    val callbackUrl: String,
    val description: String
)

sealed interface PaymentInitiationResult {
    data class SessionReady(
        val sessionAuthority: String,
        val checkoutUrl: String?,
        val expiresAtEpochMs: Long,
        val message: String
    ) : PaymentInitiationResult

    data class Rejected(
        val code: String,
        val message: String
    ) : PaymentInitiationResult
}

data class PaymentCallbackPayload(
    val transactionId: String,
    val orderId: String,
    val authority: String?,
    val statusParam: String?,
    val reportedAmount: Long?,
    val reportedCurrencyUnit: String?,
    val signature: String? = null,
    val rawParams: Map<String, String> = emptyMap()
)

data class PaymentVerificationRequest(
    val paymentId: String,
    val orderId: String,
    val transactionId: String,
    val expectedProviderAmount: Long,
    val expectedCurrencyUnit: PaymentCurrencyUnit,
    val sessionAuthority: String?,
    val callback: PaymentCallbackPayload,
    val isAlreadyVerified: Boolean,
    val isExpired: Boolean
)

sealed interface PaymentVerificationResult {
    data class Verified(
        val transactionId: String,
        val orderId: String,
        val providerRefId: String,
        val verifiedAmount: Long,
        val currencyUnit: PaymentCurrencyUnit,
        val message: String
    ) : PaymentVerificationResult

    data class Failed(val code: String, val message: String) : PaymentVerificationResult
    data class Cancelled(val message: String) : PaymentVerificationResult
    data class Expired(val message: String) : PaymentVerificationResult
    data class AmountMismatch(
        val expected: Long,
        val actual: Long,
        val expectedCurrency: String,
        val actualCurrency: String,
        val message: String
    ) : PaymentVerificationResult

    data class Duplicate(val message: String) : PaymentVerificationResult
    data class Error(val message: String) : PaymentVerificationResult
}

data class PaymentRefundRequest(
    val paymentId: String,
    val orderId: String,
    val transactionId: String,
    val providerRefId: String?,
    val refundAmountIrt: Double,
    val refundProviderAmount: Long,
    val currencyUnit: PaymentCurrencyUnit,
    val reason: String,
    val idempotencyKey: String
)

sealed interface PaymentRefundResult {
    data class Completed(val providerRefundRef: String, val message: String) : PaymentRefundResult
    data class Pending(val providerRefundRef: String?, val message: String) : PaymentRefundResult
    data class Rejected(val code: String, val message: String) : PaymentRefundResult
}

/**
 * Authoritative currency conversion and validation between store base currency (IRT)
 * and a payment provider's settlement unit (e.g. IRT x1 or IRR Rial x10).
 */
object PaymentAmountConverter {
    private val MAX_LONG_BD = BigDecimal.valueOf(Long.MAX_VALUE)

    sealed interface ConversionResult {
        data class Valid(
            val amountIrt: Double,
            val providerAmount: Long,
            val currencyUnit: PaymentCurrencyUnit,
            val multiplier: Double
        ) : ConversionResult

        data class Invalid(val reason: String) : ConversionResult
    }

    fun irtToProviderAmount(
        amountIrt: Double,
        currencyUnit: PaymentCurrencyUnit,
        irtMultiplier: Double = currencyUnit.defaultIrtMultiplier,
        minAmountProviderUnit: Long = 1000L,
        maxAmountProviderUnit: Long = 500_000_000_000L
    ): ConversionResult {
        if (!amountIrt.isFinite() || amountIrt <= 0.0) {
            return ConversionResult.Invalid("Payment amount in IRT must be a positive finite number.")
        }
        if (!irtMultiplier.isFinite() || irtMultiplier <= 0.0) {
            return ConversionResult.Invalid("Currency conversion multiplier must be greater than zero.")
        }
        if (currencyUnit == PaymentCurrencyUnit.IRT && irtMultiplier != 1.0) {
            return ConversionResult.Invalid("IRT provider unit requires multiplier = 1.0.")
        }
        if (currencyUnit == PaymentCurrencyUnit.IRR && irtMultiplier != 10.0) {
            return ConversionResult.Invalid("IRR (Iranian Rial) provider unit requires multiplier = 10.0.")
        }

        return try {
            val scaled = BigDecimal.valueOf(amountIrt)
                .multiply(BigDecimal.valueOf(irtMultiplier))
                .setScale(0, RoundingMode.HALF_UP)

            if (scaled <= BigDecimal.ZERO) {
                return ConversionResult.Invalid("Converted provider amount must be greater than zero.")
            }
            if (scaled > MAX_LONG_BD) {
                return ConversionResult.Invalid("Converted provider amount overflows integer range.")
            }
            val providerAmount = scaled.longValueExact()
            if (providerAmount < minAmountProviderUnit) {
                return ConversionResult.Invalid(
                    "Amount $providerAmount ${currencyUnit.name} is below provider minimum $minAmountProviderUnit ${currencyUnit.name}."
                )
            }
            if (providerAmount > maxAmountProviderUnit) {
                return ConversionResult.Invalid(
                    "Amount $providerAmount ${currencyUnit.name} exceeds provider maximum $maxAmountProviderUnit ${currencyUnit.name}."
                )
            }
            ConversionResult.Valid(
                amountIrt = amountIrt,
                providerAmount = providerAmount,
                currencyUnit = currencyUnit,
                multiplier = irtMultiplier
            )
        } catch (_: ArithmeticException) {
            ConversionResult.Invalid("Failed to convert amount safely.")
        }
    }

    fun validateVerifiedAmount(
        expectedAmount: Long,
        actualAmount: Long,
        expectedCurrency: PaymentCurrencyUnit,
        actualCurrency: String?
    ): Boolean {
        if (actualCurrency == null || !actualCurrency.equals(expectedCurrency.name, ignoreCase = true)) {
            return false
        }
        return expectedAmount > 0L && expectedAmount == actualAmount
    }
}

/**
 * Strips any potential PAN, CVV, PIN, token, password, or merchant secret values
 * before writing payment events or diagnostics.
 */
object PaymentSanitizer {
    private val CARD_NUMBER_REGEX = Regex("\\b(?:\\d[ -]?){13,19}\\b")
    private val SENSITIVE_KEY_REGEX = Regex(
        "(?i)(secret|apikey|api_key|token|password|passwd|pin|cvv|cvv2|cvc|pan|card|track|authorization|bearer)"
    )

    fun sanitizeText(input: String, maxLen: Int = 500): String {
        val redactedCards = CARD_NUMBER_REGEX.replace(input) { "[REDACTED_CARD]" }
        return redactedCards.trim().take(maxLen)
    }

    fun sanitizeMap(params: Map<String, String>): String {
        if (params.isEmpty()) return ""
        return params.entries
            .take(12)
            .joinToString(", ") { (k, v) ->
                if (SENSITIVE_KEY_REGEX.containsMatchIn(k)) {
                    "$k=[REDACTED]"
                } else {
                    "$k=${sanitizeText(v, 60)}"
                }
            }
            .take(500)
    }

    fun containsForbiddenCredentialField(fieldNames: Collection<String>): Boolean =
        fieldNames.any { it.lowercase() in FORBIDDEN_CREDENTIAL_FIELD_NAMES }
}

/**
 * Explicit SANDBOX-only payment gateway simulator for safe lifecycle verification.
 * Does NOT connect to any external PSP endpoint and does NOT contain real credentials.
 */
class SandboxPaymentGateway(
    override val providerKey: String = "sandbox_irt",
    override val currencyUnit: PaymentCurrencyUnit = PaymentCurrencyUnit.IRT,
    override val irtMultiplier: Double = currencyUnit.defaultIrtMultiplier,
    private val sessionTtlMs: Long = 15L * 60L * 1000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : PaymentGateway {

    override val environment: PaymentEnvironment = PaymentEnvironment.SANDBOX

    override suspend fun initiateSession(request: PaymentSessionRequest): PaymentInitiationResult {
        if (request.providerAmount <= 0L) {
            return PaymentInitiationResult.Rejected("INVALID_AMOUNT", "Sandbox session requires positive amount.")
        }
        val authority = "SBX-AUTH-${UUID.randomUUID().toString().take(12).uppercase()}"
        val expiresAt = clockMs() + sessionTtlMs
        return PaymentInitiationResult.SessionReady(
            sessionAuthority = authority,
            checkoutUrl = null, // No invented external PSP URL; handled in-app sandbox sheet
            expiresAtEpochMs = expiresAt,
            message = "SANDBOX session initialized (no real charge)."
        )
    }

    override suspend fun verifyTransaction(request: PaymentVerificationRequest): PaymentVerificationResult {
        if (request.isAlreadyVerified) {
            return PaymentVerificationResult.Duplicate("Transaction already verified; ignored duplicate callback.")
        }
        if (request.isExpired) {
            return PaymentVerificationResult.Expired("Payment session expired before verification.")
        }
        if (request.callback.transactionId != request.transactionId || request.callback.orderId != request.orderId) {
            return PaymentVerificationResult.Failed(
                code = "IDENTIFIER_MISMATCH",
                message = "Callback transactionId/orderId did not match expected payment record."
            )
        }
        if (!request.sessionAuthority.isNullOrBlank() &&
            !request.callback.authority.isNullOrBlank() &&
            request.sessionAuthority != request.callback.authority
        ) {
            return PaymentVerificationResult.Failed(
                code = "AUTHORITY_MISMATCH",
                message = "Session authority mismatch during sandbox verification."
            )
        }

        val outcome = request.callback.statusParam?.uppercase() ?: "FAILED"
        if (outcome == "CANCELLED") {
            return PaymentVerificationResult.Cancelled("Customer cancelled payment in sandbox checkout.")
        }
        if (outcome == "EXPIRED") {
            return PaymentVerificationResult.Expired("Sandbox session marked as expired.")
        }
        if (outcome == "FAILED") {
            return PaymentVerificationResult.Failed("PROVIDER_DECLINED", "Sandbox simulated declined transaction.")
        }
        if (outcome == "AMOUNT_MISMATCH") {
            val badAmount = (request.expectedProviderAmount - 100L).coerceAtLeast(1L)
            return PaymentVerificationResult.AmountMismatch(
                expected = request.expectedProviderAmount,
                actual = badAmount,
                expectedCurrency = request.expectedCurrencyUnit.name,
                actualCurrency = request.callback.reportedCurrencyUnit ?: request.expectedCurrencyUnit.name,
                message = "Sandbox amount mismatch: expected ${request.expectedProviderAmount}, received $badAmount."
            )
        }
        if (outcome != "SUCCESS") {
            return PaymentVerificationResult.Failed("UNKNOWN_STATUS", "Unrecognized sandbox callback status: $outcome")
        }

        val reportedAmount = request.callback.reportedAmount ?: -1L
        val reportedCurrency = request.callback.reportedCurrencyUnit
        if (!PaymentAmountConverter.validateVerifiedAmount(
                expectedAmount = request.expectedProviderAmount,
                actualAmount = reportedAmount,
                expectedCurrency = request.expectedCurrencyUnit,
                actualCurrency = reportedCurrency
            )
        ) {
            return PaymentVerificationResult.AmountMismatch(
                expected = request.expectedProviderAmount,
                actual = reportedAmount,
                expectedCurrency = request.expectedCurrencyUnit.name,
                actualCurrency = reportedCurrency ?: "MISSING",
                message = "Verification rejected: amount or currency unit mismatch."
            )
        }

        val refId = "SBX-REF-${request.transactionId.takeLast(8).uppercase()}"
        return PaymentVerificationResult.Verified(
            transactionId = request.transactionId,
            orderId = request.orderId,
            providerRefId = refId,
            verifiedAmount = reportedAmount,
            currencyUnit = request.expectedCurrencyUnit,
            message = "SANDBOX transaction verified successfully (simulated)."
        )
    }

    override suspend fun requestRefund(request: PaymentRefundRequest): PaymentRefundResult {
        if (request.refundProviderAmount <= 0L) {
            return PaymentRefundResult.Rejected("INVALID_AMOUNT", "Refund amount must be greater than zero.")
        }
        if (request.providerRefId.isNullOrBlank()) {
            return PaymentRefundResult.Rejected("MISSING_REF", "Cannot refund unverified payment without providerRefId.")
        }
        val ref = "SBX-RFND-${UUID.randomUUID().toString().take(8).uppercase()}"
        return PaymentRefundResult.Completed(
            providerRefundRef = ref,
            message = "SANDBOX refund completed (no real funds moved)."
        )
    }
}
