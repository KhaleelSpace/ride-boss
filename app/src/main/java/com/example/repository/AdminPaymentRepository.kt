package com.example.repository

import com.example.network.RideBossApi
import com.example.network.SessionManager
import com.example.network.model.AdminPaymentPageDto
import com.example.network.model.AdminPaymentTab
import com.example.network.model.ManualPaymentApprovalRequestDto
import com.example.network.model.ManualPaymentRejectRequestDto
import com.example.network.model.PaymentAdminAccessDto
import com.example.network.model.PaymentReconciliationDto
import com.example.network.model.RejectReasonPreset
import com.example.network.model.VerificationSourcePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AdminPaymentHttpException(
    val statusCode: Int,
    message: String
) : IllegalStateException(message)

class AdminPaymentRepository(
    private val sessionManager: SessionManager,
    private val api: RideBossApi
) {
    private fun bearerToken(): String = sessionManager.getAccessToken()
        ?.takeIf { it.isNotBlank() }
        ?.let { "Bearer $it" }
        ?: throw IllegalStateException("Sign in is required for admin payment review.")

    suspend fun getAccess(): Result<PaymentAdminAccessDto> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.getPaymentAdminAccess(bearerToken())
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw AdminPaymentHttpException(
                    response.code(),
                    body?.error?.message ?: "Admin payment access is not available for this account."
                )
            }
            body.data
        }
    }

    suspend fun getPayments(tab: AdminPaymentTab): Result<AdminPaymentPageDto> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.getAdminPayments(bearerToken(), tab.apiStatus, 50)
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw AdminPaymentHttpException(
                    response.code(),
                    body?.error?.message ?: "Unable to load payment requests."
                )
            }
            body.data
        }
    }

    suspend fun getReconciliation(orderId: String): Result<PaymentReconciliationDto> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.getAdminPaymentReconciliation(bearerToken(), orderId)
            val body = response.body()
            if (!response.isSuccessful || body?.success != true || body.data == null) {
                throw AdminPaymentHttpException(
                    response.code(),
                    body?.error?.message ?: "Unable to load reconciliation details."
                )
            }
            body.data
        }
    }

    suspend fun approve(
        orderId: String,
        verifiedReference: String,
        source: VerificationSourcePreset,
        independentlyConfirmed: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.approveAdminPayment(
                bearerToken(),
                orderId,
                ManualPaymentApprovalRequestDto(
                    verifiedReference = verifiedReference.trim(),
                    merchantRecordConfirmed = independentlyConfirmed,
                    verificationSource = source.apiValue
                )
            )
            val body = response.body()
            if (!response.isSuccessful || body?.success != true) {
                throw AdminPaymentHttpException(
                    response.code(),
                    body?.error?.message ?: "Payment approval was not saved."
                )
            }
        }
    }

    suspend fun reject(orderId: String, reason: RejectReasonPreset): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val response = api.rejectAdminPayment(
                bearerToken(),
                orderId,
                ManualPaymentRejectRequestDto(reason.apiValue)
            )
            val body = response.body()
            if (!response.isSuccessful || body?.success != true) {
                throw AdminPaymentHttpException(
                    response.code(),
                    body?.error?.message ?: "Payment rejection was not saved."
                )
            }
        }
    }
}
