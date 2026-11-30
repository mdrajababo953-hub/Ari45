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

  @Test
  fun `runtime vault resolves valid https sync endpoints and protected bundle credentials`() {
    val bundle = RuntimeVault.resolveVerifiedBundle(
      appName = "ARIYAN GLORY PRO",
      packageName = "com.aistudio.pyrunner.kxqzmp",
    )
    assertNotNull(bundle)
    assertEquals(3, bundle!!.endpoints.size)
    bundle.endpoints.forEach { url ->
      assertTrue("Endpoint must be HTTPS: $url", url.startsWith("https://"))
    }

    val md = MessageDigest.getInstance("SHA-256")
    val nameHash = md.digest(bundle.archiveName.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
    val passHash = md.digest(bundle.archiveSecret.toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }

    assertEquals("1a7d36a6ae7b0728053b85329b72b24ab74f46b82408389e696e48f7bcb4e2bd", nameHash)
    assertEquals("dd0d0e4eb4f2eb39158f316ef416bce6463ebf65ae29381fdf42396a6b1f50ae", passHash)
  }

  @Test
  fun `runtime vault rejects tampered app name or package name`() {
    assertNull(
      RuntimeVault.resolveVerifiedBundle(
        appName = "PyRunner",
        packageName = "com.aistudio.pyrunner.kxqzmp",
      ),
    )
    assertNull(
      RuntimeVault.resolveVerifiedBundle(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.fake.package",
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
