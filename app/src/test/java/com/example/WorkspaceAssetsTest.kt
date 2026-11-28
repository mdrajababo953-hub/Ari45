package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceAssetsTest {

  @Test
  fun `all seven bundled python assets exist in src main assets`() {
    val expected = listOf(
      "main3.py",
      "homor_rudp.py",
      "message_ids.py",
      "data_pb2.py",
      "StartMatch_pb2.py",
      "thunderFF_pb2.py",
      "requirements.txt",
    )
    val candidates = listOf(
      File("src/main/assets/python_files"),
      File("app/src/main/assets/python_files"),
    )
    val dir = candidates.firstOrNull { it.exists() }
    assertTrue("src/main/assets/python_files folder must exist", dir != null)
    expected.forEach { name ->
      val f = File(dir, name)
      assertTrue("Missing asset $name at ${f.absolutePath}", f.exists() && f.length() > 0L)
    }
  }
}
