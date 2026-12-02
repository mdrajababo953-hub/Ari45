package com.example

import com.example.python.RuntimeVault
import com.example.python.TerminalBuffer
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceAssetsTest {

  @Test
  fun `no static python files are bundled in apk assets`() {
    val candidates = listOf(
      File("src/main/assets/python_files"),
      File("app/src/main/assets/python_files"),
    )
    candidates.forEach { dir ->
      assertFalse(
        "Static python_files folder must not be bundled in APK assets: ${dir.absolutePath}",
        dir.exists(),
      )
    }
  }

  private fun loadCyberLut(): ByteArray {
    val candidates = listOf(
      File("src/main/assets/cyber_lut.dat"),
      File("app/src/main/assets/cyber_lut.dat"),
    )
    val lutFile = candidates.firstOrNull { it.exists() }
      ?: error("Missing cyber_lut.dat asset")
    return lutFile.readBytes()
  }

  @Test
  fun `runtime vault resolves valid https sync endpoints and sealed layer blobs`() {
    val lut = loadCyberLut()
    assertEquals(4096, lut.size)

    val bundle = RuntimeVault.resolveVerifiedBundleWithLut(
      appName = "ARIYAN GLORY PRO",
      packageName = "com.aistudio.pyrunner.kxqzmp",
      lut = lut,
    )
    assertNotNull(bundle)
    assertEquals(3, bundle!!.endpoints.size)
    bundle.endpoints.forEach { url ->
      assertTrue("Endpoint must be HTTPS: $url", url.startsWith("https://"))
    }

    val md = MessageDigest.getInstance("SHA-256")
    val sealedNameHash = md.digest(bundle.sealedName)
      .joinToString("") { "%02x".format(it) }
    val sealedSecretHash = md.digest(bundle.sealedSecret)
      .joinToString("") { "%02x".format(it) }
    val sealedVipNameHash = md.digest(bundle.sealedVipName)
      .joinToString("") { "%02x".format(it) }
    val sealedVipSecretHash = md.digest(bundle.sealedVipSecret)
      .joinToString("") { "%02x".format(it) }

    assertEquals("4f37abe40b2631d070f6d1a3e573ab1f318874b993adaa2606e7a745f1cb7482", sealedNameHash)
    assertEquals("9a5a6c78de9a8350f0b37cd227bb9c1ab99f3cb547d08135eeaaaed598e95ea9", sealedSecretHash)
    assertEquals("3cf1ed9d8b30dc948db12863692722831b145fa5ecafa6c85f48e7b710fff1d0", sealedVipNameHash)
    assertEquals("da037fcd14f3c5761e3129b7495cf7f7e40205d3daed9f92270fff6222a18f19", sealedVipSecretHash)
  }

  @Test
  fun `runtime vault rejects tampered app name, package name, or lut`() {
    val lut = loadCyberLut()
    assertNull(
      RuntimeVault.resolveVerifiedBundleWithLut(
        appName = "PyRunner",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
      ),
    )
    assertNull(
      RuntimeVault.resolveVerifiedBundleWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.fake.package",
        lut = lut,
      ),
    )
    val badLut = lut.copyOf()
    badLut[0] = (badLut[0].toInt() xor 0xFF).toByte()
    assertNull(
      RuntimeVault.resolveVerifiedBundleWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = badLut,
      ),
    )
    assertFalse(
      RuntimeVault.verifyAdminPasscodeWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        candidate = "WRONG_PASSCODE",
      ),
    )
    assertFalse(
      RuntimeVault.verifyAdminPasscodeWithLut(
        appName = "Fake App",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = lut,
        candidate = "ANY",
      ),
    )
    assertFalse(
      RuntimeVault.verifyAdminPasscodeWithLut(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.aistudio.pyrunner.kxqzmp",
        lut = badLut,
        candidate = "ANY",
      ),
    )
  }

  @Test
  fun `terminal buffer bounds lines, caps long lines, and handles coalesced appends`() {
    val buf = TerminalBuffer(maxLines = 450)
    val sb = StringBuilder()
    for (i in 1..600) {
      sb.append("line-$i\n")
    }
    assertTrue(buf.appendChunkOnly(sb.toString()))
    val snap = buf.snapshot()
    assertEquals(450, snap.size)
    assertEquals("line-151", snap.first().rawText)
    assertEquals("line-600", snap.last().rawText)

    val huge = "A".repeat(4000) + "\n"
    assertTrue(buf.appendChunkOnly(huge))
    val hugeSnap = buf.snapshot()
    assertEquals(450, hugeSnap.size)
    assertEquals(1600, hugeSnap.last().rawText.length)
  }
}
