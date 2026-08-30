package com.example

import com.example.network.NetworkClient
import com.example.network.model.AuthResponseDto
import com.example.network.model.MembershipDto
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun testNullMembershipParsing() {
        val json = """
            {
                "accessToken": "test_access_token",
                "refreshToken": "test_refresh_token",
                "expiresIn": 900,
                "user": {
                    "id": "usr_123",
                    "email": "driver@rideboss.app",
                    "accountStatus": "PENDING_PAYMENT"
                },
                "device": {
                    "installationUuid": "dev_uuid_123",
                    "status": "AUTHORIZED"
                },
                "membership": null
            }
        """.trimIndent()

        val adapter = NetworkClient.moshi.adapter(AuthResponseDto::class.java)
        val result = adapter.fromJson(json)

        assertNotNull(result)
        assertNull(result?.membership)
    }

    @Test
    fun testActivePaidMembershipParsing() {
        val json = """
            {
                "status": "ACTIVE",
                "startDate": "2026-08-01T00:00:00.000Z",
                "expiryDate": "2026-09-01T00:00:00.000Z",
                "isActive": true,
                "daysRemaining": 30,
                "isLifetime": false
            }
        """.trimIndent()

        val adapter = NetworkClient.moshi.adapter(MembershipDto::class.java)
        val result = adapter.fromJson(json)

        assertNotNull(result)
        assertEquals("ACTIVE", result?.status)
        assertEquals("2026-08-01T00:00:00.000Z", result?.startDate)
        assertEquals("2026-09-01T00:00:00.000Z", result?.expiryDate)
        assertTrue(result?.isActive == true)
        assertEquals(30, result?.daysRemaining)
        assertEquals(false, result?.isLifetime)
    }

    @Test
    fun testLifetimeFreeMembershipParsing() {
        val json = """
            {
                "status": "ACTIVE",
                "startDate": "2026-08-01T10:00:00.000Z",
                "expiryDate": null,
                "isActive": true,
                "daysRemaining": 99999,
                "isLifetime": true
            }
        """.trimIndent()

        val adapter = NetworkClient.moshi.adapter(MembershipDto::class.java)
        val result = adapter.fromJson(json)

        assertNotNull(result)
        assertEquals("ACTIVE", result?.status)
        assertEquals("2026-08-01T10:00:00.000Z", result?.startDate)
        assertNull(result?.expiryDate)
        assertTrue(result?.isActive == true)
        assertTrue(result?.isLifetime == true)
    }

    @Test
    fun testLegacyMissingStartDateDoesNotCrash() {
        val json = """
            {
                "status": "EXPIRED",
                "expiryDate": "2026-08-20T00:00:00.000Z"
            }
        """.trimIndent()

        val adapter = NetworkClient.moshi.adapter(MembershipDto::class.java)
        val result = adapter.fromJson(json)

        assertNotNull(result)
        assertEquals("EXPIRED", result?.status)
        assertNull(result?.startDate)
        assertEquals("2026-08-20T00:00:00.000Z", result?.expiryDate)
        assertFalse(result?.isActive == true)
    }
}

