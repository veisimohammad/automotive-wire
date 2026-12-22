package com.example

import com.example.data.payment.PaymentAmountConverter
import com.example.data.payment.PaymentCallbackPayload
import com.example.data.payment.PaymentCurrencyUnit
import com.example.data.payment.PaymentInitiationResult
import com.example.data.payment.PaymentRefundRequest
import com.example.data.payment.PaymentRefundResult
import com.example.data.payment.PaymentSanitizer
import com.example.data.payment.PaymentSessionRequest
import com.example.data.payment.PaymentVerificationRequest
import com.example.data.payment.PaymentVerificationResult
import com.example.data.payment.SandboxPaymentGateway
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentArchitectureTest {

    @Test
    fun converter_handlesIrtAndIrrMultipliers() {
        val irtResult = PaymentAmountConverter.irtToProviderAmount(
            amountIrt = 125_000.0,
            currencyUnit = PaymentCurrencyUnit.IRT
        )
        assertTrue(irtResult is PaymentAmountConverter.ConversionResult.Valid)
        val irtValid = irtResult as PaymentAmountConverter.ConversionResult.Valid
        assertEquals(125_000L, irtValid.providerAmount)
        assertEquals(PaymentCurrencyUnit.IRT, irtValid.currencyUnit)

        val irrResult = PaymentAmountConverter.irtToProviderAmount(
            amountIrt = 125_000.0,
            currencyUnit = PaymentCurrencyUnit.IRR
        )
        assertTrue(irrResult is PaymentAmountConverter.ConversionResult.Valid)
        val irrValid = irrResult as PaymentAmountConverter.ConversionResult.Valid
        assertEquals(1_250_000L, irrValid.providerAmount)
        assertEquals(PaymentCurrencyUnit.IRR, irrValid.currencyUnit)
    }

    @Test
    fun converter_rejectsInvalidAmountsAndWrongMultipliers() {
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(0.0, PaymentCurrencyUnit.IRT)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(-5000.0, PaymentCurrencyUnit.IRT)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(Double.NaN, PaymentCurrencyUnit.IRT)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
        // IRR MUST use multiplier 10.0
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(50_000.0, PaymentCurrencyUnit.IRR, irtMultiplier = 1.0)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
        // Below minimum
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(500.0, PaymentCurrencyUnit.IRT, minAmountProviderUnit = 1000L)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
        // Above maximum
        assertTrue(
            PaymentAmountConverter.irtToProviderAmount(2_000_000.0, PaymentCurrencyUnit.IRT, maxAmountProviderUnit = 1_000_000L)
                is PaymentAmountConverter.ConversionResult.Invalid
        )
    }

    @Test
    fun converter_validatesExactAmountAndCurrencyMatch() {
        assertTrue(PaymentAmountConverter.validateVerifiedAmount(100_000L, 100_000L, PaymentCurrencyUnit.IRT, "IRT"))
        assertFalse(PaymentAmountConverter.validateVerifiedAmount(100_000L, 99_999L, PaymentCurrencyUnit.IRT, "IRT"))
        assertFalse(PaymentAmountConverter.validateVerifiedAmount(100_000L, 100_000L, PaymentCurrencyUnit.IRR, "IRT"))
        assertFalse(PaymentAmountConverter.validateVerifiedAmount(100_000L, 100_000L, PaymentCurrencyUnit.IRR, null))
    }

    @Test
    fun sanitizer_redactsCardNumbersAndSecrets() {
        val redacted = PaymentSanitizer.sanitizeText("Card 6037-9975-1234-5678 failed")
        assertFalse(redacted.contains("6037"))
        assertTrue(redacted.contains("[REDACTED_CARD]"))

        val mapText = PaymentSanitizer.sanitizeMap(
            mapOf(
                "status" to "OK",
                "merchantSecret" to "TOP_SECRET_VALUE",
                "cvv2" to "123",
                "apiKey" to "abc"
            )
        )
        assertFalse(mapText.contains("TOP_SECRET_VALUE"))
        assertFalse(mapText.contains("123"))
        assertTrue(mapText.contains("merchantSecret=[REDACTED]"))
        assertTrue(mapText.contains("cvv2=[REDACTED]"))
        assertTrue(PaymentSanitizer.containsForbiddenCredentialField(listOf("providerKey", "merchantSecret")))
        assertFalse(PaymentSanitizer.containsForbiddenCredentialField(listOf("providerKey", "secretEnvVarName")))
    }

    @Test
    fun sandboxGateway_coversLifecycleBranchesAndIdempotency() = runBlocking {
        val gateway = SandboxPaymentGateway(currencyUnit = PaymentCurrencyUnit.IRR)
        val session = gateway.initiateSession(
            PaymentSessionRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                orderNumber = "AW-0001",
                transactionId = "TXN-0001",
                idempotencyKey = "IDEM-0001",
                amountIrt = 100_000.0,
                providerAmount = 1_000_000L,
                currencyUnit = PaymentCurrencyUnit.IRR,
                callbackUrl = "https://example.invalid/cb",
                description = "Test order"
            )
        )
        assertTrue(session is PaymentInitiationResult.SessionReady)
        val ready = session as PaymentInitiationResult.SessionReady

        // Verified success
        val ok = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                expectedProviderAmount = 1_000_000L,
                expectedCurrencyUnit = PaymentCurrencyUnit.IRR,
                sessionAuthority = ready.sessionAuthority,
                callback = PaymentCallbackPayload("TXN-0001", "ord_1", ready.sessionAuthority, "SUCCESS", 1_000_000L, "IRR"),
                isAlreadyVerified = false,
                isExpired = false
            )
        )
        assertTrue(ok is PaymentVerificationResult.Verified)
        val verified = ok as PaymentVerificationResult.Verified

        // Duplicate replay ignored
        val dup = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                expectedProviderAmount = 1_000_000L,
                expectedCurrencyUnit = PaymentCurrencyUnit.IRR,
                sessionAuthority = ready.sessionAuthority,
                callback = PaymentCallbackPayload("TXN-0001", "ord_1", ready.sessionAuthority, "SUCCESS", 1_000_000L, "IRR"),
                isAlreadyVerified = true,
                isExpired = false
            )
        )
        assertTrue(dup is PaymentVerificationResult.Duplicate)

        // Amount mismatch rejected
        val mismatch = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                expectedProviderAmount = 1_000_000L,
                expectedCurrencyUnit = PaymentCurrencyUnit.IRR,
                sessionAuthority = ready.sessionAuthority,
                callback = PaymentCallbackPayload("TXN-0001", "ord_1", ready.sessionAuthority, "SUCCESS", 500L, "IRR"),
                isAlreadyVerified = false,
                isExpired = false
            )
        )
        assertTrue(mismatch is PaymentVerificationResult.AmountMismatch)

        // Cancelled & Expired
        val cancelled = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                expectedProviderAmount = 1_000_000L,
                expectedCurrencyUnit = PaymentCurrencyUnit.IRR,
                sessionAuthority = ready.sessionAuthority,
                callback = PaymentCallbackPayload("TXN-0001", "ord_1", ready.sessionAuthority, "CANCELLED", 1_000_000L, "IRR"),
                isAlreadyVerified = false,
                isExpired = false
            )
        )
        assertTrue(cancelled is PaymentVerificationResult.Cancelled)

        val expired = gateway.verifyTransaction(
            PaymentVerificationRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                expectedProviderAmount = 1_000_000L,
                expectedCurrencyUnit = PaymentCurrencyUnit.IRR,
                sessionAuthority = ready.sessionAuthority,
                callback = PaymentCallbackPayload("TXN-0001", "ord_1", ready.sessionAuthority, "SUCCESS", 1_000_000L, "IRR"),
                isAlreadyVerified = false,
                isExpired = true
            )
        )
        assertTrue(expired is PaymentVerificationResult.Expired)

        // Refund
        val refund = gateway.requestRefund(
            PaymentRefundRequest(
                paymentId = "pay_1",
                orderId = "ord_1",
                transactionId = "TXN-0001",
                providerRefId = verified.providerRefId,
                refundAmountIrt = 100_000.0,
                refundProviderAmount = 1_000_000L,
                currencyUnit = PaymentCurrencyUnit.IRR,
                reason = "Customer requested cancellation",
                idempotencyKey = "RFND-1"
            )
        )
        assertTrue(refund is PaymentRefundResult.Completed)
    }
}
