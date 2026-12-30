package com.accbot.dca.exchange

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
internal class CoinbaseKeyTest {

    private val testKey = TestCoinbaseKey()
    private val now = Instant.ofEpochSecond(1_700_000_000)

    private fun token(secret: String = testKey.pem, path: String = "/api/v3/brokerage/accounts") =
        CoinbaseKey(NAME, secret).bearerToken("GET", "api.coinbase.com", path, now)

    private fun part(token: String, index: Int) =
        JSONObject(String(Base64.getUrlDecoder().decode(token.split('.')[index])))

    @Test
    fun `token carries what Coinbase asks for`() {
        val token = token(path = "/api/v3/brokerage/accounts?limit=250")
        val header = part(token, 0)
        val claims = part(token, 1)

        assertEquals("ES256", header.getString("alg"))
        assertEquals(NAME, header.getString("kid"))
        assertEquals(NAME, claims.getString("sub"))
        assertEquals("cdp", claims.getString("iss"))
        assertEquals(now.epochSecond, claims.getLong("nbf"))
        assertEquals(now.epochSecond + 120, claims.getLong("exp"))
        assertEquals("GET api.coinbase.com/api/v3/brokerage/accounts", claims.getString("uri"))
    }

    @Test
    fun `signature is valid for every token`() {
        // r and s are sometimes shorter than 32 bytes, so one token would not be enough.
        repeat(600) { assertTrue(testKey.verifies(token())) }
        assertFalse(TestCoinbaseKey().verifies(token()))
    }

    @Test
    fun `each token has its own nonce`() {
        assertNotEquals(part(token(), 0).getString("nonce"), part(token(), 0).getString("nonce"))
    }

    @Test
    fun `key is read however it was pasted`() {
        val pem = testKey.pem
        listOf(
            pem.trim(),
            pem.replace("\n", "\\n"),
            pem.replace("\n", " "),
            pem.replace("\n", ""),
            pem.replace("\n", "\r\n"),
            testKey.pkcs8Pem
        ).forEach { assertTrue(it, testKey.verifies(token(secret = it))) }
    }

    @Test
    fun `other kinds of keys are not supported`() {
        val ed25519 = Base64.getEncoder().encodeToString(ByteArray(64) { 1 })
        val damaged = testKey.pem.replaceAfter("-----\n", "MHcC\n-----END EC PRIVATE KEY-----")
        val otherCurve = TestCoinbaseKey("secp384r1").pkcs8Pem

        listOf("", "0123456789abcdef", ed25519, damaged, otherCurve).forEach {
            assertFalse(it, CoinbaseKey.isSupported(it))
        }
        assertTrue(CoinbaseKey.isSupported(testKey.pem))
    }

    @Test
    fun `pasted key is split into name and secret`() {
        val file = JSONObject().put("name", NAME).put("privateKey", testKey.pem).toString()

        listOf(file, "$NAME\n${testKey.pem}").forEach {
            val (name, secret) = CoinbaseKey.splitPasted(it)!!
            assertEquals(NAME, name)
            assertTrue(testKey.verifies(token(secret = secret)))
        }
        listOf("", NAME, "key\nsecret", "{}", testKey.pem).forEach { assertNull(it, CoinbaseKey.splitPasted(it)) }
    }

    private companion object {
        const val NAME = "organizations/org/apiKeys/id"
    }
}
