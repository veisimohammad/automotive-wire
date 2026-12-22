package com.example.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Validates and normalizes Iranian mobile numbers (supports Persian/Arabic digits, +98, 0098, 98).
 * Canonical format: 09xxxxxxxxx
 */
object IranianMobileValidator {
    private val PERSIAN_DIGITS = "۰۱۲۳۴۵۶۷۸۹"
    private val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"
    private val CANONICAL_REGEX = Regex("^09\\d{9}$")

    fun normalize(raw: String): String? {
        val sb = StringBuilder()
        for (ch in raw.trim()) {
            val pIdx = PERSIAN_DIGITS.indexOf(ch)
            val aIdx = ARABIC_DIGITS.indexOf(ch)
            when {
                pIdx >= 0 -> sb.append(pIdx)
                aIdx >= 0 -> sb.append(aIdx)
                ch.isDigit() || ch == '+' -> sb.append(ch)
            }
        }
        var out = sb.toString()
        when {
            out.startsWith("+98") -> out = "0" + out.substring(3)
            out.startsWith("0098") -> out = "0" + out.substring(4)
            out.startsWith("98") && out.length == 12 -> out = "0" + out.substring(2)
        }
        return if (CANONICAL_REGEX.matches(out)) out else null
    }

    fun isValid(raw: String): Boolean = normalize(raw) != null
}

/**
 * Preserved guest checkout form state so switching to Login/Register never loses user input.
 */
data class DraftCheckoutInfo(
    val recipientName: String = "",
    val province: String = "",
    val city: String = "",
    val streetAddress: String = "",
    val postalCode: String = "",
    val recipientPhone: String = "",
    val notes: String = ""
) {
    fun formattedAddress(): String = buildString {
        if (recipientName.isNotBlank()) append(recipientName.trim())
        if (recipientPhone.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(recipientPhone.trim())
        }
        if (province.isNotBlank()) {
            if (isNotEmpty()) append(" • ")
            append(province.trim())
        }
        if (city.isNotBlank()) {
            if (isNotEmpty()) append("، ")
            append(city.trim())
        }
        if (streetAddress.isNotBlank()) {
            if (isNotEmpty()) append(" — ")
            append(streetAddress.trim())
        }
        if (postalCode.isNotBlank()) {
            if (isNotEmpty()) append(" (کد پستی: ")
            append(postalCode.trim())
            append(")")
        }
    }

    fun isCompleteForCheckout(): Boolean =
        recipientName.trim().length >= 2 &&
            province.trim().length >= 2 &&
            city.trim().length >= 2 &&
            streetAddress.trim().length >= 5 &&
            postalCode.filter { it.isDigit() }.length >= 5 &&
            IranianMobileValidator.isValid(recipientPhone)
}

data class CustomerProfileDto(
    val customerId: String,
    val firstName: String,
    val lastName: String,
    val mobile: String,
    val mobileVerified: Boolean,
    val email: String? = null,
    val role: String = "CUSTOMER"
) {
    val fullName: String get() = "$firstName $lastName".trim()
}

data class CustomerSessionState(
    val customer: CustomerProfileDto? = null,
    val csrfToken: String? = null,
    val cookieHeader: String? = null
) {
    val isAuthenticated: Boolean get() = customer != null && customer.mobileVerified
}

sealed class CustomerAuthResult<out T> {
    data class Success<T>(val data: T) : CustomerAuthResult<T>()
    data class Failure(val code: String, val message: String, val statusCode: Int = 0) : CustomerAuthResult<Nothing>()
}

data class OtpChallenge(
    val otpRequestId: String,
    val mobile: String,
    val message: String
)

/**
 * Real HTTP client targeting the standalone Node.js authentication backend (/backend/server.js).
 * Intentionally provides NO fake local login bypass: when baseUrl is blank (backend not deployed),
 * all requests fail explicitly with BACKEND_NOT_CONFIGURED.
 */
class CustomerAuthBackendClient(
    private val baseUrlProvider: () -> String = { "" },
    private val sessionStore: SecureSessionStore? = null
) {
    @Volatile
    private var sessionCookieHeader: String? = sessionStore?.readCookie()

    @Volatile
    private var csrfToken: String? = sessionStore?.readCsrfToken()

    private fun updateSessionCookie(value: String?) {
        sessionCookieHeader = value?.takeIf { it.isNotBlank() }
        sessionStore?.writeSession(sessionCookieHeader, csrfToken)
    }

    private fun updateCsrfToken(value: String?) {
        csrfToken = value?.takeIf { it.isNotBlank() }
        sessionStore?.writeSession(sessionCookieHeader, csrfToken)
    }

    fun clearLocalSession() {
        sessionCookieHeader = null
        csrfToken = null
        sessionStore?.clear()
    }

    suspend fun restoreSession(): CustomerAuthResult<CustomerSessionState> {
        return when (val result = getJson("/api/auth/me")) {
            is CustomerAuthResult.Success -> parseSession(result.data)
            is CustomerAuthResult.Failure -> {
                if (result.statusCode == 401 || result.code == "UNAUTHORIZED") clearLocalSession()
                result
            }
        }
    }

    suspend fun authenticatedGet(path: String): CustomerAuthResult<JSONObject> = getJson(path)

    suspend fun authenticatedPost(path: String, body: JSONObject): CustomerAuthResult<JSONObject> =
        postJson(path, body, includeCsrf = true)

    suspend fun authenticatedDelete(path: String): CustomerAuthResult<JSONObject> =
        requestJson("DELETE", path, JSONObject(), includeCsrf = true)

    private fun resolveBaseUrl(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        return raw.takeIf { it.startsWith("https://") || it.startsWith("http://127.0.0.1") || it.startsWith("http://10.0.2.2") }
    }

    suspend fun register(
        firstName: String,
        lastName: String,
        mobile: String,
        password: String,
        email: String?
    ): CustomerAuthResult<OtpChallenge> {
        val normalized = IranianMobileValidator.normalize(mobile)
            ?: return CustomerAuthResult.Failure("INVALID_MOBILE", "شماره موبایل معتبر نیست / Invalid Iranian mobile number")
        if (firstName.trim().length < 2) {
            return CustomerAuthResult.Failure("FIRST_NAME_REQUIRED", "نام الزامی است / First name is required")
        }
        if (lastName.trim().length < 2) {
            return CustomerAuthResult.Failure("LAST_NAME_REQUIRED", "نام خانوادگی الزامی است / Last name is required")
        }
        if (password.length < 8) {
            return CustomerAuthResult.Failure("WEAK_PASSWORD", "رمز عبور باید حداقل ۸ کاراکتر باشد / Password must be at least 8 characters")
        }
        val body = JSONObject().apply {
            put("firstName", firstName.trim())
            put("lastName", lastName.trim())
            put("mobile", normalized)
            put("password", password)
            if (!email.isNullOrBlank()) put("email", email.trim())
        }
        return when (val res = postJson("/api/auth/register", body)) {
            is CustomerAuthResult.Success -> {
                val reqId = res.data.optString("otpRequestId")
                val msg = res.data.optString("message", "OTP sent")
                CustomerAuthResult.Success(OtpChallenge(reqId, normalized, msg))
            }
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun verifyMobileOtp(
        mobile: String,
        otpRequestId: String,
        otpCode: String
    ): CustomerAuthResult<CustomerSessionState> {
        val normalized = IranianMobileValidator.normalize(mobile)
            ?: return CustomerAuthResult.Failure("INVALID_MOBILE", "Invalid Iranian mobile number")
        val body = JSONObject().apply {
            put("mobile", normalized)
            put("otpRequestId", otpRequestId)
            put("otpCode", otpCode.trim())
        }
        return when (val res = postJson("/api/auth/verify-otp", body)) {
            is CustomerAuthResult.Success -> parseSession(res.data)
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun login(mobile: String, password: String): CustomerAuthResult<CustomerSessionState> {
        val normalized = IranianMobileValidator.normalize(mobile)
            ?: return CustomerAuthResult.Failure("INVALID_MOBILE", "شماره موبایل معتبر نیست / Invalid Iranian mobile number")
        val body = JSONObject().apply {
            put("mobile", normalized)
            put("password", password)
        }
        return when (val res = postJson("/api/auth/login", body)) {
            is CustomerAuthResult.Success -> parseSession(res.data)
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun requestPasswordReset(mobile: String): CustomerAuthResult<OtpChallenge> {
        val normalized = IranianMobileValidator.normalize(mobile)
            ?: return CustomerAuthResult.Failure("INVALID_MOBILE", "Invalid Iranian mobile number")
        val body = JSONObject().apply { put("mobile", normalized) }
        return when (val res = postJson("/api/auth/forgot-password", body)) {
            is CustomerAuthResult.Success -> {
                val reqId = res.data.optString("otpRequestId")
                val msg = res.data.optString("message", "If the account exists, an OTP has been sent.")
                CustomerAuthResult.Success(OtpChallenge(reqId, normalized, msg))
            }
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun resetPassword(
        mobile: String,
        otpRequestId: String,
        otpCode: String,
        newPassword: String
    ): CustomerAuthResult<Unit> {
        val normalized = IranianMobileValidator.normalize(mobile)
            ?: return CustomerAuthResult.Failure("INVALID_MOBILE", "Invalid Iranian mobile number")
        if (newPassword.length < 8) {
            return CustomerAuthResult.Failure("WEAK_PASSWORD", "Password must be at least 8 characters")
        }
        val body = JSONObject().apply {
            put("mobile", normalized)
            put("otpRequestId", otpRequestId)
            put("otpCode", otpCode.trim())
            put("newPassword", newPassword)
        }
        return when (val res = postJson("/api/auth/reset-password", body)) {
            is CustomerAuthResult.Success -> {
                clearLocalSession()
                CustomerAuthResult.Success(Unit)
            }
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ): CustomerAuthResult<Unit> {
        if (newPassword.length < 8) {
            return CustomerAuthResult.Failure("WEAK_PASSWORD", "Password must be at least 8 characters")
        }
        val body = JSONObject().apply {
            put("currentPassword", currentPassword)
            put("newPassword", newPassword)
        }
        return when (val res = postJson("/api/auth/change-password", body, includeCsrf = true)) {
            is CustomerAuthResult.Success -> {
                sessionCookieHeader = null
                csrfToken = null
                CustomerAuthResult.Success(Unit)
            }
            is CustomerAuthResult.Failure -> res
        }
    }

    suspend fun logout(): CustomerAuthResult<Unit> {
        val res = postJson("/api/auth/logout", JSONObject(), includeCsrf = true)
        clearLocalSession()
        return when (res) {
            is CustomerAuthResult.Success -> CustomerAuthResult.Success(Unit)
            is CustomerAuthResult.Failure -> res
        }
    }

    private fun parseSession(json: JSONObject): CustomerAuthResult<CustomerSessionState> {
        val c = json.optJSONObject("customer")
            ?: return CustomerAuthResult.Failure("INVALID_RESPONSE", "Missing customer payload")
        val nextCsrf = json.optString("csrfToken").takeIf { it.isNotBlank() }
        if (nextCsrf != null) updateCsrfToken(nextCsrf)
        val dto = CustomerProfileDto(
            customerId = c.optString("customerId"),
            firstName = c.optString("firstName"),
            lastName = c.optString("lastName"),
            mobile = c.optString("mobile"),
            mobileVerified = c.optBoolean("mobileVerified", false),
            email = c.optString("email").takeIf { it.isNotBlank() && it != "null" },
            role = c.optString("role", "CUSTOMER")
        )
        return CustomerAuthResult.Success(
            CustomerSessionState(
                customer = dto,
                csrfToken = csrfToken,
                cookieHeader = sessionCookieHeader
            )
        )
    }

    private suspend fun postJson(
        path: String,
        body: JSONObject,
        includeCsrf: Boolean = false
    ): CustomerAuthResult<JSONObject> = requestJson("POST", path, body, includeCsrf)

    private suspend fun getJson(path: String): CustomerAuthResult<JSONObject> =
        requestJson("GET", path, JSONObject(), includeCsrf = false)

    private suspend fun requestJson(
        method: String,
        path: String,
        body: JSONObject,
        includeCsrf: Boolean
    ): CustomerAuthResult<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = resolveBaseUrl()
            ?: return@withContext CustomerAuthResult.Failure(
                code = "BACKEND_NOT_CONFIGURED",
                message = "سرور احراز هویت Node.js و سرویس پیامک (OTP) هنوز پیکربندی نشده‌اند. / Auth backend server URL is not configured yet."
            )
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = method != "GET"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                sessionCookieHeader?.let { setRequestProperty("Cookie", it) }
                if (includeCsrf) {
                    csrfToken?.let { setRequestProperty("X-CSRF-Token", it) }
                }
            }
            if (method != "GET") {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            }

            val code = conn.responseCode
            val setCookies = conn.headerFields["Set-Cookie"]
            if (!setCookies.isNullOrEmpty()) {
                val merged = setCookies.mapNotNull { it.substringBefore(";").takeIf { kv -> kv.contains("=") } }
                if (merged.any { it.substringAfter("=", "").isBlank() }) {
                    updateSessionCookie(null)
                } else if (merged.isNotEmpty()) {
                    updateSessionCookie(merged.joinToString("; "))
                }
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawText = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            val json = runCatching { JSONObject(rawText) }.getOrElse { JSONObject() }
            if (code in 200..299 && json.optBoolean("ok", true)) {
                CustomerAuthResult.Success(json)
            } else {
                val errCode = json.optString("error", "HTTP_$code")
                val errMsg = json.optString("message", errCode)
                if (code == 401) clearLocalSession()
                CustomerAuthResult.Failure(errCode, errMsg, code)
            }
        } catch (e: Exception) {
            CustomerAuthResult.Failure("NETWORK_ERROR", e.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }
}
