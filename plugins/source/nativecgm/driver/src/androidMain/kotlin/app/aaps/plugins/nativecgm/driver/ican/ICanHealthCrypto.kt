/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.icanhealth. See NOTICE. */
// JugglucoNG — iCanHealth (Sinocare iCan i3/i6/i7) Driver
// ICanHealthCrypto.kt — firmware-selected AES helpers for iCan glucose and auth.

package app.aaps.plugins.nativecgm.driver.ican

import app.aaps.plugins.nativecgm.driver.DriverLog as Log
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object ICanHealthCrypto {

    private const val TAG = "ICanHealthCrypto"

    /**
     * Decrypt a single 16-byte AES-128-ECB block.
     *
     * @param ciphertext 16 bytes of encrypted data
     * @param key 16 bytes AES key
     * @return 16 bytes of plaintext, or null on failure
     */
    fun decryptBlock(ciphertext: ByteArray, key: ByteArray): ByteArray? {
        if (ciphertext.size != 16 || key.size != 16) {
            Log.e(TAG, "decryptBlock: invalid sizes ciphertext=${ciphertext.size} key=${key.size}")
            return null
        }
        return try {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            Log.e(TAG, "decryptBlock failed: ${e.message}")
            null
        }
    }

    /**
     * Encrypt a single 16-byte AES-128-ECB block.
     *
     * @param plaintext 16 bytes of data
     * @param key 16 bytes AES key
     * @return 16 bytes of ciphertext, or null on failure
     */
    fun encryptBlock(plaintext: ByteArray, key: ByteArray): ByteArray? {
        if (plaintext.size != 16 || key.size != 16) return null
        return try {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            cipher.doFinal(plaintext)
        } catch (e: Exception) {
            Log.e(TAG, "encryptBlock failed: ${e.message}")
            null
        }
    }

    /**
     * Encrypt a payload with AES-128-CBC and PKCS padding.
     *
     * Android exposes PKCS7-compatible AES/CBC padding via PKCS5Padding.
     */
    fun encryptCbcPkcs7(plaintext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray? {
        if (key.size != 16 || iv.size != 16) {
            Log.e(TAG, "encryptCbcPkcs7: invalid key/iv sizes key=${key.size} iv=${iv.size}")
            return null
        }
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher.doFinal(plaintext)
        } catch (e: Exception) {
            Log.e(TAG, "encryptCbcPkcs7 failed: ${e.message}")
            null
        }
    }

    fun decryptCbcPkcs7(ciphertext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray? {
        if (key.size != 16 || iv.size != 16) {
            Log.e(TAG, "decryptCbcPkcs7: invalid key/iv sizes key=${key.size} iv=${iv.size}")
            return null
        }
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            Log.e(TAG, "decryptCbcPkcs7 failed: ${e.message}")
            null
        }
    }

    /**
     * Convert a 16-character ASCII string to a 16-byte AES key.
     *
     * @param asciiKey 16-character ASCII string
     * @return 16-byte key, or null if length mismatch
     */
    fun keyFromASCII(asciiKey: String): ByteArray? {
        if (asciiKey.length != 16) {
            Log.e(TAG, "keyFromASCII: expected 16 chars, got ${asciiKey.length}")
            return null
        }
        return asciiKey.toByteArray(Charsets.US_ASCII)
    }
}
