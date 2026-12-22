package com.example

import com.example.auth.DraftCheckoutInfo
import com.example.auth.IranianMobileValidator
import com.example.data.model.ALL_ORDER_STATUSES
import com.example.data.model.OrderStatusHistory
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerAuthAndTrackingTest {

    @Test
    fun normalizesAndValidatesIranianMobileNumbers() {
        assertEquals("09123456789", IranianMobileValidator.normalize("09123456789"))
        assertEquals("09123456789", IranianMobileValidator.normalize("+98 912 345 6789"))
        assertEquals("09123456789", IranianMobileValidator.normalize("00989123456789"))
        assertEquals("09123456789", IranianMobileValidator.normalize("۰۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("09351112233", IranianMobileValidator.normalize("٠٩٣٥١١١٢٢٣٣"))
        assertNull(IranianMobileValidator.normalize("02188776655"))
        assertNull(IranianMobileValidator.normalize("09123"))
        assertTrue(IranianMobileValidator.isValid("۰۹۱۲۳۴۵۶۷۸۹"))
        assertFalse(IranianMobileValidator.isValid("1234567890"))
    }

    @Test
    fun draftCheckoutValidatesIranianShippingAndPreservesAddress() {
        val incomplete = DraftCheckoutInfo(
            recipientName = "Ali Rezaei",
            province = "Tehran",
            city = "Tehran",
            streetAddress = "Valiasr St",
            postalCode = "123",
            recipientPhone = "0912"
        )
        assertFalse(incomplete.isCompleteForCheckout())

        val complete = incomplete.copy(
            postalCode = "1234567890",
            recipientPhone = "09123456789"
        )
        assertTrue(complete.isCompleteForCheckout())
        val formatted = complete.formattedAddress()
        assertNotNull(formatted)
        assertTrue(formatted.contains("Tehran"))
        assertTrue(formatted.contains("1234567890"))
        assertTrue(formatted.contains("09123456789"))
    }

    @Test
    fun allTenRequiredOrderStatusesAreDefined() {
        val required = setOf(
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
        assertEquals(required, ALL_ORDER_STATUSES.toSet())
        assertEquals(10, ALL_ORDER_STATUSES.size)
    }

    @Test
    fun orderStatusHistorySortsChronologically() {
        val h1 = OrderStatusHistory(id = "h1", orderId = "o1", newStatus = "PENDING_PAYMENT", createdAt = Timestamp(100, 0))
        val h2 = OrderStatusHistory(id = "h2", orderId = "o1", newStatus = "PAID", createdAt = Timestamp(200, 0))
        val h3 = OrderStatusHistory(id = "h3", orderId = "o1", newStatus = "SHIPPED", shippingCompany = "Post", trackingNumber = "IR-123", createdAt = Timestamp(300, 0))
        val sorted = listOf(h3, h1, h2).sortedBy { it.createdAt?.seconds ?: 0L }
        assertEquals(listOf("PENDING_PAYMENT", "PAID", "SHIPPED"), sorted.map { it.newStatus })
        assertEquals("IR-123", sorted.last().trackingNumber)
    }
}
