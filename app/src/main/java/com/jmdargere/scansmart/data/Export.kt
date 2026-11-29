package com.jmdargere.scansmart.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Ce qui a ete enregistre (pour l'envoyer, le partager ou l'ouvrir). [ou] : ou trouver la version de bonne qualite. */
data class Resultat(val nom: String, val uris: List<Uri>, val octets: Long, val pdf: Boolean, val pages: Int, val ou: String)

/** Un document deja enregistre (liste « Mes documents » de l'accueil). */
data class DocEnregistre(val uri: Uri, val nom: String, val octets: Long, val date: Long, val pdf: Boolean)

/** Copie prete a partir (mail, WhatsApp...). [reduite] : copie plus legere que l'original ; [tropGros] : limite pas tenue. */
data class Envoi(val uris: List<Uri>, val pdf: Boolean, val sujet: String, val octets: Long, val reduite: Boolean,
                 val tropGros: Boolean, val parMail: Boolean)

/**
 * 1.1 : l'enregistrement garde TOUJOURS une version de bonne qualite sur le telephone.
 * Seule la copie envoyee (mail, WhatsApp) est reduite a la taille choisie (2 Mo par defaut).
 * Le PDF est ecrit directement (chaque page = une image JPEG), donc sa taille se calcule exactement.
 */
object Export {

    const val DOSSIER_PDF = "Documents/Scan Smart/"
    const val DOSSIER_JPEG = "Pictures/Scan Smart/"
    const val DOSSIER_PHOTOS = "Pictures/Photos numérisées/"

    /** Un essai de compression : taille du plus grand cote et qualite JPEG. */
    private data class Essai(val cote: Int, val qualite: Int)

    /**
     * Compresse [n] images pour que l'ensemble tienne dans [budget] octets.
     * [charger] (numero, cote maximal) donne l'image deja prete (rendu applique).
     */
    private fun compresser(n: Int, budget: Long, charger: (Int, Int) -> Bitmap, progress: (String, Int) -> Unit): Pair<List<ByteArray>, Boolean> {
        val cible = ((budget * 0.95).toLong() - 2_000L * n).coerceAtLeast(budget / 2)
        var essai = Essai(2200, 82)
        var tour = 0
        while (true) {
            tour++
            val (de, a) = when (tour) { 1 -> 0 to 50; 2 -> 50 to 80; else -> 80 to 95 }
            val pages = (0 until n).map { i ->
                progress("Réduction pour l'envoi : page ${i + 1} sur $n", de + (a - de) * i / n)
                jpeg(charger(i, essai.cote), essai.qualite)
            }
            val total = pages.sumOf { it.size.toLong() }
            if (total <= cible) return pages to false
            if (essai.cote <= 600 && essai.qualite <= 40 || tour >= 6) return pages to true
            val r = cible.toDouble() / total
            essai = if (tour == 1 && r >= 0.5) {
                Essai(essai.cote, when { r >= 0.8 -> 70; r >= 0.65 -> 62; else -> 52 })
            } else {
                val q = if (essai.qualite > 60) 60 else (essai.qualite - 5).coerceAtLeast(40)
                val gainQualite = if (essai.qualite > 60) 0.8 else 0.92
                val k = sqrt((r / gainQualite).coerceAtMost(1.0)) * 0.95
                Essai((essai.cote * k).roundToInt().coerceAtLeast(600).coerceAtMost(essai.cote - 50), q)
            }
        }
    }

    /** Encode en JPEG (et libere l'image). */
    private fun jpeg(b: Bitmap, qualite: Int): ByteArray {
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, qualite, out)
        b.recycle()
        return out.toByteArray()
    }

    /** Une page du document en cours, avec le rendu choisi. */
    fun pagePrete(f: File, cote: Int, r: Reglages): Bitmap {
        val b = Images.lire(f, cote)
        val t = Images.rendu(b, r.rendu, r.contraste)
        if (t !== b) b.recycle()
        return t
    }

    /** Largeur et hauteur d'une image JPEG (lues dans son en-tete). */
    private fun dimensions(jpeg: ByteArray): Pair<Int, Int> {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o)
        return o.outWidth to o.outHeight
    }

    /**
     * Ecrit un PDF tout simple : une page par image, largeur A4, hauteur selon la page.
     * 1.2 : avec [motDePasse], le PDF est chiffre (AES 128) et demande le mot de passe a l'ouverture.
     */
    fun ecrirePdf(pages: List<ByteArray>, titre: String, out: OutputStream, motDePasse: String? = null) {
        val chiffre = motDePasse?.let { Chiffrement(it) }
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
        // un PDF chiffre devrait aussi chiffrer ses textes : on n'y met simplement pas de titre
        objet(3) { txt(if (chiffre == null) "<< /Title <$titreHex> /Producer (Scan Smart) >>" else "<< >>") }
        pages.forEachIndexed { i, jpeg ->
            val (w, h) = dimensions(jpeg)
            val pw = 595.28
            val ph = pw * h / max(w, 1)
            val o = 4 + i * 3
            val l = String.format(java.util.Locale.US, "%.2f", pw)
            val ht = String.format(java.util.Locale.US, "%.2f", ph)
            objet(o) { txt("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $l $ht] /Resources << /XObject << /Im$i ${o + 2} 0 R >> >> /Contents ${o + 1} 0 R >>") }
            val contenu = "q $l 0 0 $ht 0 0 cm /Im$i Do Q".toByteArray(Charsets.ISO_8859_1).let { chiffre?.chiffrer(o + 1, it) ?: it }
            objet(o + 1) { txt("<< /Length ${contenu.size} >>\nstream\n"); buf.write(contenu); txt("\nendstream") }
            val image = chiffre?.chiffrer(o + 2, jpeg) ?: jpeg
            objet(o + 2) {
                txt("<< /Type /XObject /Subtype /Image /Width $w /Height $h /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${image.size} >>\nstream\n")
                buf.write(image)
                txt("\nendstream")
            }
        }
        val numChiffre = positions.size + 1
        chiffre?.let { c -> objet(numChiffre) { txt(c.dictionnaire()) } }
        val xref = buf.size()
        txt("xref\n0 ${positions.size + 1}\n0000000000 65535 f \n")
        for (p in positions) txt("%010d 00000 n \n".format(p))
        val extra = chiffre?.let { " /Encrypt $numChiffre 0 R /ID [<${it.idHex()}> <${it.idHex()}>]" } ?: ""
        txt("trailer\n<< /Size ${positions.size + 1} /Root 1 0 R /Info 3 0 R$extra >>\nstartxref\n$xref\n%%EOF\n")
        buf.writeTo(out)
    }

    /** Un PDF protege par mot de passe (on ne peut pas le relire sans le mot de passe). */
    fun estProtege(pdf: ByteArray): Boolean = String(pdf, Charsets.ISO_8859_1).contains("/Encrypt ")

    /** Relit les images JPEG d'un PDF ecrit par Scan Smart (pour en faire une copie plus legere a envoyer). */
    fun jpegsDuPdf(pdf: ByteArray): List<ByteArray> {
        val texte = String(pdf, Charsets.ISO_8859_1)
        val out = ArrayList<ByteArray>()
        val re = Regex("/Filter /DCTDecode /Length (\\d+) >>\nstream\n")
        for (m in re.findAll(texte)) {
            val debut = m.range.last + 1
            val lg = m.groupValues[1].toInt()
            if (debut + lg <= pdf.size) out += pdf.copyOfRange(debut, debut + lg)
        }
        return out
    }

    /** Place un fichier dans le dossier [dossier] du telephone (visible dans l'appli Fichiers et la galerie). */
    private fun creer(ctx: Context, nom: String, mime: String, dossier: String, ecrire: (OutputStream) -> Unit): Uri {
        val image = mime.startsWith("image/")
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nom)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, dossier)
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
            // le fichier inacheve (vide), que l'appli vient de creer, n'est pas laisse dans le dossier
            runCatching { r.delete(uri, null, null) }
            throw e
        }
        return uri
    }

    private fun vraiNom(ctx: Context, uri: Uri, defaut: String): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: defaut

    private fun taille(ctx: Context, uri: Uri): Long =
        runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: 0L

    /** Enlève ce qui est interdit dans un nom de fichier. */
    fun nomPropre(nom: String): String = nom.replace(Regex("[\\\\/:*?\"<>|]"), "-").trim().ifEmpty { "Scan" }.take(80)

    /**
     * Enregistre la version de BONNE QUALITE (aucune limite de taille) :
     * - Document / Naturel : un PDF (Documents/Scan Smart) ou des JPEG (Pictures/Scan Smart) ;
     * - Photo : chaque photo a part, JPEG haute qualite, album « Photos numérisées » de la galerie.
     */
    fun enregistrer(ctx: Context, fichiers: List<File>, nom: String, r: Reglages, progress: (String, Int) -> Unit): Resultat {
        val propre = nomPropre(nom)
        val n = fichiers.size
        if (r.photos) {
            val uris = fichiers.mapIndexed { i, f ->
                progress("Photo ${i + 1} sur $n", 100 * i / n)
                val data = jpeg(pagePrete(f, Images.COTE_MAX, r), 95)
                val nomPhoto = if (n == 1) "$propre.jpg" else "$propre - photo ${i + 1}.jpg"
                creer(ctx, nomPhoto, "image/jpeg", DOSSIER_PHOTOS) { it.write(data) }
            }
            return Resultat(if (n == 1) vraiNom(ctx, uris[0], "$propre.jpg") else "$propre ($n photos)", uris,
                uris.sumOf { taille(ctx, it) }, false, n, "Galerie › album « Photos numérisées »")
        }
        val qualite = if (r.rendu == Rendu.DOCUMENT) 85 else 88
        val pages = fichiers.mapIndexed { i, f ->
            progress("Préparation de la page ${i + 1} sur $n", 100 * i / n)
            jpeg(pagePrete(f, Images.COTE_MAX, r), qualite)
        }
        progress("Enregistrement…", 96)
        return if (r.pdf) {
            val uri = creer(ctx, "$propre.pdf", "application/pdf", DOSSIER_PDF) { ecrirePdf(pages, propre, it) }
            Resultat(vraiNom(ctx, uri, "$propre.pdf"), listOf(uri), taille(ctx, uri), true, n, "Documents › Scan Smart")
        } else {
            val uris = pages.mapIndexed { i, data ->
                creer(ctx, if (n == 1) "$propre.jpg" else "$propre - page ${i + 1}.jpg", "image/jpeg", DOSSIER_JPEG) { it.write(data) }
            }
            Resultat(if (n == 1) vraiNom(ctx, uris[0], "$propre.jpg") else "$propre ($n images)", uris,
                pages.sumOf { it.size.toLong() }, false, n, "Galerie › album « Scan Smart »")
        }
    }

    /**
     * Prepare la copie a envoyer : si l'original tient deja dans la taille choisie, on l'envoie tel quel ;
     * sinon une copie plus legere est faite dans le cache de l'appli (l'original n'est jamais touche).
     */
    fun copiePourEnvoi(ctx: Context, uris: List<Uri>, pdf: Boolean, sujet: String, budget: Long, parMail: Boolean,
                       progress: (String, Int) -> Unit): Envoi {
        val total = uris.sumOf { taille(ctx, it) }
        if (total <= budget) return Envoi(uris, pdf, sujet, total, false, false, parMail)
        val dossier = File(ctx.cacheDir, "envoi").apply { mkdirs() }
        dossier.listFiles()?.forEach { it.delete() }
        val sources: List<ByteArray> = if (pdf) {
            val octets = ctx.contentResolver.openInputStream(uris[0])!!.use { it.readBytes() }
            // un PDF protege part tel quel (sans le mot de passe, on ne peut pas le reduire)
            if (estProtege(octets)) return Envoi(uris, pdf, sujet, total, false, true, parMail)
            jpegsDuPdf(octets)
        } else uris.map { u -> ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() } }
        if (sources.isEmpty()) return Envoi(uris, pdf, sujet, total, false, true, parMail)
        val (pages, tropGros) = compresser(sources.size, budget, { i, cote ->
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(sources[i]))) { dec, info, _ ->
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val g = max(info.size.width, info.size.height)
                if (g > cote) {
                    val k = cote.toFloat() / g
                    dec.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
                }
            }
        }, progress)
        val propre = nomPropre(sujet)
        val auth = ctx.packageName + ".fichiers"
        val copies = if (pdf) {
            val f = File(dossier, "$propre.pdf")
            f.outputStream().use { ecrirePdf(pages, propre, it) }
            listOf(f)
        } else pages.mapIndexed { i, data ->
            File(dossier, if (pages.size == 1) "$propre.jpg" else "$propre - ${i + 1}.jpg").apply { writeBytes(data) }
        }
        return Envoi(copies.map { FileProvider.getUriForFile(ctx, auth, it) }, pdf, sujet, copies.sumOf { it.length() },
            true, tropGros, parMail)
    }

    /**
     * 1.2 : assemble plusieurs documents (PDF de Scan Smart ou images) en un seul PDF, dans l'ordre donne.
     * Les originaux ne sont pas touches.
     */
    fun assembler(ctx: Context, docs: List<DocEnregistre>, progress: (String, Int) -> Unit): Resultat {
        val pages = ArrayList<ByteArray>()
        docs.forEachIndexed { i, d ->
            progress("Lecture de « ${d.nom} »", 90 * i / docs.size)
            val octets = ctx.contentResolver.openInputStream(d.uri)!!.use { it.readBytes() }
            if (d.pdf) {
                if (estProtege(octets)) throw IllegalStateException("« ${d.nom} » est protégé par mot de passe : il ne peut pas être assemblé.")
                val j = jpegsDuPdf(octets)
                if (j.isEmpty()) throw IllegalStateException("« ${d.nom} » n'a pas été fait par Scan Smart : il ne peut pas être assemblé.")
                pages += j
            } else pages += octets
        }
        val nom = nomPropre(docs.first().nom.substringBeforeLast('.') + " (assemblé)")
        progress("Enregistrement…", 95)
        val uri = creer(ctx, "$nom.pdf", "application/pdf", DOSSIER_PDF) { ecrirePdf(pages, nom, it) }
        return Resultat(vraiNom(ctx, uri, "$nom.pdf"), listOf(uri), taille(ctx, uri), true, pages.size, "Documents › Scan Smart")
    }

    /** 1.2 : copie protegee par mot de passe d'un document (PDF de Scan Smart ou image). L'original reste tel quel. */
    fun proteger(ctx: Context, d: DocEnregistre, motDePasse: String, progress: (String, Int) -> Unit): Resultat {
        progress("Lecture du document", 20)
        val octets = ctx.contentResolver.openInputStream(d.uri)!!.use { it.readBytes() }
        val pages = if (d.pdf) {
            if (estProtege(octets)) throw IllegalStateException("Ce document est déjà protégé.")
            jpegsDuPdf(octets).ifEmpty { throw IllegalStateException("Ce PDF n'a pas été fait par Scan Smart : il ne peut pas être protégé ici.") }
        } else listOf(octets)
        val nom = nomPropre(d.nom.substringBeforeLast('.') + " (protégé)")
        progress("Protection par mot de passe", 70)
        val uri = creer(ctx, "$nom.pdf", "application/pdf", DOSSIER_PDF) { ecrirePdf(pages, nom, it, motDePasse) }
        return Resultat(vraiNom(ctx, uri, "$nom.pdf"), listOf(uri), taille(ctx, uri), true, pages.size, "Documents › Scan Smart")
    }

    /** Les documents enregistres par l'appli (les plus recents d'abord). */
    fun liste(ctx: Context, max: Int = 40): List<DocEnregistre> {
        val out = ArrayList<DocEnregistre>()
        val cols = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.MIME_TYPE)
        val fichiers = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        for ((coll, dossiers) in listOf(
            fichiers to arrayOf(DOSSIER_PDF),
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to arrayOf(DOSSIER_JPEG, DOSSIER_PHOTOS))) {
            runCatching {
                val sel = dossiers.joinToString(" OR ") { "${MediaStore.MediaColumns.RELATIVE_PATH} = ?" }
                ctx.contentResolver.query(coll, cols, sel, dossiers, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                    while (c.moveToNext()) {
                        val mime = c.getString(4) ?: ""
                        if (coll == fichiers && mime != "application/pdf") continue
                        out += DocEnregistre(android.content.ContentUris.withAppendedId(coll, c.getLong(0)), c.getString(1) ?: "",
                            c.getLong(2), c.getLong(3) * 1000, mime == "application/pdf")
                    }
                }
            }
        }
        return out.sortedByDescending { it.date }.take(max)
    }
}
