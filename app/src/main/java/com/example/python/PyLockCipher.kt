package com.example.python

import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin implementation of the user's `lock_tool.py` (`PYLOCK01`) self-extracting
 * PBKDF2-HMAC-SHA256 + zlib(level=9) + HMAC-SHA256 counter-mode stream cipher.
 *
 * Output files are 100% compatible with both desktop `python protected_*.py` and
 * ARIYAN GLORY PRO's in-RAM auto-unlocker (`pyrunner_bridge.py`).
 */
object PyLockCipher {
  const val MAGIC_TEXT = "PYLOCK01"
  private val MAGIC_BYTES = MAGIC_TEXT.toByteArray(Charsets.US_ASCII)
  const val PBKDF2_ITERATIONS = 200_000
  const val SALT_SIZE = 16

  private val SALT_REGEX = Regex("""SALT\s*=\s*bytes\.fromhex\(\s*["']([0-9a-fA-F]+)["']\s*\)""")
  private val ENC_REGEX = Regex("""ENCRYPTED\s*=\s*base64\.b64decode\(\s*(?:\"\"\"|'''|\"|')([A-Za-z0-9+/=\s]+)(?:\"\"\"|'''|\"|')\s*\)""")
  private val ITER_REGEX = Regex("""ITERATIONS\s*=\s*(\d+)""")

  private val random = SecureRandom()

  fun deriveKey(
    password: String,
    salt: ByteArray,
    iterations: Int = PBKDF2_ITERATIONS,
  ): ByteArray {
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
    return try {
      factory.generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  fun keystream(key: ByteArray, length: Int): ByteArray {
    if (length <= 0) return ByteArray(0)
    val out = ByteArray(length)
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    val counterBuf = ByteArray(8)
    var offset = 0
    var counter = 0L
    while (offset < length) {
      for (i in 7 downTo 0) {
        counterBuf[i] = ((counter ushr ((7 - i) * 8)) and 0xFF).toByte()
      }
      val block = mac.doFinal(counterBuf)
      val toCopy = minOf(block.size, length - offset)
      System.arraycopy(block, 0, out, offset, toCopy)
      offset += toCopy
      counter++
    }
    return out
  }

  fun compressZlibLevel9(input: ByteArray): ByteArray {
    val deflater = Deflater(Deflater.BEST_COMPRESSION)
    deflater.setInput(input)
    deflater.finish()
    val out = ByteArrayOutputStream(maxOf(64, input.size / 2))
    val buf = ByteArray(4096)
    try {
      while (!deflater.finished()) {
        val count = deflater.deflate(buf)
        if (count <= 0) break
        out.write(buf, 0, count)
      }
    } finally {
      deflater.end()
    }
    return out.toByteArray()
  }

  fun decompressZlib(input: ByteArray): ByteArray {
    val inflater = Inflater()
    inflater.setInput(input)
    val out = ByteArrayOutputStream(maxOf(128, input.size * 2))
    val buf = ByteArray(4096)
    try {
      while (!inflater.finished()) {
        val count = inflater.inflate(buf)
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) {
            throw IllegalStateException("Incomplete zlib stream")
          }
          break
        }
        out.write(buf, 0, count)
      }
    } finally {
      inflater.end()
    }
    return out.toByteArray()
  }

  fun encryptToLoaderScript(
    sourceText: String,
    password: String,
    iterations: Int = PBKDF2_ITERATIONS,
  ): String {
    require(sourceText.isNotEmpty()) { "Python script cannot be empty." }
    require(password.length >= 4) { "Password must be at least 4 characters." }
    require(iterations in 1_000..1_000_000) { "Invalid PBKDF2 iteration count." }

    val sourceBytes = sourceText.toByteArray(Charsets.UTF_8)
    val compressed = compressZlibLevel9(sourceBytes)
    val payload = ByteArray(MAGIC_BYTES.size + compressed.size)
    System.arraycopy(MAGIC_BYTES, 0, payload, 0, MAGIC_BYTES.size)
    System.arraycopy(compressed, 0, payload, MAGIC_BYTES.size, compressed.size)

    val salt = ByteArray(SALT_SIZE)
    random.nextBytes(salt)

    val key = deriveKey(password, salt, iterations)
    val ks = keystream(key, payload.size)
    val encrypted = ByteArray(payload.size)
    for (i in payload.indices) {
      encrypted[i] = (payload[i].toInt() xor ks[i].toInt()).toByte()
    }
    key.fill(0)
    ks.fill(0)
    payload.fill(0)

    val saltHex = salt.joinToString("") { "%02x".format(it) }
    val b64 = Base64.getEncoder().encodeToString(encrypted)

    return buildString(b64.length + 1400) {
      append("# -*- coding: utf-8 -*-\n")
      append("# ARIYAN GLORY PRO — Protected Python Runtime Script (PYLOCK01)\n")
      append("import base64\n")
      append("import getpass\n")
      append("import hashlib\n")
      append("import hmac\n")
      append("import sys\n")
      append("import zlib\n\n")
      append("MAGIC = b'").append(MAGIC_TEXT).append("'\n")
      append("SALT = bytes.fromhex(\"").append(saltHex).append("\")\n")
      append("ENCRYPTED = base64.b64decode('").append(b64).append("')\n")
      append("ITERATIONS = ").append(iterations).append('\n')
      append('\n')
      append("def _derive_key(password: str, salt: bytes) -> bytes:\n")
      append("    return hashlib.pbkdf2_hmac('sha256', password.encode('utf-8'), salt, ITERATIONS, dklen=32)\n")
      append('\n')
      append("def _xor_bytes(data: bytes, key: bytes) -> bytes:\n")
      append("    blocks = []\n")
      append("    total = len(data)\n")
      append("    counter = 0\n")
      append("    while len(blocks) * 32 < total:\n")
      append("        blocks.append(hmac.new(key, counter.to_bytes(8, 'big'), hashlib.sha256).digest())\n")
      append("        counter += 1\n")
      append("    ks = b''.join(blocks)[:total]\n")
      append("    return bytes(a ^ b for a, b in zip(data, ks))\n")
      append('\n')
      append("def _unlock(pwd: str) -> bytes:\n")
      append("    key = _derive_key(pwd, SALT)\n")
      append("    dec = _xor_bytes(ENCRYPTED, key)\n")
      append("    if not dec.startswith(MAGIC):\n")
      append("        raise ValueError('Wrong password!')\n")
      append("    return zlib.decompress(dec[len(MAGIC):])\n")
      append('\n')
      append("def _run():\n")
      append("    for _ in range(3):\n")
      append("        try:\n")
      append("            pwd = getpass.getpass('Password: ')\n")
      append("        except Exception:\n")
      append("            pwd = input('Password: ')\n")
      append("        try:\n")
      append("            raw = _unlock(pwd)\n")
      append("            code = compile(raw.decode('utf-8'), __file__, 'exec')\n")
      append("            exec(code, {'__name__': '__main__', '__file__': __file__})\n")
      append("            return\n")
      append("        except Exception:\n")
      append("            print('Wrong password!')\n")
      append("    sys.exit(1)\n")
      append('\n')
      append("if __name__ == '__main__':\n")
      append("    _run()\n")
    }
  }

  fun isPyLockScript(text: String): Boolean {
    return text.contains(MAGIC_TEXT) &&
      SALT_REGEX.containsMatchIn(text) &&
      ENC_REGEX.containsMatchIn(text)
  }

  fun tryUnlockLoader(loaderText: String, password: String): String? {
    val saltMatch = SALT_REGEX.find(loaderText) ?: return null
    val encMatch = ENC_REGEX.find(loaderText) ?: return null
    val iterMatch = ITER_REGEX.find(loaderText)
    val saltHex = saltMatch.groupValues[1]
    if (saltHex.length % 2 != 0 || saltHex.isEmpty()) return null
    val salt = ByteArray(saltHex.length / 2) { idx ->
      saltHex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
    }
    val b64Clean = encMatch.groupValues[1].replace(Regex("\\s+"), "")
    val encrypted = try {
      Base64.getDecoder().decode(b64Clean)
    } catch (_: IllegalArgumentException) {
      return null
    }
    val iterations = (iterMatch?.groupValues?.get(1)?.toIntOrNull() ?: PBKDF2_ITERATIONS)
      .coerceIn(1_000, 1_000_000)

    val key = deriveKey(password, salt, iterations)
    val ks = keystream(key, encrypted.size)
    val decrypted = ByteArray(encrypted.size)
    for (i in encrypted.indices) {
      decrypted[i] = (encrypted[i].toInt() xor ks[i].toInt()).toByte()
    }
    key.fill(0)
    ks.fill(0)

    if (decrypted.size < MAGIC_BYTES.size) return null
    for (i in MAGIC_BYTES.indices) {
      if (decrypted[i] != MAGIC_BYTES[i]) return null
    }
    val compressed = decrypted.copyOfRange(MAGIC_BYTES.size, decrypted.size)
    return try {
      String(decompressZlib(compressed), Charsets.UTF_8)
    } catch (_: Throwable) {
      null
    }
  }
}
