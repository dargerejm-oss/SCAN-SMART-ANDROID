package com.jmdargere.scansmart.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Ce qui a ete enregistre (pour l'envoyer, le partager ou l'ouvrir). */
data class Resultat(val nom: String, val uris: List<Uri>, val octets: Long, val pdf: Boolean, val pages: Int, val tropGros: Boolean)

/** Un document deja enregistre (liste « Mes documents » de l'accueil). */
data class DocEnregistre(val uri: Uri, val nom: String, val octets: Long, val date: Long, val pdf: Boolean)

/**
 * Enregistrement en PDF ou en JPEG, avec la taille limitee (2 Mo par defaut) pour que ca passe par mail.
 * Le PDF est ecrit directement (chaque page = une image JPEG), donc sa taille se calcule exactement :
 * on essaie une bonne qualite, et si c'est trop gros on baisse la qualite puis la taille des pages.
 */
object Export {

    const val DOSSIER_PDF = "Documents/Scan Smart/"
    const val DOSSIER_JPEG = "Pictures/Scan Smart/"

    /** Un essai de compression : taille du plus grand cote et qualite JPEG. */
    private data class Essai(val cote: Int, val qualite: Int)

    /** Compresse toutes les pages pour que l'ensemble tienne dans [budget] octets. */
    fun compresser(fichiers: List<File>, budget: Long, nb: Boolean, progress: (String, Int) -> Unit): Pair<List<ByteArray>, Boolean> {
        val n = fichiers.size
        // marge pour l'enveloppe du PDF et l'envoi par mail
        val cible = if (budget == Long.MAX_VALUE) Long.MAX_VALUE
                    else ((budget * 0.95).toLong() - 2_000L * n).coerceAtLeast(budget / 2)
        var essai = Essai(2200, 85)
        var tour = 0
        while (true) {
            tour++
            // le sablier : 1er essai 0-50 %, 2e 50-80 %, ensuite 80-95 %
            val (de, a) = when (tour) { 1 -> 0 to 50; 2 -> 50 to 80; else -> 80 to 95 }
            val pages = fichiers.mapIndexed { i, f ->
                progress(if (tour == 1) "Préparation de la page ${i + 1} sur $n" else "Réduction de la taille : page ${i + 1} sur $n",
                    de + (a - de) * i / n)
                encoder(f, essai, nb)
            }
            val total = pages.sumOf { it.size.toLong() }
            if (total <= cible) return pages to false
            if (essai.cote <= 600 && essai.qualite <= 40 || tour >= 6) return pages to true
            // prochain essai, d'apres le rapport entre la taille obtenue et la taille voulue
            val r = cible.toDouble() / total
            essai = if (tour == 1 && r >= 0.5) {
                // il manque peu : on baisse seulement la qualite (le texte reste aussi net)
                Essai(essai.cote, when { r >= 0.8 -> 72; r >= 0.65 -> 62; else -> 52 })
            } else {
                // la taille d'un JPEG suit a peu pres le nombre de points : cote * racine(r), avec un peu de marge
                val q = if (essai.qualite > 60) 60 else (essai.qualite - 5).coerceAtLeast(40)
                val gainQualite = if (essai.qualite > 60) 0.8 else 0.92
                val k = sqrt((r / gainQualite).coerceAtMost(1.0)) * 0.95
                Essai((essai.cote * k).roundToInt().coerceAtLeast(600).coerceAtMost(essai.cote - 50), q)
            }
        }
    }

    private fun encoder(f: File, e: Essai, nb: Boolean): ByteArray {
        var b = Images.lire(f, e.cote)
        if (nb) { val g = Images.noirEtBlanc(b); b.recycle(); b = g }
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, e.qualite, out)
        b.recycle()
        return out.toByteArray()
    }

    /** Largeur et hauteur d'une image JPEG (lues dans son en-tete). */
    private fun dimensions(jpeg: ByteArray): Pair<Int, Int> {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        return o.outWidth to o.outHeight
    }

    /** Ecrit un PDF tout simple : une page par image, largeur A4, hauteur selon la page. */
    fun ecrirePdf(pages: List<ByteArray>, titre: String, out: OutputStream) {
        val buf = ByteArrayOutputStream()
        val positions = ArrayList<Int>()
        fun txt(s: String) = buf.write(s.toByteArray(Charsets.ISO_8859_1))
        fun objet(num: Int, corps: () -> Unit) {
            while (positions.size < num) positions.add(0)
            positions[num - 1] = buf.size()
            txt("$num 0 obj\n"); corps(); txt("\nendobj\n")
        }
        txt("%PDF-1.4\n%âãÏÓ\n")
        val n = pages.size
        // objets : 1 catalogue, 2 liste des pages, 3 infos, puis pour chaque page : page, contenu, image
        val kids = (0 until n).joinToString(" ") { "${4 + it * 3} 0 R" }
        objet(1) { txt("<< /Type /Catalog /Pages 2 0 R >>") }
        objet(2) { txt("<< /Type /Pages /Kids [$kids] /Count $n >>") }
        val titreHex = "FEFF" + titre.toCharArray().joinToString("") { "%04X".format(it.code) }
        objet(3) { txt("<< /Title <$titreHex> /Producer (Scan Smart) >>") }
        pages.forEachIndexed { i, jpeg ->
            val (w, h) = dimensions(jpeg)
            val pw = 595.28
            val ph = pw * h / max(w, 1)
            val o = 4 + i * 3
            val l = String.format(java.util.Locale.US, "%.2f", pw)
            val ht = String.format(java.util.Locale.US, "%.2f", ph)
            objet(o) { txt("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $l $ht] /Resources << /XObject << /Im$i ${o + 2} 0 R >> >> /Contents ${o + 1} 0 R >>") }
            val contenu = "q $l 0 0 $ht 0 0 cm /Im$i Do Q"
            objet(o + 1) { txt("<< /Length ${contenu.length} >>\nstream\n$contenu\nendstream") }
            objet(o + 2) {
                txt("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
                buf.write(jpeg)
                txt("\nendstream")
            }
        }
        val xref = buf.size()
        txt("xref\n0 ${positions.size + 1}\n0000000000 65535 f \n")
        for (p in positions) txt("%010d 00000 n \n".format(p))
        txt("trailer\n<< /Size ${positions.size + 1} /Root 1 0 R /Info 3 0 R >>\nstartxref\n$xref\n%%EOF\n")
        buf.writeTo(out)
    }

    /** Place un fichier dans Documents/Scan Smart ou Pictures/Scan Smart (visible dans l'appli Fichiers et la galerie). */
    private fun creer(ctx: Context, nom: String, mime: String, image: Boolean, ecrire: (OutputStream) -> Unit): Uri {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nom)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (image) DOSSIER_JPEG else DOSSIER_PDF)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val coll = if (image) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                   else MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val r = ctx.contentResolver
        val uri = r.insert(coll, v) ?: throw IllegalStateException("Impossible de créer le fichier")
        try {
            r.openOutputStream(uri)?.use(ecrire) ?: throw IllegalStateException("Impossible d'écrire le fichier")
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            // le fichier inacheve (vide) n'est pas laisse dans le dossier
            runCatching { r.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    /** Enlève ce qui est interdit dans un nom de fichier. */
    fun nomPropre(nom: String): String = nom.replace(Regex("[\\\\/:*?\"<>|]"), "-").trim().ifEmpty { "Scan" }.take(80)

    fun enregistrer(ctx: Context, fichiers: List<File>, nom: String, r: Reglages, progress: (String, Int) -> Unit): Resultat {
        val propre = nomPropre(nom)
        val (pages, tropGros) = compresser(fichiers, r.octetsMax, r.noirEtBlanc, progress)
        progress("Enregistrement…", 96)
        return if (r.pdf) {
            val uri = creer(ctx, "$propre.pdf", "application/pdf", false) { ecrirePdf(pages, propre, it) }
            val taille = ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: pages.sumOf { it.size.toLong() }
            // le vrai nom (Android ajoute « (1) » si un document porte deja ce nom)
            val vraiNom = runCatching {
                ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "$propre.pdf"
            Resultat(vraiNom, listOf(uri), taille, true, pages.size, tropGros)
        } else {
            val uris = pages.mapIndexed { i, jpeg ->
                val n = if (pages.size == 1) "$propre.jpg" else "$propre - page ${i + 1}.jpg"
                creer(ctx, n, "image/jpeg", true) { it.write(jpeg) }
            }
            Resultat(if (pages.size == 1) "$propre.jpg" else "$propre (${pages.size} images)", uris,
                pages.sumOf { it.size.toLong() }, false, pages.size, tropGros)
        }
    }

    /** Les documents enregistres par l'appli (les plus recents d'abord). */
    fun liste(ctx: Context, max: Int = 40): List<DocEnregistre> {
        val out = ArrayList<DocEnregistre>()
        val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.MIME_TYPE)
        for ((coll, dossier) in listOf(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to DOSSIER_PDF,
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to DOSSIER_JPEG)) {
            runCatching {
                ctx.contentResolver.query(coll, cols, "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(dossier),
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                    while (c.moveToNext()) {
                        val mime = c.getString(4) ?: ""
                        if (coll == MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) && mime != "application/pdf") continue
                        out += DocEnregistre(android.content.ContentUris.withAppendedId(coll, c.getLong(0)), c.getString(1) ?: "",
                            c.getLong(2), c.getLong(3) * 1000, mime == "application/pdf")
                    }
                }
            }
        }
        return out.sortedByDescending { it.date }.take(max)
    }
}
