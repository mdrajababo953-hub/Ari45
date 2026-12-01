package com.example

import com.example.python.PythonRuntimeManager
import com.example.python.RuntimeVault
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

    assertEquals("4f37abe40b2631d070f6d1a3e573ab1f318874b993adaa2606e7a745f1cb7482", sealedNameHash)
    assertEquals("9a5a6c78de9a8350f0b37cd227bb9c1ab99f3cb547d08135eeaaaed598e95ea9", sealedSecretHash)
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
  }

  @Test
  fun `formatAccountsJson generates exact 4-account JSON schema`() {
    val expectedEmpty = """
[
  {
    "uid": "",
    "password": ""
  },
  {
    "uid": "",
    "password": ""
  },
  {
    "uid": "",
    "password": ""
  },
  {
    "uid": "",
    "password": ""
  }
]
    """.trim()
    assertEquals(expectedEmpty, PythonRuntimeManager.formatAccountsJson(emptyList()))

    val populated = listOf(
      PythonRuntimeManager.AccountEntry("1001", "pass1"),
      PythonRuntimeManager.AccountEntry("1002", "pa\"ss\\2"),
      PythonRuntimeManager.AccountEntry("1003", "pass3"),
      PythonRuntimeManager.AccountEntry("1004", "pass4"),
    )
    val out = PythonRuntimeManager.formatAccountsJson(populated)
    assertTrue(out.contains("\"uid\": \"1001\""))
    assertTrue(out.contains("\"password\": \"pa\\\"ss\\\\2\""))
    assertTrue(out.contains("\"uid\": \"1004\""))
  }
}
