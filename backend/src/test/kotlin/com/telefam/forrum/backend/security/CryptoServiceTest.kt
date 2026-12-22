package com.telefam.forrum.backend.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CryptoServiceTest {
    private val pepper = "0123456789abcdef0123456789abcdef".toByteArray()
    private val aesKey = ByteArray(32) { (it * 7 + 3).toByte() }
    private val crypto = CryptoService(pepper, aesKey)

    @Test
    fun otpCodeIsAlwaysSixDigits() {
        repeat(50) {
            val code = crypto.generateOtpCode()
            assertEquals(6, code.length)
            assertTrue(code.all { it.isDigit() })
        }
    }

    @Test
    fun aesGcmRoundTripsAndUsesFreshIv() {
        val phone = "+254712345678"
        val ct1 = crypto.encryptAtRest(phone)
        val ct2 = crypto.encryptAtRest(phone)
        assertFalse(ct1.contentEquals(ct2))
        assertEquals(phone, crypto.decryptAtRest(ct1))
        assertEquals(phone, crypto.decryptAtRest(ct2))
    }

    @Test
    fun otpHmacConstantTimeMatchesOnlyExactCode() {
        val salt = crypto.generateSaltHex()
        val phoneHash = crypto.hmacSha256Hex("phone:+254712345678")
        val stored = crypto.hashOtpCode(salt, phoneHash, "482910")
        assertTrue(crypto.constantTimeEqualsHex(stored, crypto.hashOtpCode(salt, phoneHash, "482910")))
        assertFalse(crypto.constantTimeEqualsHex(stored, crypto.hashOtpCode(salt, phoneHash, "482911")))
    }

    @Test
    fun masksPhoneAndEmailForSafeLogsAndUi() {
        val maskedPhone = crypto.maskPhone("+254712345678")
        assertNotEquals("+254712345678", maskedPhone)
        assertTrue(maskedPhone.contains("****"))

        val maskedEmail = crypto.maskEmail("developer@telefam.app")
        assertEquals("de***@telefam.app", maskedEmail)
    }
}
