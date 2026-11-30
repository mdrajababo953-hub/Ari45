package com.example.python

import java.security.MessageDigest

internal data class VerifiedRuntimeBundle(
  val endpoints: Array<String>,
  val archiveName: String,
  val archiveSecret: String,
)

internal object RuntimeVault {
  private val SEED = byteArrayOf(
    0x91.toByte(), 0x4A.toByte(), 0xE3.toByte(), 0x27.toByte(), 0x6C.toByte(), 0xB8.toByte(), 0x15.toByte(), 0xF0.toByte(),
    0x3E.toByte(), 0x82.toByte(), 0xD4.toByte(), 0x59.toByte(), 0x0B.toByte(), 0x77.toByte(), 0xA6.toByte(), 0xC1.toByte(),
    0x48.toByte(), 0x1D.toByte(), 0x9F.toByte(), 0x63.toByte(), 0xE5.toByte(), 0x2A.toByte(), 0x8C.toByte(), 0x70.toByte(),
    0xB3.toByte(), 0x19.toByte(), 0x54.toByte(), 0xDF.toByte(), 0x62.toByte(), 0x07.toByte(), 0xCA.toByte(), 0x38.toByte(),
  )

  private val HASH_APP_NAME = byteArrayOf(
    0xB7.toByte(), 0x3F.toByte(), 0xC0.toByte(), 0xAA.toByte(), 0x3C.toByte(), 0xBF.toByte(), 0x91.toByte(), 0x94.toByte(),
    0xC1.toByte(), 0x8E.toByte(), 0x6A.toByte(), 0xA4.toByte(), 0xF9.toByte(), 0x0C.toByte(), 0x16.toByte(), 0x13.toByte(),
    0xCE.toByte(), 0x54.toByte(), 0xCB.toByte(), 0x4D.toByte(), 0xD5.toByte(), 0xED.toByte(), 0xC3.toByte(), 0x5F.toByte(),
    0x2F.toByte(), 0x83.toByte(), 0x4C.toByte(), 0x22.toByte(), 0xA8.toByte(), 0x1E.toByte(), 0x5F.toByte(), 0xAE.toByte(),
  )

  private val HASH_PKG_NAME = byteArrayOf(
    0x62.toByte(), 0x9B.toByte(), 0x47.toByte(), 0x81.toByte(), 0x1D.toByte(), 0x81.toByte(), 0x27.toByte(), 0xF8.toByte(),
    0xFB.toByte(), 0x28.toByte(), 0x5F.toByte(), 0x18.toByte(), 0x16.toByte(), 0x64.toByte(), 0xF4.toByte(), 0xD4.toByte(),
    0x71.toByte(), 0xB9.toByte(), 0xED.toByte(), 0xF2.toByte(), 0xA4.toByte(), 0x30.toByte(), 0x0E.toByte(), 0x64.toByte(),
    0x7A.toByte(), 0x22.toByte(), 0x2C.toByte(), 0x7D.toByte(), 0x9C.toByte(), 0xB8.toByte(), 0x0F.toByte(), 0x5E.toByte(),
  )

  private val HASH_COMBINED = byteArrayOf(
    0xAF.toByte(), 0x67.toByte(), 0x5B.toByte(), 0x22.toByte(), 0xE3.toByte(), 0x28.toByte(), 0x0C.toByte(), 0x7F.toByte(),
    0x21.toByte(), 0x0F.toByte(), 0x77.toByte(), 0x6A.toByte(), 0xA0.toByte(), 0x49.toByte(), 0xDB.toByte(), 0x00.toByte(),
    0xBD.toByte(), 0xBC.toByte(), 0x28.toByte(), 0x9D.toByte(), 0x21.toByte(), 0x45.toByte(), 0x50.toByte(), 0x8B.toByte(),
    0x35.toByte(), 0xDC.toByte(), 0xD3.toByte(), 0xB5.toByte(), 0x16.toByte(), 0x26.toByte(), 0xCC.toByte(), 0x8E.toByte(),
  )

  private val PRIMARY_DATA = byteArrayOf(
    0x1E.toByte(), 0xBB.toByte(), 0x7E.toByte(), 0x20.toByte(), 0xD5.toByte(), 0xF0.toByte(), 0x28.toByte(), 0x6C.toByte(),
    0x62.toByte(), 0x30.toByte(), 0xAC.toByte(), 0xA1.toByte(), 0xAD.toByte(), 0x23.toByte(), 0xB1.toByte(), 0xB5.toByte(),
    0x42.toByte(), 0xD7.toByte(), 0x44.toByte(), 0x16.toByte(), 0xAA.toByte(), 0x3E.toByte(), 0x85.toByte(), 0x2A.toByte(),
    0x06.toByte(), 0xF0.toByte(), 0x5D.toByte(), 0x0F.toByte(), 0x9A.toByte(), 0x90.toByte(), 0x84.toByte(), 0xC5.toByte(),
    0x7D.toByte(), 0x60.toByte(), 0x2A.toByte(), 0xC5.toByte(), 0x73.toByte(), 0xD0.toByte(), 0x97.toByte(), 0x34.toByte(),
    0x08.toByte(), 0xDA.toByte(), 0x96.toByte(), 0x30.toByte(), 0x50.toByte(), 0xCC.toByte(), 0x64.toByte(), 0x80.toByte(),
    0xD6.toByte(), 0x7B.toByte(), 0xB7.toByte(), 0x78.toByte(), 0x54.toByte(), 0xCF.toByte(), 0xE6.toByte(), 0xC8.toByte(),
    0x94.toByte(), 0x9F.toByte(), 0xF7.toByte(), 0xA7.toByte(), 0x2C.toByte(), 0x77.toByte(), 0x2E.toByte(), 0x85.toByte(),
    0x5D.toByte(), 0xF6.toByte(), 0xBA.toByte(), 0x69.toByte(), 0xD5.toByte(), 0x20.toByte(), 0x2D.toByte(), 0xE6.toByte(),
    0x7B.toByte(), 0x8B.toByte(), 0x25.toByte(), 0xE2.toByte(), 0xDB.toByte(), 0x6E.toByte(),
  )

  private val HASH_PRIMARY = byteArrayOf(
    0x8B.toByte(), 0x60.toByte(), 0x0C.toByte(), 0x76.toByte(), 0xD8.toByte(), 0xE0.toByte(), 0xDE.toByte(), 0x3D.toByte(),
    0x77.toByte(), 0x92.toByte(), 0x2F.toByte(), 0x80.toByte(), 0x83.toByte(), 0x7E.toByte(), 0x6C.toByte(), 0x55.toByte(),
    0x0A.toByte(), 0xFA.toByte(), 0x5B.toByte(), 0x0A.toByte(), 0x7C.toByte(), 0xDC.toByte(), 0x61.toByte(), 0x81.toByte(),
    0x02.toByte(), 0x80.toByte(), 0xCF.toByte(), 0x2B.toByte(), 0x7D.toByte(), 0xC3.toByte(), 0x68.toByte(), 0x90.toByte(),
  )

  private val SECONDARY_DATA = byteArrayOf(
    0xB7.toByte(), 0x2C.toByte(), 0x0D.toByte(), 0x55.toByte(), 0x21.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0x50.toByte(),
    0x93.toByte(), 0x4D.toByte(), 0xBE.toByte(), 0xCD.toByte(), 0x5A.toByte(), 0xC4.toByte(), 0xBC.toByte(), 0x8C.toByte(),
    0x7B.toByte(), 0x71.toByte(), 0x36.toByte(), 0xBF.toByte(), 0x53.toByte(), 0x98.toByte(), 0xDE.toByte(), 0xB6.toByte(),
    0x44.toByte(), 0x6B.toByte(), 0x94.toByte(), 0x12.toByte(), 0xF1.toByte(), 0xC2.toByte(), 0xE6.toByte(), 0xEA.toByte(),
    0x57.toByte(), 0xE8.toByte(), 0x72.toByte(), 0x06.toByte(), 0xCD.toByte(), 0x4A.toByte(), 0x7C.toByte(), 0xB0.toByte(),
    0x02.toByte(), 0x25.toByte(), 0x68.toByte(), 0x73.toByte(), 0xBC.toByte(), 0x53.toByte(), 0x57.toByte(), 0x39.toByte(),
    0x28.toByte(), 0xD6.toByte(), 0xE2.toByte(), 0x63.toByte(), 0xBE.toByte(), 0x76.toByte(), 0x74.toByte(), 0x65.toByte(),
    0x25.toByte(), 0xFD.toByte(), 0x22.toByte(), 0xA3.toByte(), 0x7B.toByte(), 0x6A.toByte(), 0x74.toByte(), 0x43.toByte(),
    0x01.toByte(), 0x68.toByte(), 0x52.toByte(), 0xA8.toByte(), 0x5D.toByte(), 0xF6.toByte(), 0xDA.toByte(), 0xA0.toByte(),
    0x98.toByte(), 0xDB.toByte(), 0x35.toByte(), 0x04.toByte(), 0x4D.toByte(), 0x05.toByte(), 0xEA.toByte(), 0xD7.toByte(),
  )

  private val HASH_SECONDARY = byteArrayOf(
    0x4C.toByte(), 0xE5.toByte(), 0x80.toByte(), 0xA4.toByte(), 0x18.toByte(), 0xC4.toByte(), 0x8E.toByte(), 0x0D.toByte(),
    0xA5.toByte(), 0xF3.toByte(), 0xB6.toByte(), 0x4E.toByte(), 0xB3.toByte(), 0xB8.toByte(), 0x23.toByte(), 0x43.toByte(),
    0x07.toByte(), 0x59.toByte(), 0x96.toByte(), 0x27.toByte(), 0xBF.toByte(), 0xD8.toByte(), 0xFA.toByte(), 0x6D.toByte(),
    0x33.toByte(), 0x48.toByte(), 0x62.toByte(), 0x56.toByte(), 0xBD.toByte(), 0x20.toByte(), 0xEA.toByte(), 0x6D.toByte(),
  )

  private val TERTIARY_DATA = byteArrayOf(
    0x61.toByte(), 0x17.toByte(), 0xC6.toByte(), 0xEC.toByte(), 0x30.toByte(), 0x0B.toByte(), 0x87.toByte(), 0xBB.toByte(),
    0xD9.toByte(), 0x3B.toByte(), 0xAE.toByte(), 0x01.toByte(), 0x66.toByte(), 0xCE.toByte(), 0xC3.toByte(), 0x58.toByte(),
    0x1D.toByte(), 0x48.toByte(), 0x81.toByte(), 0x82.toByte(), 0xD7.toByte(), 0x9F.toByte(), 0x5A.toByte(), 0x7F.toByte(),
    0x29.toByte(), 0x4B.toByte(), 0x33.toByte(), 0x01.toByte(), 0xDA.toByte(), 0x89.toByte(), 0x5D.toByte(), 0xB6.toByte(),
    0x04.toByte(), 0xB1.toByte(), 0x66.toByte(), 0x9C.toByte(), 0xE4.toByte(), 0xA7.toByte(), 0xD2.toByte(), 0x2F.toByte(),
    0x67.toByte(), 0xD9.toByte(), 0x58.toByte(), 0x93.toByte(), 0xBE.toByte(), 0xA0.toByte(), 0x62.toByte(), 0xFA.toByte(),
    0x72.toByte(), 0xDD.toByte(), 0x22.toByte(), 0xF9.toByte(), 0x2C.toByte(), 0x46.toByte(), 0x0C.toByte(), 0x65.toByte(),
    0x85.toByte(), 0x2A.toByte(), 0x1F.toByte(), 0xAB.toByte(), 0x3A.toByte(), 0x61.toByte(), 0xEB.toByte(), 0x64.toByte(),
    0xB9.toByte(), 0x5F.toByte(), 0x0F.toByte(),
  )

  private val HASH_TERTIARY = byteArrayOf(
    0xBD.toByte(), 0x87.toByte(), 0xD5.toByte(), 0x8B.toByte(), 0x2E.toByte(), 0x9A.toByte(), 0x89.toByte(), 0x15.toByte(),
    0xA8.toByte(), 0x27.toByte(), 0x95.toByte(), 0xB5.toByte(), 0x2B.toByte(), 0x70.toByte(), 0x1B.toByte(), 0xD4.toByte(),
    0x28.toByte(), 0x29.toByte(), 0x1B.toByte(), 0x0B.toByte(), 0x64.toByte(), 0x89.toByte(), 0x13.toByte(), 0x70.toByte(),
    0xBC.toByte(), 0x79.toByte(), 0x65.toByte(), 0x5F.toByte(), 0x88.toByte(), 0x3F.toByte(), 0xFA.toByte(), 0x34.toByte(),
  )

  private val ZIP_NAME_DATA = byteArrayOf(
    0xA3.toByte(), 0x34.toByte(), 0xF8.toByte(), 0xA6.toByte(), 0x0E.toByte(), 0xE6.toByte(), 0x63.toByte(), 0x06.toByte(),
    0x86.toByte(), 0x39.toByte(), 0xAE.toByte(), 0x8B.toByte(), 0xE6.toByte(), 0xAD.toByte(), 0x57.toByte(), 0xB8.toByte(),
  )

  private val HASH_ZIP_NAME = byteArrayOf(
    0x1A.toByte(), 0x7D.toByte(), 0x36.toByte(), 0xA6.toByte(), 0xAE.toByte(), 0x7B.toByte(), 0x07.toByte(), 0x28.toByte(),
    0x05.toByte(), 0x3B.toByte(), 0x85.toByte(), 0x32.toByte(), 0x9B.toByte(), 0x72.toByte(), 0xB2.toByte(), 0x4A.toByte(),
    0xB7.toByte(), 0x4F.toByte(), 0x46.toByte(), 0xB8.toByte(), 0x24.toByte(), 0x08.toByte(), 0x38.toByte(), 0x9E.toByte(),
    0x69.toByte(), 0x6E.toByte(), 0x48.toByte(), 0xF7.toByte(), 0xBC.toByte(), 0xB4.toByte(), 0xE2.toByte(), 0xBD.toByte(),
  )

  private val ZIP_PASS_DATA = byteArrayOf(
    0xB4.toByte(), 0x1D.toByte(), 0x27.toByte(), 0x12.toByte(), 0xBF.toByte(), 0xF7.toByte(), 0x63.toByte(), 0x6E.toByte(),
    0x3A.toByte(), 0x5C.toByte(), 0x33.toByte(), 0x68.toByte(),
  )

  private val HASH_ZIP_PASS = byteArrayOf(
    0xDD.toByte(), 0x0D.toByte(), 0x0E.toByte(), 0x4E.toByte(), 0xB4.toByte(), 0xF2.toByte(), 0xEB.toByte(), 0x39.toByte(),
    0x15.toByte(), 0x8F.toByte(), 0x31.toByte(), 0x6E.toByte(), 0xF4.toByte(), 0x16.toByte(), 0xBC.toByte(), 0xE6.toByte(),
    0x46.toByte(), 0x3E.toByte(), 0xBF.toByte(), 0x65.toByte(), 0xAE.toByte(), 0x29.toByte(), 0x38.toByte(), 0x1F.toByte(),
    0xDF.toByte(), 0x42.toByte(), 0x39.toByte(), 0x6A.toByte(), 0x6B.toByte(), 0x1F.toByte(), 0x50.toByte(), 0xAE.toByte(),
  )

  private fun sha256(bytes: ByteArray): ByteArray {
    return MessageDigest.getInstance("SHA-256").digest(bytes)
  }

  internal fun isAppNameDigestValid(candidate: String): Boolean {
    return MessageDigest.isEqual(sha256(candidate.toByteArray(Charsets.UTF_8)), HASH_APP_NAME)
  }

  internal fun isPackageDigestValid(candidate: String): Boolean {
    return MessageDigest.isEqual(sha256(candidate.toByteArray(Charsets.UTF_8)), HASH_PKG_NAME)
  }

  private fun deriveMasterKey(appName: String, packageName: String): ByteArray {
    val prefix = "$appName::$packageName::".toByteArray(Charsets.UTF_8)
    val input = ByteArray(prefix.size + SEED.size)
    System.arraycopy(prefix, 0, input, 0, prefix.size)
    System.arraycopy(SEED, 0, input, prefix.size, SEED.size)
    return sha256(input)
  }

  private fun decodeSlot(masterKey: ByteArray, idx: Int, reversedEncoded: ByteArray): String {
    val subInput = ByteArray(masterKey.size + 2)
    System.arraycopy(masterKey, 0, subInput, 0, masterKey.size)
    subInput[masterKey.size] = (idx and 0xFF).toByte()
    subInput[masterKey.size + 1] = ((idx * 31 + 7) and 0xFF).toByte()
    val subKey = sha256(subInput)

    val n = reversedEncoded.size
    val out = ByteArray(n)
    for (i in 0 until n) {
      val v = reversedEncoded[n - 1 - i].toInt() and 0xFF
      val shift = (i * 19 + idx * 11) and 0xFF
      val x = (v - shift) and 0xFF
      val keyByte = subKey[i % subKey.size].toInt() and 0xFF
      out[i] = (x xor keyByte).toByte()
    }
    return String(out, Charsets.UTF_8)
  }

  fun resolveVerifiedBundle(appName: String, packageName: String): VerifiedRuntimeBundle? {
    if (!isAppNameDigestValid(appName) || !isPackageDigestValid(packageName)) {
      return null
    }
    return try {
      val masterKey = deriveMasterKey(appName, packageName)
      val e0 = decodeSlot(masterKey, 0, PRIMARY_DATA)
      val e1 = decodeSlot(masterKey, 1, SECONDARY_DATA)
      val e2 = decodeSlot(masterKey, 2, TERTIARY_DATA)
      val zName = decodeSlot(masterKey, 3, ZIP_NAME_DATA)
      val zPass = decodeSlot(masterKey, 4, ZIP_PASS_DATA)

      if (!MessageDigest.isEqual(sha256(e0.toByteArray(Charsets.UTF_8)), HASH_PRIMARY)) return null
      if (!MessageDigest.isEqual(sha256(e1.toByteArray(Charsets.UTF_8)), HASH_SECONDARY)) return null
      if (!MessageDigest.isEqual(sha256(e2.toByteArray(Charsets.UTF_8)), HASH_TERTIARY)) return null
      if (!MessageDigest.isEqual(sha256(zName.toByteArray(Charsets.UTF_8)), HASH_ZIP_NAME)) return null
      if (!MessageDigest.isEqual(sha256(zPass.toByteArray(Charsets.UTF_8)), HASH_ZIP_PASS)) return null

      val combined = "$e0|$e1|$e2".toByteArray(Charsets.UTF_8)
      if (!MessageDigest.isEqual(sha256(combined), HASH_COMBINED)) return null

      VerifiedRuntimeBundle(
        endpoints = arrayOf(e0, e1, e2),
        archiveName = zName,
        archiveSecret = zPass,
      )
    } catch (_: Throwable) {
      null
    }
  }

  fun resolveVerifiedEndpoints(appName: String, packageName: String): Array<String>? {
    return resolveVerifiedBundle(appName, packageName)?.endpoints
  }
}
