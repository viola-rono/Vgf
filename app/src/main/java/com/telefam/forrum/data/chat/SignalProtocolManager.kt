package com.telefam.forrum.data.chat

import android.content.Context
import android.content.SharedPreferences
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SessionCipher
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.fingerprint.NumericFingerprintGenerator
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.kem.KEMPublicKey
import org.signal.libsignal.protocol.message.CiphertextMessage
import org.signal.libsignal.protocol.message.PreKeySignalMessage
import org.signal.libsignal.protocol.message.SignalMessage
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignalProtocolStore
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper
import java.util.Base64
import java.util.UUID

/**
 * Real Signal Protocol (PQXDH X25519 + Kyber-1024 + Double Ratchet) engine backed by
 * Android Keystore-encrypted SharedPreferences partitioned per account (ownerUserId).
 */
class SignalProtocolManager(
    context: Context,
    private val keystoreCipher: TelefamKeystoreCipher = TelefamKeystoreCipher()
) {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var activeOwnerId: String? = null
    @Volatile
    private var activeStore: KeystoreSignalProtocolStore? = null

    private fun storeFor(ownerUserId: String): KeystoreSignalProtocolStore {
        val current = activeStore
        if (current != null && activeOwnerId == ownerUserId) return current
        return synchronized(this) {
            val recheck = activeStore
            if (recheck != null && activeOwnerId == ownerUserId) {
                recheck
            } else {
                KeystoreSignalProtocolStore(ownerUserId, prefs, keystoreCipher).also {
                    activeOwnerId = ownerUserId
                    activeStore = it
                }
            }
        }
    }

    fun buildRegistrationPayload(
        ownerUserId: String,
        deviceName: String,
        oneTimeCount: Int = 24
    ): RegisterDeviceKeysWireRequest {
        val store = storeFor(ownerUserId)
        val identityPair = store.identityKeyPair
        val regId = store.localRegistrationId

        val signedPreKeyId = store.getOrCreateSignedPreKeyId()
        val signedPreKeyRecord = store.loadOrCreateSignedPreKey(signedPreKeyId, identityPair)

        val kyberPreKeyId = store.getOrCreateKyberPreKeyId()
        val kyberRecord = store.loadOrCreateKyberPreKey(kyberPreKeyId, identityPair)

        val otpks = (1..oneTimeCount).map { idx ->
            val keyId = store.nextPreKeyId(idx)
            val existing = runCatching { store.loadPreKey(keyId) }.getOrNull()
            val record = existing ?: PreKeyRecord(keyId, ECKeyPair.generate()).also {
                store.storePreKey(keyId, it)
            }
            OneTimePreKeyWireDto(
                keyId = record.id,
                publicKey = Base64.getEncoder().encodeToString(record.keyPair.publicKey.serialize())
            )
        }

        val spkSig = Base64.getEncoder().encodeToString(signedPreKeyRecord.signature)
        val kyberSig = Base64.getEncoder().encodeToString(kyberRecord.signature)

        return RegisterDeviceKeysWireRequest(
            deviceName = deviceName,
            platform = "android",
            registrationId = regId,
            identityKeyPub = Base64.getEncoder().encodeToString(identityPair.publicKey.serialize()),
            signedPreKey = SignedPreKeyWireDto(
                keyId = signedPreKeyRecord.id,
                publicKey = Base64.getEncoder().encodeToString(signedPreKeyRecord.keyPair.publicKey.serialize()),
                signature = spkSig
            ),
            kyberPreKey = SignedPreKeyWireDto(
                keyId = kyberRecord.id,
                publicKey = Base64.getEncoder().encodeToString(kyberRecord.keyPair.publicKey.serialize()),
                signature = kyberSig
            ),
            oneTimePreKeys = otpks
        )
    }

    fun encryptForBundle(
        ownerUserId: String,
        localDeviceId: String,
        bundle: PreKeyBundleWireDto,
        plaintext: ByteArray
    ): Pair<Int, String> {
        val store = storeFor(ownerUserId)
        val remoteAddress = SignalProtocolAddress(bundle.userId, stableDeviceNumericId(bundle.deviceId))
        val localAddress = SignalProtocolAddress(ownerUserId, stableDeviceNumericId(localDeviceId))

        if (!store.containsSession(remoteAddress)) {
            val identityKey = IdentityKey(Base64.getDecoder().decode(bundle.identityKeyPub), 0)
            val signedPreKeyPub = ECPublicKey(Base64.getDecoder().decode(bundle.signedPreKey.publicKey))
            val signedPreKeySig = Base64.getDecoder().decode(bundle.signedPreKey.signature)
            val preKeyId = bundle.oneTimePreKey?.keyId ?: 0
            val preKeyPub = bundle.oneTimePreKey?.let {
                ECPublicKey(Base64.getDecoder().decode(it.publicKey))
            }
            val kyber = bundle.kyberPreKey
                ?: error("Missing Kyber prekey in recipient bundle")
            val kyberId = kyber.keyId
            val kyberPub = KEMPublicKey(Base64.getDecoder().decode(kyber.publicKey))
            val kyberSig = Base64.getDecoder().decode(kyber.signature)

            val libBundle = PreKeyBundle(
                bundle.registrationId,
                stableDeviceNumericId(bundle.deviceId),
                preKeyId,
                preKeyPub,
                bundle.signedPreKey.keyId,
                signedPreKeyPub,
                signedPreKeySig,
                identityKey,
                kyberId,
                kyberPub,
                kyberSig
            )
            SessionBuilder(store, remoteAddress, localAddress).process(libBundle)
        }

        val cipher = SessionCipher(store, remoteAddress, localAddress)
        val ciphertextMessage: CiphertextMessage = cipher.encrypt(plaintext)
        return ciphertextMessage.type to Base64.getEncoder().encodeToString(ciphertextMessage.serialize())
    }

    fun decryptEnvelope(
        ownerUserId: String,
        localDeviceId: String,
        senderUserId: String,
        senderDeviceId: String,
        messageType: Int,
        ciphertextB64: String
    ): Result<ByteArray> = runCatching {
        val store = storeFor(ownerUserId)
        val remoteAddress = SignalProtocolAddress(senderUserId, stableDeviceNumericId(senderDeviceId))
        val localAddress = SignalProtocolAddress(ownerUserId, stableDeviceNumericId(localDeviceId))
        val cipher = SessionCipher(store, remoteAddress, localAddress)
        val rawBytes = Base64.getDecoder().decode(ciphertextB64)
        when (messageType) {
            CiphertextMessage.PREKEY_TYPE -> cipher.decrypt(PreKeySignalMessage(rawBytes))
            else -> cipher.decrypt(SignalMessage(rawBytes))
        }
    }

    fun computeSafetyNumber(
        ownerUserId: String,
        peerUserId: String,
        peerDisplayName: String,
        peerIdentityKeyB64: String?
    ): SafetyNumberInfo {
        val store = storeFor(ownerUserId)
        val localIdentity = store.identityKeyPair.publicKey
        val remoteIdentity = peerIdentityKeyB64?.let {
            runCatching { IdentityKey(Base64.getDecoder().decode(it), 0) }.getOrNull()
        }
        val digits = if (remoteIdentity != null) {
            val generator = NumericFingerprintGenerator(5200)
            generator.createFor(
                2,
                ownerUserId.encodeToByteArray(),
                localIdentity,
                peerUserId.encodeToByteArray(),
                remoteIdentity
            ).displayableFingerprint.displayText
        } else {
            // Deterministic fallback hash until peer key bundle is fetched
            val md = java.security.MessageDigest.getInstance("SHA-256")
            val combined = listOf(ownerUserId, peerUserId).sorted().joinToString(":")
            val digest = md.digest(combined.encodeToByteArray())
            digest.take(30).joinToString("") { ((it.toInt() and 0xFF) % 10).toString() }
        }
        val groups = digits.chunked(5).take(12)
        return SafetyNumberInfo(peerUserId, peerDisplayName, groups)
    }

    fun wipeAccountKeys(ownerUserId: String) {
        val prefix = "sig_${ownerUserId}_"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
        if (activeOwnerId == ownerUserId) {
            activeOwnerId = null
            activeStore = null
        }
    }

    private fun stableDeviceNumericId(deviceId: String): Int {
        val hash = deviceId.hashCode() and 0x7FFFFFFF
        return if (hash == 0) 1 else (hash % 16_000) + 1
    }

    companion object {
        private const val PREFS_NAME = "telefam_signal_keystore"
    }
}

/**
 * Keystore-encrypted SignalProtocolStore isolated per account ID.
 */
private class KeystoreSignalProtocolStore(
    private val ownerId: String,
    private val prefs: SharedPreferences,
    private val cipher: TelefamKeystoreCipher
) : SignalProtocolStore {

    private fun key(suffix: String): String = "sig_${ownerId}_$suffix"

    private fun readBytes(suffix: String): ByteArray? {
        val enc = prefs.getString(key(suffix), null) ?: return null
        return cipher.decrypt(enc)?.let { Base64.getDecoder().decode(it) }
    }

    private fun writeBytes(suffix: String, bytes: ByteArray) {
        val b64 = Base64.getEncoder().encodeToString(bytes)
        prefs.edit().putString(key(suffix), cipher.encrypt(b64)).apply()
    }

    private fun removeKey(suffix: String) {
        prefs.edit().remove(key(suffix)).apply()
    }

    override fun getIdentityKeyPair(): IdentityKeyPair {
        val existing = readBytes("identity_pair")
        if (existing != null) {
            return IdentityKeyPair(existing)
        }
        val kp = ECKeyPair.generate()
        val created = IdentityKeyPair(IdentityKey(kp.publicKey), kp.privateKey)
        writeBytes("identity_pair", created.serialize())
        return created
    }

    override fun getLocalRegistrationId(): Int {
        val existing = readBytes("reg_id")?.decodeToString()?.toIntOrNull()
        if (existing != null) return existing
        val id = KeyHelper.generateRegistrationId(false)
        writeBytes("reg_id", id.toString().encodeToByteArray())
        return id
    }

    fun getOrCreateSignedPreKeyId(): Int {
        val existing = readBytes("spk_id")?.decodeToString()?.toIntOrNull()
        if (existing != null) return existing
        val id = 1
        writeBytes("spk_id", id.toString().encodeToByteArray())
        return id
    }

    fun loadOrCreateSignedPreKey(id: Int, identityPair: IdentityKeyPair): SignedPreKeyRecord {
        runCatching { return loadSignedPreKey(id) }
        val kp = ECKeyPair.generate()
        val sig = identityPair.privateKey.calculateSignature(kp.publicKey.serialize())
        val record = SignedPreKeyRecord(id, System.currentTimeMillis(), kp, sig)
        storeSignedPreKey(id, record)
        return record
    }

    fun getOrCreateKyberPreKeyId(): Int {
        val existing = readBytes("kyber_id")?.decodeToString()?.toIntOrNull()
        if (existing != null) return existing
        val id = 1
        writeBytes("kyber_id", id.toString().encodeToByteArray())
        return id
    }

    fun loadOrCreateKyberPreKey(id: Int, identityPair: IdentityKeyPair): KyberPreKeyRecord {
        runCatching { return loadKyberPreKey(id) }
        val kemKp = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val sig = identityPair.privateKey.calculateSignature(kemKp.publicKey.serialize())
        val record = KyberPreKeyRecord(id, System.currentTimeMillis(), kemKp, sig)
        storeKyberPreKey(id, record)
        return record
    }

    fun nextPreKeyId(offset: Int): Int = 1000 + offset

    override fun saveIdentity(address: SignalProtocolAddress, identityKey: IdentityKey): IdentityKeyStore.IdentityChange {
        val k = "peer_id_${address.name}_${address.deviceId}"
        val prev = readBytes(k)?.let { runCatching { IdentityKey(it, 0) }.getOrNull() }
        writeBytes(k, identityKey.serialize())
        return if (prev != null && prev != identityKey) {
            IdentityKeyStore.IdentityChange.REPLACED_EXISTING
        } else {
            IdentityKeyStore.IdentityChange.NEW_OR_UNCHANGED
        }
    }

    override fun isTrustedIdentity(address: SignalProtocolAddress, identityKey: IdentityKey, direction: IdentityKeyStore.Direction): Boolean {
        val k = "peer_id_${address.name}_${address.deviceId}"
        val existing = readBytes(k) ?: return true
        return existing.contentEquals(identityKey.serialize())
    }

    override fun getIdentity(address: SignalProtocolAddress): IdentityKey? {
        return readBytes("peer_id_${address.name}_${address.deviceId}")?.let {
            runCatching { IdentityKey(it, 0) }.getOrNull()
        }
    }

    override fun loadPreKey(preKeyId: Int): PreKeyRecord {
        val bytes = readBytes("prekey_$preKeyId") ?: throw IllegalStateException("Missing PreKey $preKeyId")
        return PreKeyRecord(bytes)
    }

    override fun storePreKey(preKeyId: Int, record: PreKeyRecord) =
        writeBytes("prekey_$preKeyId", record.serialize())

    override fun containsPreKey(preKeyId: Int): Boolean =
        prefs.contains(key("prekey_$preKeyId"))

    override fun removePreKey(preKeyId: Int) =
        removeKey("prekey_$preKeyId")

    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord {
        val bytes = readBytes("spk_$signedPreKeyId") ?: throw IllegalStateException("Missing SPK $signedPreKeyId")
        return SignedPreKeyRecord(bytes)
    }

    override fun loadSignedPreKeys(): List<SignedPreKeyRecord> {
        val prefix = key("spk_")
        return prefs.all.keys.filter { it.startsWith(prefix) && !it.endsWith("_id") }.mapNotNull { fullKey ->
            val id = fullKey.removePrefix(prefix).toIntOrNull() ?: return@mapNotNull null
            runCatching { loadSignedPreKey(id) }.getOrNull()
        }
    }

    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord) =
        writeBytes("spk_$signedPreKeyId", record.serialize())

    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean =
        prefs.contains(key("spk_$signedPreKeyId"))

    override fun removeSignedPreKey(signedPreKeyId: Int) =
        removeKey("spk_$signedPreKeyId")

    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord {
        val bytes = readBytes("kyber_$kyberPreKeyId") ?: throw IllegalStateException("Missing KyberPreKey $kyberPreKeyId")
        return KyberPreKeyRecord(bytes)
    }

    override fun loadKyberPreKeys(): List<KyberPreKeyRecord> {
        val prefix = key("kyber_")
        return prefs.all.keys.filter { it.startsWith(prefix) && !it.endsWith("_id") }.mapNotNull { fullKey ->
            val id = fullKey.removePrefix(prefix).toIntOrNull() ?: return@mapNotNull null
            runCatching { loadKyberPreKey(id) }.getOrNull()
        }
    }

    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord) =
        writeBytes("kyber_$kyberPreKeyId", record.serialize())

    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean =
        prefs.contains(key("kyber_$kyberPreKeyId"))

    override fun markKyberPreKeyUsed(kyberPreKeyId: Int, signedPreKeyId: Int, baseKey: ECPublicKey) {
        // Keep last-resort key available for offline PQXDH sessions.
    }

    override fun loadSession(address: SignalProtocolAddress): SessionRecord {
        val bytes = readBytes("sess_${address.name}_${address.deviceId}") ?: return SessionRecord()
        return SessionRecord(bytes)
    }

    override fun loadExistingSessions(addresses: List<SignalProtocolAddress>): List<SessionRecord> =
        addresses.map { loadSession(it) }

    override fun getSubDeviceSessions(name: String): List<Int> {
        val prefix = key("sess_${name}_")
        return prefs.all.keys.filter { it.startsWith(prefix) }.mapNotNull {
            it.removePrefix(prefix).toIntOrNull()
        }
    }

    override fun storeSession(address: SignalProtocolAddress, record: SessionRecord) =
        writeBytes("sess_${address.name}_${address.deviceId}", record.serialize())

    override fun containsSession(address: SignalProtocolAddress): Boolean =
        prefs.contains(key("sess_${address.name}_${address.deviceId}"))

    override fun deleteSession(address: SignalProtocolAddress) =
        removeKey("sess_${address.name}_${address.deviceId}")

    override fun deleteAllSessions(name: String) {
        val prefix = key("sess_${name}_")
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }

    override fun storeSenderKey(sender: SignalProtocolAddress, distributionId: UUID, record: org.signal.libsignal.protocol.groups.state.SenderKeyRecord) {
        writeBytes("sender_${sender.name}_${sender.deviceId}_$distributionId", record.serialize())
    }

    override fun loadSenderKey(sender: SignalProtocolAddress, distributionId: UUID): org.signal.libsignal.protocol.groups.state.SenderKeyRecord? {
        val bytes = readBytes("sender_${sender.name}_${sender.deviceId}_$distributionId") ?: return null
        return org.signal.libsignal.protocol.groups.state.SenderKeyRecord(bytes)
    }
}
