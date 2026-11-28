package com.example

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceAssetsTest {

  @Test
  fun `all seven bundled python assets are generated in build directory`() {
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
      File("build/generated/assets/syncPythonAssets/python_files"),
      File("app/build/generated/assets/syncPythonAssets/python_files"),
    )
    val dir = candidates.firstOrNull { it.exists() }
    assertTrue("Generated python_files assets folder must exist", dir != null)
    expected.forEach { name ->
      val f = File(dir, name)
      assertTrue("Missing asset $name at ${f.absolutePath}", f.exists() && f.length() > 0L)
    }
  }
}
