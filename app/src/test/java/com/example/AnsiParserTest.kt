package com.example

import com.example.python.AnsiParser
import com.example.python.TerminalBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiParserTest {

  @Test
  fun `parses 256-color and reset ANSI codes cleanly`() {
    val raw = "\u001B[1;38;5;51mHELLO\u001B[0m world"
    val annotated = AnsiParser.parse(raw)
    assertEquals("HELLO world", annotated.text)
    assertTrue(annotated.spanStyles.isNotEmpty())
  }

  @Test
  fun `carriage return overwrites active line and clear screen resets buffer`() {
    val buf = TerminalBuffer(maxLines = 100)
    buf.appendChunk("line1\n")
    buf.appendChunk("progress 10%\rprogress 50%")
    var snap = buf.snapshot()
    assertEquals(2, snap.size)
    assertEquals("line1", snap[0].rawText)
    assertEquals("progress 50%", snap[1].rawText)

    buf.appendChunk("\u001B[2J\u001B[Hfresh\n")
    snap = buf.snapshot()
    assertEquals(1, snap.size)
    assertEquals("fresh", snap[0].rawText)
  }
}
