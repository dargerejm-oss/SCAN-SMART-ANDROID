package com.jmdargere.scansmart.data

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 1.2 : PDF protege par mot de passe, selon la norme PDF (gestionnaire « Standard », revision 4, AES 128 bits).
 * Tous les lecteurs de PDF (Adobe, Chrome, Gmail, l'appli Fichiers...) demandent alors le mot de passe a l'ouverture.
 * Le mot de passe n'est jamais garde par l'appli.
 */
class Chiffrement(motDePasse: String) {

    private val pad = byteArrayOf(
        0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41, 0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
        0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(), 0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A)

    /** Toutes les autorisations (imprimer, copier...) : le mot de passe sert seulement a ouvrir. */
    val permissions = -4
    val id: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val o: ByteArray
    val u: ByteArray
    private val cle: ByteArray

    init {
        // les PDF n'acceptent que les caracteres « latins » dans un mot de passe de cette revision
        val mdp = motDePasse.toByteArray(Charsets.ISO_8859_1)
        val p = (mdp.take(32) + pad.take(32 - mdp.size.coerceAtMost(32))).toByteArray()
        // O (algorithme 3) : mot de passe proprietaire = le meme
        var h = md5(p)
        repeat(50) { h = md5(h) }
        val cleO = h.copyOf(16)
        var x = rc4(cleO, p)
        for (i in 1..19) x = rc4(ByteArray(16) { (cleO[it].toInt() xor i).toByte() }, x)
        o = x
        // cle du fichier (algorithme 2)
        val md = MessageDigest.getInstance("MD5")
        md.update(p); md.update(o)
        md.update(byteArrayOf(permissions.toByte(), (permissions shr 8).toByte(), (permissions shr 16).toByte(), (permissions shr 24).toByte()))
        md.update(id)
        var k = md.digest()
        repeat(50) { k = md5(k.copyOf(16)) }
        cle = k.copyOf(16)
        // U (algorithme 5)
        var y = rc4(cle, md5(pad + id))
        for (i in 1..19) y = rc4(ByteArray(16) { (cle[it].toInt() xor i).toByte() }, y)
        u = y + ByteArray(16)
    }

    /** Chiffre le contenu d'un objet (AES-CBC, vecteur aleatoire place devant), comme le veut la norme (« AESV2 »). */
    fun chiffrer(num: Int, data: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(cle)
        md.update(byteArrayOf(num.toByte(), (num shr 8).toByte(), (num shr 16).toByte(), 0, 0))
        md.update(byteArrayOf(0x73, 0x41, 0x6C, 0x54)) // « sAlT »
        val k = md.digest().copyOf(16)
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), IvParameterSpec(iv))
        return iv + c.doFinal(data)
    }

    /** Le dictionnaire /Encrypt a placer dans le PDF. */
    fun dictionnaire(): String =
        "<< /Filter /Standard /V 4 /R 4 /Length 128 /CF << /StdCF << /AuthEvent /DocOpen /CFM /AESV2 /Length 16 >> >> " +
            "/StmF /StdCF /StrF /StdCF /O <${hex(o)}> /U <${hex(u)}> /P $permissions >>"

    fun idHex() = hex(id)

    companion object {
        fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        private fun md5(b: ByteArray): ByteArray = MessageDigest.getInstance("MD5").digest(b)

        /** RC4 (sert seulement au calcul des cles O et U, comme l'exige la norme). */
        private fun rc4(cle: ByteArray, data: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0 until 256) {
                j = (j + s[i] + (cle[i % cle.size].toInt() and 0xFF)) and 0xFF
                val t = s[i]; s[i] = s[j]; s[j] = t
            }
            var i = 0; j = 0
            return ByteArray(data.size) { n ->
                i = (i + 1) and 0xFF
                j = (j + s[i]) and 0xFF
                val t = s[i]; s[i] = s[j]; s[j] = t
                (data[n].toInt() xor s[(s[i] + s[j]) and 0xFF]).toByte()
            }
        }

        /** Le mot de passe ne doit contenir que des caracteres acceptes par cette norme (pas d'emoji). */
        fun motDePasseValide(m: String) = m.length in 4..32 && m.all { it.code in 32..255 }
    }
}
