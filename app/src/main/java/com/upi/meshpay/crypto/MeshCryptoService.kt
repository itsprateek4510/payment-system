package com.upi.meshpay.crypto

import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

@Serializable
data class PaymentInstructionPayload(
    val senderVpa: String,
    val receiverVpa: String,
    val amount: Double,
    val nonce: String,
    val signedAt: Long,
    val pinHash: String? = null
)

data class EncryptedPacketResult(
    val ciphertext: String,
    val packetHash: String
)

object MeshCryptoService {
    private const val RSA_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
    private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val AES_KEY_BITS = 256
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val RSA_ENCRYPTED_KEY_BYTES = 256

    private val rng = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    fun generateRsaKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(2048)
        return gen.generateKeyPair()
    }

    fun encodePublicKey(publicKey: PublicKey): String =
        Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)

    fun encodePrivateKey(privateKey: PrivateKey): String =
        Base64.encodeToString(privateKey.encoded, Base64.NO_WRAP)

    fun decodePublicKey(spkiBase64: String): PublicKey {
        val bytes = Base64.decode(spkiBase64.trim(), Base64.DEFAULT)
        return KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes))
    }

    fun decodePrivateKey(pkcs8Base64: String): PrivateKey {
        val bytes = Base64.decode(pkcs8Base64.trim(), Base64.DEFAULT)
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    /**
     * Exact wire format matching Spring Boot CryptoService & web meshCrypto.ts:
     * [256B RSA-OAEP(SHA-256) encrypted AES-256 key][12B IV][AES-GCM ciphertext + 16B tag]
     */
    fun encrypt(payload: PaymentInstructionPayload, serverPublicKeyB64: String): EncryptedPacketResult {
        val serverPublicKey = decodePublicKey(serverPublicKeyB64)
        val plaintext = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)

        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(AES_KEY_BITS)
        val aesKey: SecretKey = keyGen.generateKey()

        val iv = ByteArray(GCM_IV_BYTES).also { rng.nextBytes(it) }
        val aesCipher = Cipher.getInstance(AES_TRANSFORMATION)
        aesCipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val aesCiphertext = aesCipher.doFinal(plaintext)

        val rsaCipher = Cipher.getInstance(RSA_TRANSFORMATION)
        val oaep = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT
        )
        rsaCipher.init(Cipher.ENCRYPT_MODE, serverPublicKey, oaep)
        val encryptedAesKey = rsaCipher.doFinal(aesKey.encoded)

        val buf = ByteBuffer.allocate(encryptedAesKey.size + iv.size + aesCiphertext.size)
        buf.put(encryptedAesKey)
        buf.put(iv)
        buf.put(aesCiphertext)

        val ciphertext = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
        val packetHash = hashCiphertext(ciphertext)
        return EncryptedPacketResult(ciphertext = ciphertext, packetHash = packetHash)
    }

    fun decrypt(base64Ciphertext: String, serverPrivateKeyB64: String): PaymentInstructionPayload {
        val privateKey = decodePrivateKey(serverPrivateKeyB64)
        val all = Base64.decode(base64Ciphertext.trim(), Base64.DEFAULT)
        if (all.size < RSA_ENCRYPTED_KEY_BYTES + GCM_IV_BYTES + (GCM_TAG_BITS / 8)) {
            throw IllegalArgumentException("Ciphertext too short or corrupted")
        }

        val encryptedAesKey = ByteArray(RSA_ENCRYPTED_KEY_BYTES)
        val iv = ByteArray(GCM_IV_BYTES)
        val aesCiphertext = ByteArray(all.size - RSA_ENCRYPTED_KEY_BYTES - GCM_IV_BYTES)

        val buf = ByteBuffer.wrap(all)
        buf.get(encryptedAesKey)
        buf.get(iv)
        buf.get(aesCiphertext)

        val rsaCipher = Cipher.getInstance(RSA_TRANSFORMATION)
        val oaep = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT
        )
        rsaCipher.init(Cipher.DECRYPT_MODE, privateKey, oaep)
        val aesKeyBytes = rsaCipher.doFinal(encryptedAesKey)
        val aesKey = SecretKeySpec(aesKeyBytes, "AES")

        val aesCipher = Cipher.getInstance(AES_TRANSFORMATION)
        aesCipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = aesCipher.doFinal(aesCiphertext)

        return json.decodeFromString(String(plaintext, StandardCharsets.UTF_8))
    }

    fun hashCiphertext(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
