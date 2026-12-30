package com.accbot.dca.exchange

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** A key pair made for one test, in the PEM form in which Coinbase hands out its keys. */
internal class TestCoinbaseKey(curve: String = "secp256r1") {
    private val pair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec(curve))
        generateKeyPair()
    }
    private val public = pair.public as ECPublicKey

    /** "BEGIN PRIVATE KEY" */
    val pkcs8Pem = pem("PRIVATE KEY", pair.private.encoded)

    /** "BEGIN EC PRIVATE KEY": version, key, P-256 and the public point. */
    val pem = pem(
        "EC PRIVATE KEY",
        hex("30770201010420") + fixed((pair.private as ECPrivateKey).s) +
            hex("a00a06082a8648ce3d030107a14403420004") + fixed(public.w.affineX) + fixed(public.w.affineY)
    )

    fun verifies(token: String): Boolean {
        val signature = Base64.getUrlDecoder().decode(token.substringAfterLast('.'))
        val (r, s) = signature.toList().chunked(SIZE).map { derInteger(it.toByteArray()) }
        return Signature.getInstance("SHA256withECDSA").run {
            initVerify(public)
            update(token.substringBeforeLast('.').toByteArray())
            signature.size == 2 * SIZE && verify(byteArrayOf(0x30, (r.size + s.size).toByte()) + r + s)
        }
    }

    private fun derInteger(value: ByteArray): ByteArray =
        BigInteger(1, value).toByteArray().let { byteArrayOf(0x02, it.size.toByte()) + it }

    private fun fixed(value: BigInteger): ByteArray =
        value.toByteArray().takeLast(SIZE).toByteArray().let { ByteArray(SIZE - it.size) + it }

    private fun hex(value: String) = value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun pem(type: String, der: ByteArray): String {
        val body = Base64.getMimeEncoder(LINE_LENGTH, "\n".toByteArray()).encodeToString(der)
        return "-----BEGIN $type-----\n$body\n-----END $type-----\n"
    }

    private companion object {
        const val SIZE = 32
        const val LINE_LENGTH = 64
    }
}
