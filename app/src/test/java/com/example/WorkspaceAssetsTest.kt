package com.example

import com.example.python.RuntimeVault
import java.io.File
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
  fun `runtime vault resolves valid https sync endpoints for ARIYAN GLORY PRO`() {
    val endpoints = RuntimeVault.resolveVerifiedEndpoints(
      appName = "ARIYAN GLORY PRO",
      packageName = "com.aistudio.pyrunner.kxqzmp",
    )
    assertNotNull(endpoints)
    assertEquals(3, endpoints!!.size)
    endpoints.forEach { url ->
      assertTrue("Endpoint must be HTTPS: $url", url.startsWith("https://"))
    }
  }

  @Test
  fun `runtime vault rejects tampered app name or package name`() {
    assertNull(
      RuntimeVault.resolveVerifiedEndpoints(
        appName = "PyRunner",
        packageName = "com.aistudio.pyrunner.kxqzmp",
      ),
    )
    assertNull(
      RuntimeVault.resolveVerifiedEndpoints(
        appName = "ARIYAN GLORY PRO",
        packageName = "com.fake.package",
      ),
    )
  }
}
