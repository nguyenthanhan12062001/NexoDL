package com.example.extractor

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import kotlin.math.floor

/**
 * Pure-Kotlin Douyin Web `a_bogus` signer, SM3 digest, RC4 cipher, and cookie merge helpers.
 * Used for signing direct guest API calls (`ttwid` + `msToken` + `odin_tt`) to `douyin.com`.
 */
object DouyinABogus {

  private const val CUSTOM_B64_STANDARD =
    "Dkdpgh4ZKsQB80/Mfvw36XI1R25+WUAlEi7NLboqYTOPuzmFjJnryx9HVGcaStCe="
  private const val CUSTOM_B64_SHORT =
    "Dkdpgh4ZKsQB80/Mfvw36XI1R25-WUAlEi7NLboqYTOPuzmFjJnryx9HVGcaStCe="
  private const val UA_SALT_SUFFIX = "cus"
  private const val TOKEN_CHARS =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-"

  private val random = SecureRandom()

  fun generate(
    queryParams: String,
    userAgent: String,
    randomSeedBytes: IntArray? = null,
    timestampMs: Long = System.currentTimeMillis(),
  ): String {
    val uaHash = sm3Digest(rc4Encrypt("y", userAgent))
    val uaEncoded = customBase64Encode(uaHash, CUSTOM_B64_STANDARD)
    val uaBytes = sm3Digest(uaEncoded.toByteArray(StandardCharsets.ISO_8859_1))

    val paramsFirstHash = sm3Digest((queryParams + UA_SALT_SUFFIX).toByteArray(StandardCharsets.UTF_8))
    val paramsDoubleHash = sm3Digest(paramsFirstHash)

    val saltBytes =
      randomSeedBytes?.takeIf { it.size >= 4 } ?: intArrayOf(
        random.nextInt(256),
        random.nextInt(256),
        random.nextInt(256),
        random.nextInt(256),
      )

    val startTime = timestampMs
    val endTime = startTime + 115L

    val list4 = IntArray(46)
    var idx = 0
    fun pushInt32BE(v: Long) {
      list4[idx++] = ((v shr 24) and 0xFF).toInt()
      list4[idx++] = ((v shr 16) and 0xFF).toInt()
      list4[idx++] = ((v shr 8) and 0xFF).toInt()
      list4[idx++] = (v and 0xFF).toInt()
    }

    // Header markers + timings + hash slices + page/aid markers matching Douyin ABogus layout
    list4[idx++] = ((startTime shr 8) and 0xFF).toInt()
    list4[idx++] = (startTime and 0xFF).toInt()
    list4[idx++] = 0x00
    list4[idx++] = 0x01
    list4[idx++] = 0x00
    list4[idx++] = 0x08
    list4[idx++] = 0x03
    list4[idx++] = 0x00
    pushInt32BE(startTime ushr 16)
    pushInt32BE(endTime ushr 16)
    list4[idx++] = (paramsDoubleHash[21].toInt() and 0xFF)
    list4[idx++] = (paramsDoubleHash[22].toInt() and 0xFF)
    list4[idx++] = (uaBytes[23].toInt() and 0xFF)
    list4[idx++] = (uaBytes[24].toInt() and 0xFF)
    list4[idx++] = (paramsDoubleHash[25].toInt() and 0xFF)
    list4[idx++] = (paramsDoubleHash[26].toInt() and 0xFF)
    list4[idx++] = 0x01
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x01
    list4[idx++] = 0x00
    list4[idx++] = 0x02
    list4[idx++] = 0x01
    list4[idx++] = 0x08
    list4[idx++] = 0x41
    list4[idx++] = 0x00
    list4[idx++] = 0x01
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00
    list4[idx++] = 0x00

    var checksum = 0
    for (i in 0 until idx) {
      checksum = checksum xor list4[i]
    }
    list4[idx++] = checksum and 0xFF

    val bodyBytes = ByteArray(idx) { list4[it].toByte() }
    val prefixBytes =
      byteArrayOf(
        ((saltBytes[0] and 0xAA) or 0x01).toByte(),
        ((saltBytes[1] and 0x55) or 0x02).toByte(),
        ((saltBytes[2] and 0xAA) or 0x04).toByte(),
        ((saltBytes[3] and 0x55) or 0x08).toByte(),
      )
    val encrypted = rc4Encrypt(String(byteArrayOf(0xD3.toByte()), StandardCharsets.ISO_8859_1), String(bodyBytes, StandardCharsets.ISO_8859_1))
    val combined = prefixBytes + encrypted
    return customBase64Encode(combined, CUSTOM_B64_SHORT).trimEnd('=')
  }

  fun generateMsToken(length: Int = 107): String {
    val sb = StringBuilder(length)
    repeat(length) {
      sb.append(TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)])
    }
    return sb.toString()
  }

  fun extractCookieValue(cookieHeader: String, name: String): String {
    if (cookieHeader.isBlank()) return ""
    cookieHeader.split(";").forEach { part ->
      val eq = part.indexOf('=')
      if (eq > 0 && part.substring(0, eq).trim() == name) {
        return part.substring(eq + 1).trim()
      }
    }
    return ""
  }

  fun parseCookieMap(cookieHeader: String): LinkedHashMap<String, String> {
    val map = linkedMapOf<String, String>()
    if (cookieHeader.isBlank()) return map
    cookieHeader.split(";").forEach { part ->
      val eq = part.indexOf('=')
      if (eq > 0) {
        val k = part.substring(0, eq).trim()
        val v = part.substring(eq + 1).trim()
        if (k.isNotBlank() && v.isNotBlank()) {
          map[k] = v
        }
      }
    }
    return map
  }

  fun mergeCookieStrings(existing: String, incomingCookies: List<String>): String {
    val map = parseCookieMap(existing)
    incomingCookies.forEach { raw ->
      // Handles either a single Set-Cookie header ("k=v; Path=/; ...") or a full document cookie header ("k1=v1; k2=v2")
      val segments =
        if (raw.contains("Path=", ignoreCase = true) ||
          raw.contains("Expires=", ignoreCase = true) ||
          raw.contains("Domain=", ignoreCase = true) ||
          raw.contains("Max-Age=", ignoreCase = true)
        ) {
          listOf(raw.substringBefore(";"))
        } else {
          raw.split(";")
        }
      segments.forEach { pair ->
        val eq = pair.indexOf('=')
        if (eq > 0) {
          val k = pair.substring(0, eq).trim()
          val v = pair.substring(eq + 1).trim()
          if (k.isNotBlank() && v.isNotBlank()) {
            map[k] = v
          }
        }
      }
    }
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
  }

  fun buildSignedQueryUrl(
    baseUrl: String,
    params: Map<String, String>,
    userAgent: String,
  ): String {
    val encodedParams =
      params.entries.joinToString("&") { (k, v) ->
        "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
      }
    val bogus = generate(encodedParams, userAgent)
    val separator = if (baseUrl.contains('?')) "&" else "?"
    return "$baseUrl$separator$encodedParams&a_bogus=${URLEncoder.encode(bogus, "UTF-8")}"
  }

  private fun rc4Encrypt(key: String, data: String): ByteArray {
    val s = IntArray(256) { it }
    var j = 0
    val keyLen = key.length
    for (i in 0 until 256) {
      j = (j + s[i] + (key[i % keyLen].code and 0xFF)) and 0xFF
      val tmp = s[i]
      s[i] = s[j]
      s[j] = tmp
    }
    var i = 0
    j = 0
    val out = ByteArray(data.length)
    for (k in data.indices) {
      i = (i + 1) and 0xFF
      j = (j + s[i]) and 0xFF
      val tmp = s[i]
      s[i] = s[j]
      s[j] = tmp
      val t = (s[i] + s[j]) and 0xFF
      out[k] = ((data[k].code and 0xFF) xor s[t]).toByte()
    }
    return out
  }

  private fun customBase64Encode(input: ByteArray, alphabet: String): String {
    val sb = StringBuilder((input.size * 4 + 2) / 3)
    var i = 0
    while (i < input.size) {
      val b0 = input[i].toInt() and 0xFF
      val hasB1 = i + 1 < input.size
      val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
      val hasB2 = i + 2 < input.size
      val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

      val triple = (b0 shl 16) or (b1 shl 8) or b2
      sb.append(alphabet[(triple ushr 18) and 0x3F])
      sb.append(alphabet[(triple ushr 12) and 0x3F])
      sb.append(if (hasB1) alphabet[(triple ushr 6) and 0x3F] else '=')
      sb.append(if (hasB2) alphabet[triple and 0x3F] else '=')
      i += 3
    }
    return sb.toString()
  }

  internal fun sm3Digest(message: ByteArray): ByteArray {
    val bitLen = message.size.toLong() * 8L
    val padZeroLen = ((56 - ((message.size + 1) % 64)) + 64) % 64
    val padded = ByteArray(message.size + 1 + padZeroLen + 8)
    System.arraycopy(message, 0, padded, 0, message.size)
    padded[message.size] = 0x80.toByte()
    for (i in 0 until 8) {
      padded[padded.size - 1 - i] = ((bitLen ushr (8 * i)) and 0xFFL).toByte()
    }

    val iv =
      intArrayOf(
        0x7380166F,
        0x4914B2B9,
        0x172442D7,
        0xDA8A0600.toInt(),
        0xA96F30BC.toInt(),
        0x163138AA,
        0xE38DEE4D.toInt(),
        0xB0FB0E4E.toInt(),
      )

    fun rotL(x: Int, n: Int): Int {
      val shift = n and 31
      return (x shl shift) or (x ushr (32 - shift))
    }

    fun p0(x: Int) = x xor rotL(x, 9) xor rotL(x, 17)
    fun p1(x: Int) = x xor rotL(x, 15) xor rotL(x, 23)
    fun ff(j: Int, x: Int, y: Int, z: Int) =
      if (j < 16) x xor y xor z else (x and y) or (x and z) or (y and z)
    fun gg(j: Int, x: Int, y: Int, z: Int) =
      if (j < 16) x xor y xor z else (x and y) or (x.inv() and z)

    val w = IntArray(68)
    val wPrime = IntArray(64)
    val blocks = padded.size / 64

    for (b in 0 until blocks) {
      val offset = b * 64
      for (i in 0 until 16) {
        val pos = offset + i * 4
        w[i] =
          ((padded[pos].toInt() and 0xFF) shl 24) or
            ((padded[pos + 1].toInt() and 0xFF) shl 16) or
            ((padded[pos + 2].toInt() and 0xFF) shl 8) or
            (padded[pos + 3].toInt() and 0xFF)
      }
      for (j in 16 until 68) {
        w[j] = p1(w[j - 16] xor w[j - 9] xor rotL(w[j - 3], 15)) xor rotL(w[j - 13], 7) xor w[j - 6]
      }
      for (j in 0 until 64) {
        wPrime[j] = w[j] xor w[j + 4]
      }

      var a = iv[0]
      var bReg = iv[1]
      var c = iv[2]
      var d = iv[3]
      var e = iv[4]
      var f = iv[5]
      var g = iv[6]
      var h = iv[7]

      for (j in 0 until 64) {
        val tj = if (j < 16) 0x79CC4519 else 0x7A879D8A
        val ss1 = rotL(rotL(a, 12) + e + rotL(tj, j % 32), 7)
        val ss2 = ss1 xor rotL(a, 12)
        val tt1 = ff(j, a, bReg, c) + d + ss2 + wPrime[j]
        val tt2 = gg(j, e, f, g) + h + ss1 + w[j]
        d = c
        c = rotL(bReg, 9)
        bReg = a
        a = tt1
        h = g
        g = rotL(f, 19)
        f = e
        e = p0(tt2)
      }

      iv[0] = iv[0] xor a
      iv[1] = iv[1] xor bReg
      iv[2] = iv[2] xor c
      iv[3] = iv[3] xor d
      iv[4] = iv[4] xor e
      iv[5] = iv[5] xor f
      iv[6] = iv[6] xor g
      iv[7] = iv[7] xor h
    }

    val out = ByteArray(32)
    for (i in 0 until 8) {
      out[i * 4] = ((iv[i] ushr 24) and 0xFF).toByte()
      out[i * 4 + 1] = ((iv[i] ushr 16) and 0xFF).toByte()
      out[i * 4 + 2] = ((iv[i] ushr 8) and 0xFF).toByte()
      out[i * 4 + 3] = (iv[i] and 0xFF).toByte()
    }
    return out
  }
}
