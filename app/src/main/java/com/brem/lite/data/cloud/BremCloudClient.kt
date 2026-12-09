package com.brem.lite.data.cloud

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.brem.lite.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BremCloudSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val userId: String,
    val email: String?
)

class BremCloudException(message: String, val httpCode: Int? = null) : Exception(message)

/**
 * Small REST client for Supabase Auth and BREM Edge Functions.
 * Only the publishable key is placed in the Android app. The service-role secret stays
 * exclusively in Supabase Edge Function secrets.
 */
class BremCloudClient(context: Context) {
    private val appContext = context.applicationContext
    private val http = OkHttpClient()
    private val vault = SessionVault(appContext)
    private val baseUrl = BuildConfig.BREM_SUPABASE_URL.trimEnd('/')
    private val publishableKey = BuildConfig.BREM_SUPABASE_PUBLISHABLE_KEY
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    val isConfigured: Boolean
        get() = baseUrl.startsWith("https://") && publishableKey.isNotBlank()

    fun googleOAuthUrl(): String {
        requireConfigured()
        val redirect = java.net.URLEncoder.encode("brem-lite://auth/callback", "UTF-8")
        return "$baseUrl/auth/v1/authorize?provider=google&redirect_to=$redirect"
    }

    suspend fun completeGoogleOAuthCallback(callbackUrl: String): BremCloudSession {
        requireConfigured()
        val uri = Uri.parse(callbackUrl)
        if (uri.scheme != "brem-lite" || uri.host != "auth" || uri.path != "/callback") {
            throw BremCloudException("Google login callback si sahihi.")
        }
        val values = uri.fragment.orEmpty().split("&").mapNotNull { part ->
            val pair = part.split("=", limit = 2)
            if (pair.size == 2) Uri.decode(pair[0]) to Uri.decode(pair[1]) else null
        }.toMap()
        val access = values["access_token"].orEmpty()
        val refresh = values["refresh_token"].orEmpty()
        if (access.isBlank() || refresh.isBlank()) {
            throw BremCloudException(values["error_description"] ?: values["error"] ?: "Google login haikukamilika.")
        }
        val user = request("GET", "/auth/v1/user", accessToken = access)
        return saveSession(JSONObject().put("access_token", access).put("refresh_token", refresh)
            .put("expires_in", values["expires_in"]?.toLongOrNull() ?: 3600L).put("user", user))
    }

    suspend fun registerLender(email: String, password: String, fullName: String): JSONObject {
        requireConfigured()
        require(email.contains("@")) { "Weka email sahihi." }
        require(password.length >= 8) { "Password lazima iwe na angalau herufi 8." }
        require(fullName.trim().length >= 2) { "Weka jina lako kamili." }
        val result = request(
            method = "POST",
            path = "/auth/v1/signup",
            body = JSONObject()
                .put("email", email.trim())
                .put("password", password)
                .put("data", JSONObject().put("full_name", fullName.trim()))
        )
        saveSessionIfPresent(result)
        return result
    }

    suspend fun signInLender(email: String, password: String): BremCloudSession {
        requireConfigured()
        val result = request(
            method = "POST",
            path = "/auth/v1/token?grant_type=password",
            body = JSONObject().put("email", email.trim()).put("password", password)
        )
        return saveSession(result)
    }

    suspend fun signInCustomer(customerCode: String, password: String): BremCloudSession {
        requireConfigured()
        val code = customerCode.trim().uppercase()
        require(code.matches(Regex("BRM-[A-F0-9]{8}"))) { "Weka Customer ID sahihi ya BREM." }
        val internalEmail = code.lowercase() + "@accounts.brem.invalid"
        val result = request(
            method = "POST",
            path = "/auth/v1/token?grant_type=password",
            body = JSONObject().put("email", internalEmail).put("password", password)
        )
        return saveSession(result)
    }

    suspend fun activateCustomerInvite(token: String, password: String): Pair<String, BremCloudSession> {
        requireConfigured()
        require(token.matches(Regex("[a-f0-9]{64}"))) { "Link ya mwaliko si sahihi." }
        require(password.length >= 8) { "Password iwe na angalau herufi 8." }
        val activated = request(
            method = "POST",
            path = "/functions/v1/accept-customer-invite",
            body = JSONObject().put("token", token).put("password", password)
        )
        val customerCode = activated.optString("customer_code")
        if (customerCode.isBlank()) throw BremCloudException("Akaunti haikufunguliwa. Jaribu tena.")
        // If sign-in fails after activation, the customer can still sign in manually with ID/password.
        return customerCode to signInCustomer(customerCode, password)
    }

    suspend fun createCustomerInvite(fullName: String, phone: String): JSONObject {
        val session = requireSession()
        return request(
            method = "POST",
            path = "/functions/v1/create-customer-invite",
            body = JSONObject().put("full_name", fullName.trim()).put("phone", phone.trim()),
            accessToken = session.accessToken
        )
    }

    suspend fun createLoanOffer(
        cloudCustomerId: String,
        principalMinor: Long,
        monthlyInterestBasisPoints: Int,
        termValue: Int,
        termUnit: String,
        disbursementMethod: String,
        serviceProviderPhone: String,
        notes: String
    ): JSONObject {
        val session = requireSession()
        return request(
            method = "POST",
            path = "/functions/v1/create-loan-offer",
            body = JSONObject()
                .put("customer_id", cloudCustomerId)
                .put("principal_minor", principalMinor)
                .put("monthly_interest_basis_points", monthlyInterestBasisPoints)
                .put("term_value", termValue)
                .put("term_unit", termUnit)
                .put("disbursement_method", disbursementMethod)
                .put("service_provider_phone", serviceProviderPhone)
                .put("notes", notes),
            accessToken = session.accessToken
        )
    }

    suspend fun respondToLoanOffer(
        loanId: String,
        accept: Boolean,
        note: String = "",
        acceptedTermsHash: String = "",
        reviewedTerms: Boolean = false,
        confirmedReceivedAmount: Boolean = false
    ): JSONObject {
        val session = requireSession()
        val body = JSONObject()
            .put("loan_id", loanId)
            .put("decision", if (accept) "ACCEPT" else "DECLINE")
            .put("note", note)
        if (accept) {
            body.put("accepted_terms_hash", acceptedTermsHash)
                .put("reviewed_terms", reviewedTerms)
                .put("confirmed_received_amount", confirmedReceivedAmount)
        }
        return request(
            method = "POST",
            path = "/functions/v1/respond-loan-offer",
            body = body,
            accessToken = session.accessToken
        )
    }


    suspend fun submitRepaymentReport(
        loanId: String,
        amountMinor: Long,
        paidAtIso: String,
        paymentMethod: String,
        transactionReference: String = "",
        note: String = "",
        clientRequestId: String = java.util.UUID.randomUUID().toString()
    ): JSONObject {
        require(amountMinor > 0) { "Kiasi cha malipo lazima kiwe zaidi ya sifuri." }
        val session = requireSession()
        return request(
            method = "POST",
            path = "/functions/v1/submit-repayment-report",
            body = JSONObject()
                .put("loan_id", loanId)
                .put("amount_minor", amountMinor)
                .put("reported_paid_at", paidAtIso)
                .put("payment_method", paymentMethod)
                .put("transaction_reference", transactionReference)
                .put("note", note)
                .put("client_request_id", clientRequestId),
            accessToken = session.accessToken
        )
    }

    suspend fun reviewRepaymentReport(
        reportId: String,
        confirm: Boolean,
        reviewerNote: String = ""
    ): JSONObject {
        val session = requireSession()
        return request(
            method = "POST",
            path = "/functions/v1/review-repayment-report",
            body = JSONObject()
                .put("report_id", reportId)
                .put("decision", if (confirm) "CONFIRMED" else "DECLINED")
                .put("reviewer_note", reviewerNote),
            accessToken = session.accessToken
        )
    }

    suspend fun recordLenderRepayment(
        loanId: String,
        amountMinor: Long,
        paidAtIso: String,
        paymentMethod: String,
        transactionReference: String = "",
        note: String = "",
        clientRequestId: String = java.util.UUID.randomUUID().toString()
    ): JSONObject {
        require(amountMinor > 0) { "Kiasi cha malipo lazima kiwe zaidi ya sifuri." }
        val session = requireSession()
        return request(
            method = "POST",
            path = "/functions/v1/record-lender-repayment",
            body = JSONObject()
                .put("loan_id", loanId)
                .put("amount_minor", amountMinor)
                .put("paid_at", paidAtIso)
                .put("payment_method", paymentMethod)
                .put("transaction_reference", transactionReference)
                .put("note", note)
                .put("client_request_id", clientRequestId),
            accessToken = session.accessToken
        )
    }

    suspend fun lenderRepaymentReports(): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_repayment_reports?select=id,loan_id,customer_id,amount_minor,reported_paid_at,payment_method,transaction_reference,note,status,submitted_at,reviewed_at,reviewer_note&order=reported_paid_at.desc,id.desc",
            session.accessToken
        )
    }

    suspend fun lenderPendingRepaymentReports(): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_repayment_reports?select=id,loan_id,customer_id,amount_minor,reported_paid_at,payment_method,transaction_reference,note,status,submitted_at&status=eq.PENDING&order=submitted_at.asc,id.asc",
            session.accessToken
        )
    }

    suspend fun repaymentHistoryForLoan(loanId: String): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_repayment_reports?select=id,loan_id,customer_id,amount_minor,reported_paid_at,payment_method,transaction_reference,note,status,submitted_at,reviewed_at,reviewer_note&loan_id=eq.$loanId&order=reported_paid_at.desc,id.desc",
            session.accessToken
        )
    }

    suspend fun customerAccount(): JSONObject {
        val session = requireSession()
        val rows = requestArray(
            "/rest/v1/brem_customers?select=id,customer_code,full_name,phone&auth_user_id=eq.${session.userId}&limit=1",
            session.accessToken
        )
        return rows.optJSONObject(0) ?: throw BremCloudException("Akaunti hii haijaunganishwa na rekodi ya mteja.")
    }

    suspend fun customerLoanOffers(customerId: String): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_loan_offers?select=id,status,terms_snapshot,terms_hash,created_at,responded_at&customer_id=eq.$customerId&order=created_at.desc,id.desc",
            session.accessToken
        )
    }

    suspend fun customerLoanRepaymentReports(loanId: String): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_repayment_reports?select=amount_minor,status&loan_id=eq.$loanId",
            session.accessToken
        )
    }

    suspend fun lenderCustomers(): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_customers?select=id,customer_code,full_name,phone,created_at&order=created_at.desc,id.desc",
            session.accessToken
        )
    }

    suspend fun lenderLoanOffers(): JSONArray {
        val session = requireSession()
        return requestArray(
            "/rest/v1/brem_loan_offers?select=id,customer_id,status,terms_snapshot,created_at,responded_at,customer_response_note&order=created_at.desc,id.desc",
            session.accessToken
        )
    }

    suspend fun inviteCustomerFromLocalRecord(fullName: String, phone: String): JSONObject =
        createCustomerInvite(fullName, phone)

    suspend fun currentUser(): JSONObject {
        val session = requireSession()
        return request("GET", "/auth/v1/user", accessToken = session.accessToken)
    }

    /** Reads the encrypted cached account ID without requiring a network refresh. */
    fun cachedSessionUserId(): String? = vault.read()?.optString("user_id")?.takeIf { it.isNotBlank() }

    /** Stable authenticated account ID used to scope device-local queued actions. */
    suspend fun currentSessionUserId(): String = requireSession().userId

    /** Checks lender membership through the authenticated user's own RLS-protected profile row. */
    suspend fun hasLenderProfile(): Boolean {
        val session = requireSession()
        val rows = requestArray(
            "/rest/v1/brem_lenders?select=user_id&user_id=eq.${session.userId}&limit=1",
            session.accessToken
        )
        return rows.length() > 0
    }


    suspend fun refreshSessionIfNeeded(): BremCloudSession? {
        val saved = vault.read() ?: return null
        val expiry = saved.optLong("expires_at", 0L)
        if (expiry > System.currentTimeMillis() / 1000 + 60) return sessionFrom(saved)
        val refresh = saved.optString("refresh_token")
        if (refresh.isBlank()) {
            vault.clear()
            return null
        }
        return try {
            val refreshed = request(
                method = "POST",
                path = "/auth/v1/token?grant_type=refresh_token",
                body = JSONObject().put("refresh_token", refresh)
            )
            saveSession(refreshed)
        } catch (error: BremCloudException) {
            // Only discard a refresh token when the server explicitly rejects it.
            // Network/server failures must preserve the session for offline retry.
            if (error.httpCode == 400 || error.httpCode == 401) {
                vault.clear()
                null
            } else {
                throw error
            }
        }
    }

    suspend fun signOut() {
        val session = vault.read()
        if (session != null) {
            runCatching {
                request("POST", "/auth/v1/logout", accessToken = session.optString("access_token"))
            }
        }
        vault.clear()
    }

    private suspend fun requireSession(): BremCloudSession =
        refreshSessionIfNeeded() ?: throw BremCloudException("Ingia kwanza kwenye akaunti yako ya BREM.")

    private fun requireConfigured() {
        if (!isConfigured) throw BremCloudException(
            "BREM Cloud bado haijaunganishwa. Weka BREM_SUPABASE_URL na BREM_SUPABASE_PUBLISHABLE_KEY kwenye build configuration."
        )
    }

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        accessToken: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        requireConfigured()
        val builder = Request.Builder()
            .url(baseUrl + path)
            .header("apikey", publishableKey)
            .header("Accept", "application/json")
        if (!accessToken.isNullOrBlank()) builder.header("Authorization", "Bearer $accessToken")
        val requestBody = body?.toString()?.toRequestBody(jsonType)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "{}".toRequestBody(jsonType))
            else -> throw IllegalArgumentException("Unsupported request method.")
        }
        http.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val parsed = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
            if (!response.isSuccessful) {
                val message = parsed.optString("msg")
                    .ifBlank { parsed.optString("message") }
                    .ifBlank { parsed.optString("error_description") }
                    .ifBlank { parsed.optString("error") }
                    .ifBlank { "Ombi halikufanikiwa. Hakiki taarifa kisha jaribu tena." }
                throw BremCloudException(message, response.code)
            }
            if (raw.isBlank()) JSONObject() else parsed
        }
    }


    /**
     * Reads a PostgREST array in bounded pages. The server's configured row cap can
     * be lower than the requested range, so use Content-Range when available and
     * keep requesting while a full page is returned.
     */
    private suspend fun requestArray(path: String, accessToken: String): JSONArray = withContext(Dispatchers.IO) {
        requireConfigured()
        val combined = JSONArray()
        val pageSize = 500
        var offset = 0
        var expectedTotal: Int? = null

        while (expectedTotal == null || offset < expectedTotal) {
            val request = Request.Builder()
                .url(baseUrl + path)
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .header("Range-Unit", "items")
                .header("Range", "$offset-${offset + pageSize - 1}")
                .get()
                .build()

            val page = http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val parsed = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                    val message = parsed.optString("message").ifBlank { parsed.optString("error") }
                        .ifBlank { "Imeshindikana kupata taarifa za akaunti." }
                    throw BremCloudException(message, response.code)
                }
                val total = response.header("Content-Range")
                    ?.substringAfterLast('/')
                    ?.toIntOrNull()
                if (total != null) expectedTotal = total
                JSONArray(raw)
            }

            for (index in 0 until page.length()) {
                combined.put(page.get(index))
            }

            if (page.length() == 0) break
            offset += page.length()
            // If the server omits the total count, request one more page even after
            // a short response: a configured server row cap may have truncated it.
        }
        combined
    }

    private fun saveSessionIfPresent(result: JSONObject) {
        if (result.has("access_token") && result.has("refresh_token")) saveSession(result)
    }

    private fun saveSession(result: JSONObject): BremCloudSession {
        val access = result.optString("access_token")
        val refresh = result.optString("refresh_token")
        val user = result.optJSONObject("user")
        if (access.isBlank() || refresh.isBlank() || user == null) {
            throw BremCloudException("Akaunti imetengenezwa. Kagua email yako ikiwa uthibitisho wa email umewezeshwa, kisha ingia.")
        }
        val expiresAt = result.optLong("expires_at").takeIf { it > 0 }
            ?: (System.currentTimeMillis() / 1000 + result.optLong("expires_in", 3600))
        val saved = JSONObject()
            .put("access_token", access)
            .put("refresh_token", refresh)
            .put("expires_at", expiresAt)
            .put("user_id", user.optString("id"))
            .put("email", user.optString("email"))
        vault.write(saved)
        return sessionFrom(saved)
    }

    private fun sessionFrom(value: JSONObject) = BremCloudSession(
        accessToken = value.optString("access_token"),
        refreshToken = value.optString("refresh_token"),
        expiresAtEpochSeconds = value.optLong("expires_at"),
        userId = value.optString("user_id"),
        email = value.optString("email").ifBlank { null }
    )
}

private class SessionVault(context: Context) {
    private val preferences = context.getSharedPreferences("brem_cloud_session", Context.MODE_PRIVATE)
    private val alias = "brem_cloud_session_aes_gcm"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun write(value: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toString().toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + encrypted
        preferences.edit().putString("encrypted_session", Base64.encodeToString(payload, Base64.NO_WRAP)).apply()
    }

    fun read(): JSONObject? {
        val encoded = preferences.getString("encrypted_session", null) ?: return null
        return try {
            val payload = Base64.decode(encoded, Base64.NO_WRAP)
            require(payload.size > 12)
            val iv = payload.copyOfRange(0, 12)
            val ciphertext = payload.copyOfRange(12, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            JSONObject(String(cipher.doFinal(ciphertext), Charsets.UTF_8))
        } catch (_: Exception) {
            clear()
            null
        }
    }

    fun clear() {
        preferences.edit().remove("encrypted_session").apply()
    }
}