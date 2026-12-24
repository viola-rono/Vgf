package com.telefam.forrum

import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.chat.PinBackupCrypto
import com.telefam.forrum.data.chat.QrCodeHelper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatsSecurityAndOfflineTest {

    @Test
    fun pinBackup_roundTrip_succeedsWithCorrectPin() {
        val sample = """{"messages":[{"id":"m1","text":"hello"}]}""".encodeToByteArray()
        val blob = PinBackupCrypto.encrypt("482910", sample, iterations = 100_000)
        val decrypted = PinBackupCrypto.decrypt("482910", blob)
        assertTrue(decrypted.isSuccess)
        assertArrayEquals(sample, decrypted.getOrNull())
    }

    @Test
    fun pinBackup_wrongPinOrTamper_failsAuthTag() {
        val sample = "secret-history".encodeToByteArray()
        val blob1 = PinBackupCrypto.encrypt("123456", sample, iterations = 100_000)
        val blob2 = PinBackupCrypto.encrypt("123456", sample, iterations = 100_000)
        assertNotEquals(blob1.saltB64, blob2.saltB64)
        assertTrue(PinBackupCrypto.decrypt("654321", blob1).isFailure)
        val tampered = blob1.copy(ciphertextB64 = blob1.ciphertextB64.reversed())
        assertTrue(PinBackupCrypto.decrypt("123456", tampered).isFailure)
    }

    @Test
    fun klipdropAllowlist_allowsOnlyTrustedHttpsHosts() {
        assertTrue(KlipdropRepository.isAllowedMediaUrl("https://static.klipy.com/stickers/hi.webp"))
        assertTrue(KlipdropRepository.isAllowedMediaUrl("https://open-mood-sticker-atlas.lovable.app/img/hi.gif"))
        assertFalse(KlipdropRepository.isAllowedMediaUrl("http://static.klipy.com/stickers/hi.webp"))
        assertFalse(KlipdropRepository.isAllowedMediaUrl("https://evil-klipy.com.attacker.org/x.gif"))
        assertFalse(KlipdropRepository.isAllowedMediaUrl("javascript:alert(1)"))
        assertFalse(KlipdropRepository.isAllowedMediaUrl(""))
    }

    @Test
    fun qrHandoff_ecdhEncryptedRoundTrip_andPayloadParsing() {
        val receiverKp = QrCodeHelper.generateEphemeralKeyPair()
        val receiverPub = QrCodeHelper.encodePublicKey(receiverKp)
        val qr = QrCodeHelper.buildQrPayload("token_1234567890abcdef", receiverPub)
        val parsed = QrCodeHelper.parseQrPayload(qr)
        assertNotNull(parsed)
        assertEquals("token_1234567890abcdef", parsed?.first)
        assertNull(QrCodeHelper.parseQrPayload("https://evil.example/link"))

        val history = """{"messages":[{"id":"1","text":"hi"}]}""".encodeToByteArray()
        val handoff = QrCodeHelper.encryptForPeer(receiverPub, history)
        val decrypted = QrCodeHelper.decryptFromPeer(receiverKp, handoff)
        assertTrue(decrypted.isSuccess)
        assertArrayEquals(history, decrypted.getOrNull())
    }
}
