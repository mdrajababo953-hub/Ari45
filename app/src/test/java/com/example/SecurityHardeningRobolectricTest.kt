package com.example

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import com.example.firebase.LocalVipVaultStore
import com.example.python.IntegrityGuard
import com.example.python.PyLockCipher
import com.example.python.RuntimeVault
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityHardeningRobolectricTest {

  private fun loadCyberLut(context: Context): ByteArray {
    return context.assets.open("cyber_lut.dat").use { it.readBytes() }
  }

  @Test
  fun `runtime vault transport seal and unseal binds aad to slot kind version and app identity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val lut = loadCyberLut(context)

    val freeBlob = RuntimeVault.sealArchiveSecretWithLut(
      appName = "ARIYAN GLORY PRO",
      packageName = "com.aistudio.pyrunner.kxqzmp",
      lut = lut,
      slotId = "free_slot",
      kind = "FREE",
      vaultVersion = 3L,
      plaintextSecret = "FreePass_#991",
    )
    assertNotNull(freeBlob)
    assertFalse(freeBlob!!.contains("FreePass_#991"))

    assertEquals(
      "FreePass_#991",
      RuntimeVault.unsealArchiveSecretWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        slotId = "free_slot",
        kind = "FREE",
        vaultVersion = 3L,
        encryptedBlobB64 = freeBlob,
      ),
    )

    // Mismatched AAD or app identity must reject decryption
    assertNull(
      RuntimeVault.unsealArchiveSecretWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        slotId = "other_slot",
        kind = "FREE",
        vaultVersion = 3L,
        encryptedBlobB64 = freeBlob,
      ),
    )
    assertNull(
      RuntimeVault.unsealArchiveSecretWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        slotId = "free_slot",
        kind = "VIP",
        vaultVersion = 3L,
        encryptedBlobB64 = freeBlob,
      ),
    )
    assertNull(
      RuntimeVault.unsealArchiveSecretWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        slotId = "free_slot",
        kind = "FREE",
        vaultVersion = 2L,
        encryptedBlobB64 = freeBlob,
      ),
    )
    assertNull(
      RuntimeVault.unsealArchiveSecretWithLut(
        appName = "Fake Clone",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        slotId = "free_slot",
        kind = "FREE",
        vaultVersion = 3L,
        encryptedBlobB64 = freeBlob,
      ),
    )
  }

  @Test
  fun `local vip vault store enforces 365 day cap, purges device password caches, and keeps secrets outside shared prefs`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val vaultDir = File(context.noBackupFilesDir, ".a9/.k").apply { mkdirs() }
    val legacyFreeSlot = File(vaultDir, "f_s4.bin").apply { writeText("legacy_free_secret") }
    val legacyVipSlot = File(vaultDir, "v_s4.bin").apply { writeText("legacy_vip_secret") }
    assertTrue(legacyFreeSlot.exists())
    assertTrue(legacyVipSlot.exists())

    val store = LocalVipVaultStore(context)
    // Passwords stay server-only; any legacy on-device slots must be purged on init
    assertFalse(legacyFreeSlot.exists())
    assertFalse(legacyVipSlot.exists())

    val deviceId = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    val now = System.currentTimeMillis()
    val forgedExpiry = now + 31249L * 24L * 3_600_000L // Forged 31249d crack attempt
    val saved = store.saveVipGrant(
      deviceId = deviceId,
      keyId = "ARIYAN-TEST-KEY1",
      redeemedAtMs = now,
      expiresAtMs = forgedExpiry,
      durationHours = 749_976L,
      serverClockOffsetMs = 0L,
      anchorServerMs = now,
      anchorElapsedMs = SystemClock.elapsedRealtime(),
    )

    assertEquals(LocalVipVaultStore.MAX_VIP_HOURS, saved.durationHours)
    assertTrue(saved.expiresAtMs - now <= LocalVipVaultStore.MAX_VIP_HOURS * 3_600_000L + 60_000L)

    val loaded = store.loadValidVipGrant(deviceId)
    assertNotNull(loaded)
    assertEquals(LocalVipVaultStore.MAX_VIP_HOURS, loaded!!.durationHours)

    // SharedPreferences must never contain plaintext grant keys
    val prefs = context.getSharedPreferences("vip_grant_v4_prefs", Context.MODE_PRIVATE)
    val allEntries = prefs.all.toString()
    assertFalse(allEntries.contains("ARIYAN-TEST-KEY1"))

    // Quota protection TTLs must remain sufficiently wide to prevent daily Spark quota exhaustion
    assertTrue(LocalVipVaultStore.CONFIG_TTL_MS >= 900_000L)
    assertTrue(LocalVipVaultStore.POST_TTL_MS >= 900_000L)
    assertTrue(LocalVipVaultStore.BLOCKED_TTL_MS >= 1_800_000L)
    assertTrue(LocalVipVaultStore.USER_CHECKIN_TTL_MS >= 24L * 3_600_000L)
  }

  @Test
  fun `pylock cipher encrypts to PYLOCK01 loader, decrypts in RAM, and rejects wrong password`() {
    val originalSource = """
      # -*- coding: utf-8 -*-
      def greet(name):
          return f"স্বাগতম {name}!"

      if __name__ == "__main__":
          print(greet("ARIYAN"))
    """.trimIndent() + "\n"

    val loaderScript = PyLockCipher.encryptToLoaderScript(
      sourceText = originalSource,
      password = "MyStrong#VipPassword2026",
    )

    assertTrue(PyLockCipher.isPyLockScript(loaderScript))
    assertFalse(loaderScript.contains("MyStrong#VipPassword2026"))
    assertFalse(loaderScript.contains("def greet"))
    assertTrue(loaderScript.contains("PYLOCK01"))

    val unlocked = PyLockCipher.tryUnlockLoader(loaderScript, "MyStrong#VipPassword2026")
    assertEquals(originalSource, unlocked)

    val wrong = PyLockCipher.tryUnlockLoader(loaderScript, "WrongPassword123")
    assertNull(wrong)
  }

  @Test
  fun `integrity guard tamper lock persists and clears cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    IntegrityGuard.clearTamperLockForRobolectric(context)
    assertFalse(IntegrityGuard.isTamperLocked(context))
    assertNull(IntegrityGuard.permanentLockReason.value)

    IntegrityGuard.triggerPermanentCrackBlock(context, "TEST_TAMPER_DETECTED")
    assertTrue(IntegrityGuard.isTamperLocked(context))
    assertNotNull(IntegrityGuard.permanentLockReason.value)

    IntegrityGuard.clearTamperLockForRobolectric(context)
    assertFalse(IntegrityGuard.isTamperLocked(context))
    assertNull(IntegrityGuard.permanentLockReason.value)
  }
}
