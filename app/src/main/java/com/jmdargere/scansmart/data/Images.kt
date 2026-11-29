package com.jmdargere.scansmart.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import java.io.File
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Les 4 coins d'une page, en proportions de la photo (0..1) : haut-gauche, haut-droite, bas-droite, bas-gauche. */
data class Coins(val pts: List<Pair<Float, Float>>) {
    fun texte() = pts.joinToString(";") { "${it.first},${it.second}" }

    companion object {
        val TOUT = Coins(listOf(0f to 0f, 1f to 0f, 1f to 1f, 0f to 1f))
        fun lire(t: String): Coins? = runCatching {
            val p = t.trim().split(";").map { it.split(",").let { (a, b) -> a.toFloat() to b.toFloat() } }
            if (p.size == 4) Coins(p) else null
        }.getOrNull()
    }
}

/**
 * Le travail sur les images : lecture (dans le bon sens), detection maison des bords de la feuille,
 * redressement de la perspective, rotation et filtre noir et blanc.
 */
object Images {

    /** Taille maximale gardee pour une page (largement assez pour un A4 net, sans remplir la memoire). */
    const val COTE_MAX = 2600

    /** Lit une image (galerie, appareil photo, scanner de Google), tournee dans le bon sens, au plus [cote] pixels. */
    fun lire(ctx: Context, uri: Uri, cote: Int = COTE_MAX): Bitmap {
        val src = ImageDecoder.createSource(ctx.contentResolver, uri)
        return decoder(src, cote)
    }

    fun lire(f: File, cote: Int = COTE_MAX): Bitmap = decoder(ImageDecoder.createSource(f), cote)

    private fun decoder(src: ImageDecoder.Source, cote: Int): Bitmap =
        ImageDecoder.decodeBitmap(src) { dec, info, _ ->
            dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            dec.isMutableRequired = false
            val w = info.size.width; val h = info.size.height
            val plusGrand = max(w, h)
            if (plusGrand > cote) {
                val k = cote.toFloat() / plusGrand
                dec.setTargetSize((w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1))
            }
        }

    fun ecrire(b: Bitmap, f: File, qualite: Int = 92) {
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, qualite, it) }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /**
     * Detection maison des bords (quand le scanner de Google n'est pas la) : la feuille est en general plus claire
     * que la table. On reduit la photo, on separe le clair du fonce (seuil d'Otsu), on garde la plus grande tache
     * claire, et ses 4 points extremes donnent les coins. Si rien de net n'est trouve : toute la photo.
     */
    fun detecter(b: Bitmap): Coins {
        val k = 320f / max(b.width, b.height)
        val w = (b.width * k).roundToInt().coerceAtLeast(8)
        val h = (b.height * k).roundToInt().coerceAtLeast(8)
        val petit = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        petit.getPixels(px, 0, w, 0, 0, w, h)
        if (petit !== b) petit.recycle()
        val gris = IntArray(w * h) { i ->
            val c = px[i]
            ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000
        }
        // seuil d'Otsu
        val histo = IntArray(256)
        for (g in gris) histo[g]++
        val total = gris.size
        var somme = 0.0
        for (i in 0..255) somme += i * histo[i].toDouble()
        var sB = 0.0; var wB = 0; var meilleur = -1.0; var seuil = 128
        for (t in 0..255) {
            wB += histo[t]; if (wB == 0) continue
            val wF = total - wB; if (wF == 0) break
            sB += t * histo[t].toDouble()
            val mB = sB / wB; val mF = (somme - sB) / wF
            val v = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (v > meilleur) { meilleur = v; seuil = t }
        }
        // plus grande tache claire (voisins haut/bas/gauche/droite)
        val etiquette = IntArray(w * h)
        val pile = IntArray(w * h)
        var meilleureTaille = 0; var meilleureEtiquette = 0; var n = 0
        for (dep in 0 until w * h) {
            if (gris[dep] <= seuil || etiquette[dep] != 0) continue
            n++
            var haut = 0; pile[haut++] = dep; etiquette[dep] = n
            var taille = 0
            while (haut > 0) {
                val p = pile[--haut]; taille++
                val x = p % w; val y = p / w
                if (x > 0) { val q = p - 1; if (gris[q] > seuil && etiquette[q] == 0) { etiquette[q] = n; pile[haut++] = q } }
                if (x < w - 1) { val q = p + 1; if (gris[q] > seuil && etiquette[q] == 0) { etiquette[q] = n; pile[haut++] = q } }
                if (y > 0) { val q = p - w; if (gris[q] > seuil && etiquette[q] == 0) { etiquette[q] = n; pile[haut++] = q } }
                if (y < h - 1) { val q = p + w; if (gris[q] > seuil && etiquette[q] == 0) { etiquette[q] = n; pile[haut++] = q } }
            }
            if (taille > meilleureTaille) { meilleureTaille = taille; meilleureEtiquette = n }
        }
        // trop petite (moins de 15 %) ou toute la photo (plus de 97 %) : pas de feuille nette
        if (meilleureTaille < total * 0.15 || meilleureTaille > total * 0.97) return Coins.TOUT
        var hg = 0 to 0; var hd = 0 to 0; var bd = 0 to 0; var bg = 0 to 0
        var minS = Int.MAX_VALUE; var maxS = Int.MIN_VALUE; var minD = Int.MAX_VALUE; var maxD = Int.MIN_VALUE
        for (p in 0 until w * h) {
            if (etiquette[p] != meilleureEtiquette) continue
            val x = p % w; val y = p / w
            val s = x + y; val d = x - y
            if (s < minS) { minS = s; hg = x to y }
            if (s > maxS) { maxS = s; bd = x to y }
            if (d > maxD) { maxD = d; hd = x to y }
            if (d < minD) { minD = d; bg = x to y }
        }
        fun n(p: Pair<Int, Int>) = (p.first + 0.5f) / w to (p.second + 0.5f) / h
        return Coins(listOf(n(hg), n(hd), n(bd), n(bg)))
    }

    /** Redresse la feuille : les 4 coins deviennent un rectangle bien droit (correction de la perspective). */
    fun redresser(b: Bitmap, c: Coins): Bitmap {
        val p = c.pts.map { it.first * b.width to it.second * b.height }
        fun d(a: Pair<Float, Float>, z: Pair<Float, Float>) = hypot(a.first - z.first, a.second - z.second)
        var lw = max(d(p[0], p[1]), d(p[3], p[2]))
        var lh = max(d(p[0], p[3]), d(p[1], p[2]))
        if (lw < 20f || lh < 20f) return b
        val k = (COTE_MAX / max(lw, lh)).coerceAtMost(1f)
        lw *= k; lh *= k
        val out = Bitmap.createBitmap(lw.roundToInt(), lh.roundToInt(), Bitmap.Config.ARGB_8888)
        val m = Matrix()
        val src = floatArrayOf(p[0].first, p[0].second, p[1].first, p[1].second, p[2].first, p[2].second, p[3].first, p[3].second)
        val dst = floatArrayOf(0f, 0f, lw, 0f, lw, lh, 0f, lh)
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return b
        Canvas(out).apply {
            drawColor(android.graphics.Color.WHITE)
            drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return out
    }

    /** Tourne d'un quart de tour vers la droite. */
    fun tourner(b: Bitmap): Bitmap = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)

    /** Fait tourner aussi les coins memorises (pour que le recadrage suive la rotation). */
    fun tournerCoins(c: Coins): Coins = Coins(c.pts.map { (x, y) -> (1f - y) to x }.let { listOf(it[3], it[0], it[1], it[2]) })

    /**
     * Noir et blanc net : gris, puis le papier devient bien blanc et l'ecriture bien noire
     * (on etire entre le 4e et le 85e centieme des gris). Plus lisible, et le fichier est bien plus leger.
     */
    fun noirEtBlanc(b: Bitmap): Bitmap {
        val gris = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(gris).drawBitmap(b, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) })
        // histogramme sur un echantillon
        val histo = IntArray(256)
        val pas = max(1, (b.width * b.height / 200_000))
        val ligne = IntArray(gris.width)
        var compte = 0
        var y = 0
        while (y < gris.height) {
            gris.getPixels(ligne, 0, gris.width, 0, y, gris.width, 1)
            var x = 0
            while (x < gris.width) { histo[ligne[x] and 255]++; compte++; x += pas }
            y += pas
        }
        fun centieme(p: Double): Int { var s = 0; for (i in 0..255) { s += histo[i]; if (s >= compte * p) return i }; return 255 }
        val bas = centieme(0.04)
        val haut = max(centieme(0.85), bas + 40).coerceAtMost(255)
        val e = 255f / (haut - bas)
        val cm = ColorMatrix(floatArrayOf(
            e, 0f, 0f, 0f, -bas * e,
            0f, e, 0f, 0f, -bas * e,
            0f, 0f, e, 0f, -bas * e,
            0f, 0f, 0f, 1f, 0f))
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(gris, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
        gris.recycle()
        return out
    }
}
