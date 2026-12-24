package com.telefam.forrum.data.chat

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Generates QR code bitmaps for Linked Devices and provides ephemeral ECDH-P256 + AES-256-GCM
 * encrypted handoff so chat history transfers end-to-end encrypted without server visibility.
 */
object QrCodeHelper {
    private const val NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private val random = SecureRandom()

    data class EphemeralHandoffPayload(
        val primaryPublicKeyB64: String,
        val nonceB64: String,
        val ciphertextB64: String
    )

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    fun generateEphemeralKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), random)
        return gen.generateKeyPair()
    }

    fun encodePublicKey(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    fun encryptForPeer(peerPublicKeyB64: String, plaintext: ByteArray): EphemeralHandoffPayload {
        val localPair = generateEphemeralKeyPair()
        val peerPubBytes = Base64.getDecoder().decode(peerPublicKeyB64)
        val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerPubBytes))
        val sharedKey = deriveAesKey(localPair, peerPub)
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(sharedKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            val ct = cipher.doFinal(plaintext)
            return EphemeralHandoffPayload(
                primaryPublicKeyB64 = encodePublicKey(localPair),
                nonceB64 = Base64.getEncoder().encodeToString(nonce),
                ciphertextB64 = Base64.getEncoder().encodeToString(ct)
            )
        } finally {
            sharedKey.fill(0)
        }
    }

    fun decryptFromPeer(localPair: KeyPair, payload: EphemeralHandoffPayload): Result<ByteArray> = runCatching {
        val peerPubBytes = Base64.getDecoder().decode(payload.primaryPublicKeyB64)
        val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerPubBytes))
        val sharedKey = deriveAesKey(localPair, peerPub)
        val nonce = Base64.getDecoder().decode(payload.nonceB64)
        val ct = Base64.getDecoder().decode(payload.ciphertextB64)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(sharedKey, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.doFinal(ct)
        } finally {
            sharedKey.fill(0)
        }
    }

    fun buildQrPayload(sessionToken: String, ephemeralPubB64: String): String =
        "telefam://link?t=$sessionToken&k=$ephemeralPubB64"

    fun parseQrPayload(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("telefam://link?")) return null
        val query = trimmed.removePrefix("telefam://link?")
        val params = query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null else part.substring(0, idx) to part.substring(idx + 1)
        }.toMap()
        val token = params["t"]?.takeIf { it.length >= 16 } ?: return null
        val key = params["k"]?.takeIf { it.length >= 32 } ?: return null
        return token to key
    }

    private fun deriveAesKey(localPair: KeyPair, peerPub: java.security.PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPair.private)
        agreement.doPhase(peerPub, true)
        val rawSecret = agreement.generateSecret()
        return MessageDigest.getInstance("SHA-256").digest(rawSecret)
    }
}
