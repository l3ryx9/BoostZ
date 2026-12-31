package app.boostz.money

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Vérifie la signature d'un achat avec la clé de licence de la Play Console.
 * Clé absente (non configurée) : la vérification locale est ignorée, seul Google Play fait foi.
 */
@OptIn(ExperimentalEncodingApi::class) // java.util.Base64 n'existe que depuis Android 8
object PurchaseVerifier {
    fun accepts(licenseKey: String, json: String, signature: String): Boolean {
        if (licenseKey.isBlank()) return true
        return runCatching {
            val key = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(Base64.Default.decode(licenseKey.trim())))
            Signature.getInstance("SHA1withRSA").run {
                initVerify(key)
                update(json.toByteArray())
                verify(Base64.Default.decode(signature))
            }
        }.getOrDefault(false)
    }
}
