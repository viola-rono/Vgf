package com.telefam.forrum

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.telefam.forrum.data.profile.CachedBackgroundPhoto
import com.telefam.forrum.data.profile.CachedOwnerProfile
import com.telefam.forrum.data.profile.ImageProcessResult
import com.telefam.forrum.data.profile.OwnerProfileLocalStore
import com.telefam.forrum.data.profile.PendingProfileMutation
import com.telefam.forrum.data.profile.ProfileImageProcessor
import com.telefam.forrum.data.profile.ProfileRepository
import com.telefam.forrum.data.profile.ProfileSecurityUtil
import com.telefam.forrum.data.security.TelefamKeystoreCipher
import com.telefam.forrum.ui.components.ParticleDensityPolicy
import com.telefam.forrum.ui.components.PixelParticleBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OwnerProfileSecurityAndParticleTest {

    private class FakeCipher : TelefamKeystoreCipher() {
        override fun encrypt(plaintext: String): String =
            Base64.encodeToString(plaintext.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(payload: String): String? = runCatching {
            String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()

        override fun deleteKey() = Unit
    }

    @Test
    fun particleDensityPolicyAutoScalesForLowMidAndHighRamDevices() {
        val low = ParticleDensityPolicy.selectGrid(isLowRamDevice = true, memoryClassMb = 512)
        val lowMem = ParticleDensityPolicy.selectGrid(isLowRamDevice = false, memoryClassMb = 128)
        val mid = ParticleDensityPolicy.selectGrid(isLowRamDevice = false, memoryClassMb = 256)
        val high = ParticleDensityPolicy.selectGrid(isLowRamDevice = false, memoryClassMb = 512)

        assertEquals(540, low.totalParticles)
        assertEquals(540, lowMem.totalParticles)
        assertEquals(1_008, mid.totalParticles)
        assertEquals(1_620, high.totalParticles)
    }

    @Test
    fun pixelParticleBufferSamplesExactColorsFromBitmap() {
        val bmp = Bitmap.createBitmap(10, 6, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(220, 40, 55))
        val grid = ParticleDensityPolicy.GridSpec(cols = 6, rows = 4)

        val buffer = PixelParticleBuffer.sampleFromBitmap(bmp, grid)
        assertEquals(24, buffer.count)
        assertEquals(24, buffer.colors.size)
        for (color in buffer.colors) {
            assertEquals(220, Color.red(color))
            assertEquals(40, Color.green(color))
            assertEquals(55, Color.blue(color))
        }
        bmp.recycle()
    }

    @Test
    fun profileSecurityUtilValidatesUrlsUuidsShareLinksAndCompactCounts() {
        assertTrue(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://api.telefam.app/v1/profile/backgrounds/abc.jpg?exp=9999999999&sig=x"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("http://api.telefam.app/v1/profile/backgrounds/abc.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("javascript:alert(1)"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("file:///data/local/tmp/x.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://localhost/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://127.0.0.1/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://10.0.0.5/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://172.16.0.10/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://192.168.1.1/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://0.0.0.0/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://[::1]/bg.jpg"))
        assertTrue(ProfileSecurityUtil.isSafeSignedHttpsUrl("https://172.32.0.1/bg.jpg"))
        assertFalse(ProfileSecurityUtil.isSafeSignedHttpsUrl(null))

        assertTrue(ProfileSecurityUtil.isValidUuid("11111111-1111-4111-8111-111111111111"))
        assertFalse(ProfileSecurityUtil.isValidUuid("../etc/passwd"))
        assertFalse(ProfileSecurityUtil.isValidUuid(""))

        assertEquals("https://telefam.app/@telefam_dev", ProfileSecurityUtil.buildShareProfileUrl("@telefam_dev"))
        assertNull(ProfileSecurityUtil.buildShareProfileUrl("a"))
        assertNull(ProfileSecurityUtil.buildShareProfileUrl("bad/user?x=1"))

        assertEquals("0", ProfileSecurityUtil.formatCompactCount(-5))
        assertEquals("999", ProfileSecurityUtil.formatCompactCount(999))
        assertEquals("1K", ProfileSecurityUtil.formatCompactCount(1_000))
        assertEquals("1.2K", ProfileSecurityUtil.formatCompactCount(1_240))
        assertEquals("2.5M", ProfileSecurityUtil.formatCompactCount(2_500_000))
        assertEquals("1B", ProfileSecurityUtil.formatCompactCount(1_000_000_000))
    }

    @Test
    fun ownerProfileLocalStoreIsolatesUsersEncryptsBlobsCapsBackgroundsAndDeduplicatesMutations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = OwnerProfileLocalStore(context, cipher = FakeCipher())
        store.clearAll()

        val backgrounds = (0 until 7).map { idx ->
            CachedBackgroundPhoto(id = "bg-$idx", sortOrder = idx)
        }
        val profile = CachedOwnerProfile(
            ownerUserId = "owner-1",
            displayName = "Test Owner",
            username = "test_owner",
            dateOfBirth = "1998-05-10",
            gender = "other",
            bio = "Builder",
            profileCompleted = true,
            isVerified = true,
            followersCount = 12,
            followingCount = 8,
            backgrounds = backgrounds
        )

        store.saveProfile("owner-1", profile)
        val loaded = store.read("owner-1")
        assertNotNull(loaded?.profile)
        assertNull(store.read("owner-2"))
        assertEquals(ProfileRepository.MAX_BACKGROUNDS, loaded?.profile?.backgrounds?.size)
        assertTrue(loaded?.profile?.isVerified == true)

        // Blob encryption, path traversal guard, and round-trip
        val rawBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        assertFalse(store.saveEncryptedBlob("owner-1", "../escape", rawBytes))
        assertTrue(store.saveEncryptedBlob("owner-1", "bg_test_1", rawBytes))
        assertArrayEquals(rawBytes, store.readEncryptedBlob("owner-1", "bg_test_1"))
        assertNull(store.readEncryptedBlob("owner-2", "bg_test_1"))

        // Mutation deduplication for avatar and reorder
        store.enqueueMutation("owner-1", PendingProfileMutation("m1", OwnerProfileLocalStore.MUTATION_UPLOAD_AVATAR, localBlobKey = "owner_avatar"))
        store.enqueueMutation("owner-1", PendingProfileMutation("m2", OwnerProfileLocalStore.MUTATION_UPLOAD_AVATAR, localBlobKey = "owner_avatar"))
        store.enqueueMutation("owner-1", PendingProfileMutation("m3", OwnerProfileLocalStore.MUTATION_REORDER_BACKGROUNDS, orderedIds = listOf("a", "b")))
        store.enqueueMutation("owner-1", PendingProfileMutation("m4", OwnerProfileLocalStore.MUTATION_REORDER_BACKGROUNDS, orderedIds = listOf("b", "a")))
        val pending = store.pendingMutations("owner-1")
        assertEquals(listOf("m2", "m4"), pending.map { it.id })

        store.clearUser("owner-1")
        assertNull(store.read("owner-1"))
        assertNull(store.readEncryptedBlob("owner-1", "bg_test_1"))
    }

    @Test
    fun backgroundCropAndReencodeProducesValidLandscapeJpegWithinBudget() {
        val source = Bitmap.createBitmap(1600, 900, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.rgb(30, 90, 140))

        val result = ProfileImageProcessor.cropAndReencodeBackground(
            source = source,
            scale = 1.2f,
            offsetXFraction = 0.0f,
            offsetYFraction = 0.0f
        )
        assertTrue("Expected EncodedAvatar but got $result", result is ImageProcessResult.EncodedAvatar)
        val encoded = result as ImageProcessResult.EncodedAvatar
        val bytes = encoded.jpegBytes
        assertTrue(bytes.isNotEmpty())
        assertTrue(bytes.size <= ProfileImageProcessor.MAX_BG_OUTPUT_BYTES * 2)
        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xD8.toByte(), bytes[1])
        assertEquals(0xFF.toByte(), bytes[2])
        source.recycle()
    }

    @Test
    fun ownerProfileLocalStoreRecoversFromKeystoreFailuresAndPrunesOrphans() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val failingCipher = object : TelefamKeystoreCipher() {
            override fun encrypt(plaintext: String): String {
                throw IllegalStateException("Keystore unavailable")
            }
            override fun decrypt(payload: String): String? = null
            override fun deleteKey() = Unit
        }
        val failingStore = OwnerProfileLocalStore(context, cipher = failingCipher)
        val rawBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        // Must fail gracefully without crashing on OEM Keystore errors.
        assertFalse(failingStore.saveEncryptedBlob("owner-fail", "bg_one", rawBytes))

        val store = OwnerProfileLocalStore(context, cipher = FakeCipher())
        store.clearAll()
        assertTrue(store.saveEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("keep-id"), rawBytes))
        assertTrue(store.saveEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("pending-id"), rawBytes))
        assertTrue(store.saveEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("stale-id"), rawBytes))
        store.enqueueMutation(
            "owner-prune",
            PendingProfileMutation(
                id = "m-pending",
                type = OwnerProfileLocalStore.MUTATION_ADD_BACKGROUND,
                localBlobKey = OwnerProfileLocalStore.newBgBlobKey("pending-id")
            )
        )
        store.pruneOrphanBackgroundBlobs("owner-prune", keepIds = setOf("keep-id"))
        assertNotNull(store.readEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("keep-id")))
        assertNotNull(store.readEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("pending-id")))
        assertNull(store.readEncryptedBlob("owner-prune", OwnerProfileLocalStore.newBgBlobKey("stale-id")))
    }
}
