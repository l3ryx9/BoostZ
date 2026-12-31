package app.boostz

import app.boostz.money.PurchaseVerifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class PurchaseVerifierTest {
    private val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val key = Base64.getEncoder().encodeToString(pair.public.encoded)

    private fun sign(json: String): String = Signature.getInstance("SHA1withRSA").run {
        initSign(pair.private)
        update(json.toByteArray())
        Base64.getEncoder().encodeToString(sign())
    }

    @Test fun signatureValide() {
        val json = """{"productId":"boostz_premium_lifetime"}"""
        assertTrue(PurchaseVerifier.accepts(key, json, sign(json)))
    }

    @Test fun achatFalsifieRefuse() {
        val json = """{"productId":"boostz_premium_lifetime"}"""
        assertFalse(PurchaseVerifier.accepts(key, json + " ", sign(json)))
        assertFalse(PurchaseVerifier.accepts(key, json, "n'importe quoi"))
        assertFalse(PurchaseVerifier.accepts("clé invalide", json, sign(json)))
    }

    @Test fun sansCleConfiguree() = assertTrue(PurchaseVerifier.accepts("", "{}", ""))
}
