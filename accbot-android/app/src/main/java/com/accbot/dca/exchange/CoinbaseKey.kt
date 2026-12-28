package com.accbot.dca.exchange

import org.json.JSONException
import org.json.JSONObject
import java.math.BigInteger
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64

/** The stored secret is not an ECDSA private key, so no request can be signed with it. */
internal class UnsupportedCoinbaseKeyException :
    IllegalArgumentException("Coinbase needs an API key with the ECDSA signature algorithm")

/**
 * A Coinbase Developer Platform API key. Each request carries its own short-lived JWT signed
 * with the key (ES256). Coinbase expired its older HMAC keys in February 2025.
 *
 * @param name key name, `organizations/{org_id}/apiKeys/{key_id}`
 * @param secret EC private key in PEM. Line breaks may be missing or written as `\n`, because
 *  the key is often pasted into a single-line field or copied from the downloaded JSON.
 * @throws UnsupportedCoinbaseKeyException for any other kind of key
 */
internal class CoinbaseKey(private val name: String, secret: String) {

    private val privateKey: PrivateKey = parsePrivateKey(secret)

    /** Token for one request. [path] may contain a query, which Coinbase leaves out of the token. */
    fun bearerToken(method: String, host: String, path: String, now: Instant = Instant.now()): String {
        val header = JSONObject()
            .put("alg", "ES256")
            .put("typ", "JWT")
            .put("kid", name)
            .put("nonce", randomNonce())
        val claims = JSONObject()
            .put("sub", name)
            .put("iss", "cdp")
            .put("nbf", now.epochSecond)
            .put("exp", now.epochSecond + TOKEN_LIFETIME_SECONDS)
            .put("uri", "$method $host${path.substringBefore('?')}")
        val content = "${encode(header.toString().toByteArray())}.${encode(claims.toString().toByteArray())}"
        return "$content.${encode(sign(content.toByteArray()))}"
    }

    private fun sign(content: ByteArray): ByteArray {
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(content)
            sign()
        }
        // Java returns SEQUENCE { INTEGER r, INTEGER s }; a JWT needs r and s as 32 bytes each.
        val rEnd = DER_FIRST_VALUE + der[DER_FIRST_VALUE - 1]
        val r = der.copyOfRange(DER_FIRST_VALUE, rEnd)
        val s = der.copyOfRange(rEnd + DER_HEADER, der.size)
        return toFixedSize(r) + toFixedSize(s)
    }

    private fun toFixedSize(value: ByteArray): ByteArray {
        val digits = value.dropWhile { it == 0.toByte() }
        return ByteArray(P256_BYTES - digits.size) + digits
    }

    companion object {
        private const val TOKEN_LIFETIME_SECONDS = 120L
        private const val NONCE_BYTES = 16
        private const val P256_BYTES = 32
        private const val DER_HEADER = 2
        private const val DER_FIRST_VALUE = 4
        private const val DER_SEQUENCE = 0x30
        private const val DER_OCTET_STRING = 0x04
        private const val DER_LONG_LENGTH = 0x80

        private val PEM = Regex("-----BEGIN (EC )?PRIVATE KEY-----(.+?)-----END", RegexOption.DOT_MATCHES_ALL)

        /** Version 0 and the algorithm "EC key on P-256", which PKCS#8 puts before the key. */
        private val PKCS8_EC_P256_PREFIX =
            BigInteger("020100301306072a8648ce3d020106082a8648ce3d030107", 16).toByteArray()

        /** Whether requests can be signed with [secret], checked without contacting Coinbase. */
        fun isSupported(secret: String): Boolean =
            try {
                parsePrivateKey(secret)
                true
            } catch (_: UnsupportedCoinbaseKeyException) {
                false
            }

        /**
         * Splits a pasted key into its name and secret. Accepts the JSON file Coinbase offers
         * for download, or the key name on the first line followed by the PEM. Null for other text.
         */
        fun splitPasted(text: String): Pair<String, String>? {
            val trimmed = text.trim()
            val pair = try {
                val json = JSONObject(trimmed)
                json.optString("name") to json.optString("privateKey")
            } catch (_: JSONException) {
                trimmed.substringBefore('\n').trim() to trimmed.substringAfter('\n', "").trim()
            }
            return pair.takeIf { (name, secret) -> name.isNotEmpty() && PEM.containsMatchIn(secret) }
        }

        private fun parsePrivateKey(secret: String): PrivateKey {
            val (type, body) = PEM.find(secret.replace("\\n", "\n"))?.destructured
                ?: throw UnsupportedCoinbaseKeyException()
            val key = try {
                // The MIME decoder skips line breaks and spaces.
                val der = Base64.getMimeDecoder().decode(body)
                // Coinbase uses the older "EC PRIVATE KEY" form, Java reads only PKCS#8.
                val pkcs8 = if (type.isEmpty()) der else wrapAsPkcs8(der)
                KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: GeneralSecurityException) {
                null
            }
            val isP256 = (key as? ECPrivateKey)?.params?.order?.bitLength() == P256_BYTES * Byte.SIZE_BITS
            return key?.takeIf { isP256 } ?: throw UnsupportedCoinbaseKeyException()
        }

        private fun wrapAsPkcs8(ecPrivateKey: ByteArray): ByteArray =
            derValue(DER_SEQUENCE, PKCS8_EC_P256_PREFIX + derValue(DER_OCTET_STRING, ecPrivateKey))

        private fun derValue(tag: Int, content: ByteArray): ByteArray {
            val size = BigInteger.valueOf(content.size.toLong()).toByteArray().dropWhile { it == 0.toByte() }
            val isShort = content.size <= Byte.MAX_VALUE
            val length = if (isShort) size else listOf((DER_LONG_LENGTH or size.size).toByte()) + size
            return byteArrayOf(tag.toByte()) + length + content
        }

        private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        private fun randomNonce(): String =
            ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    }
}
