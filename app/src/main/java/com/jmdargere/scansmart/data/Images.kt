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
import kotlin.math.sqrt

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


    // ================================================================ les trois rendus (1.1)

    /**
     * Applique le rendu choisi a une page (la page gardee sur le telephone est toujours « naturelle »,
     * le rendu est fait a l'enregistrement et sur les vignettes). [contraste] : curseur « Doux ↔ Fort », 0..1.
     * Renvoie [b] lui-meme s'il n'y a rien a changer.
     */
    fun rendu(b: Bitmap, rendu: Int, contraste: Float): Bitmap = when (rendu) {
        Rendu.DOCUMENT -> document(b, contraste)
        Rendu.PHOTO -> photo(b, contraste)
        else -> naturel(b, contraste)
    }

    /** Histogramme des gris (sur un echantillon) et ses centiemes. */
    private class Histo(b: Bitmap) {
        val h = IntArray(256)
        var n = 0
        init {
            val pas = max(1, sqrt(b.width.toDouble() * b.height / 120_000).toInt())
            val ligne = IntArray(b.width)
            var y = 0
            while (y < b.height) {
                b.getPixels(ligne, 0, b.width, 0, y, b.width, 1)
                var x = 0
                while (x < b.width) {
                    val c = ligne[x]
                    h[((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000]++; n++
                    x += pas
                }
                y += pas
            }
        }
        fun centieme(p: Double): Int { var s = 0; for (i in 0..255) { s += h[i]; if (s >= n * p) return i }; return 255 }
    }

    private fun appliquer(b: Bitmap, cm: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
        return out
    }

    /** Etirement lineaire : la valeur [bas] devient 0 et [haut] devient 255. */
    private fun etirement(bas: Float, haut: Float): ColorMatrix {
        val e = 255f / (haut - bas).coerceAtLeast(1f)
        return ColorMatrix(floatArrayOf(
            e, 0f, 0f, 0f, -bas * e,
            0f, e, 0f, 0f, -bas * e,
            0f, 0f, e, 0f, -bas * e,
            0f, 0f, 0f, 1f, 0f))
    }

    /** Contraste autour du gris moyen (k = 1 : rien ne change). */
    private fun contrasteMatrice(k: Float): ColorMatrix {
        val t = 128f * (1f - k)
        return ColorMatrix(floatArrayOf(
            k, 0f, 0f, 0f, t,
            0f, k, 0f, 0f, t,
            0f, 0f, k, 0f, t,
            0f, 0f, 0f, 1f, 0f))
    }

    /**
     * « Document » : gris, papier bien blanc, ecriture bien noire. Le curseur regle la force :
     * Doux = presque pas d'etirement, milieu = un peu plus doux que la 1.0 (jugee trop contrastee), Fort = tres net.
     */
    fun document(b: Bitmap, contraste: Float): Bitmap {
        val f = contraste.coerceIn(0f, 1f)
        val gris = appliquer(b, ColorMatrix().apply { setSaturation(0f) })
        val h = Histo(gris)
        val bas = h.centieme(0.005 + 0.05 * f).toFloat()
        val haut = max(h.centieme(0.97 - 0.2 * f).toFloat(), bas + 40f).coerceAtMost(255f)
        val out = appliquer(gris, etirement(bas, haut))
        gris.recycle()
        return out
    }

    /** « Naturel » : la page telle quelle ; le curseur ajoute ou enleve un peu de contraste (milieu = aucune retouche). */
    fun naturel(b: Bitmap, contraste: Float): Bitmap {
        val k = 0.8f + 0.4f * contraste.coerceIn(0f, 1f)
        return if (kotlin.math.abs(k - 1f) < 0.02f) b else appliquer(b, contrasteMatrice(k))
    }

    /**
     * « Photo » : pour les photos papier. Niveaux remis doucement (moitie d'un etirement 0,5 % - 99,5 %),
     * couleurs un peu ravivees, contraste regle par le curseur (plus leger que pour un document).
     */
    fun photo(b: Bitmap, contraste: Float): Bitmap {
        val h = Histo(b)
        val bas = h.centieme(0.005) * 0.5f
        val haut = 255f - (255f - h.centieme(0.995)) * 0.5f
        val cm = etirement(bas, max(haut, bas + 60f))
        cm.postConcat(ColorMatrix().apply { setSaturation(1.08f) })
        cm.postConcat(contrasteMatrice(0.85f + 0.3f * contraste.coerceIn(0f, 1f)))
        return appliquer(b, cm)
    }

    // ================================================================ plusieurs photos papier (1.1)

    /**
     * Plusieurs tirages poses sur une table : la couleur de la table est prise sur le bord de la photo ;
     * tout ce qui est relie au bord et ressemble a la table est le fond. Le reste forme des taches :
     * chaque grande tache a peu pres rectangulaire est une photo, dont on prend le plus petit rectangle qui l'entoure.
     * Ordre : de haut en bas, puis de gauche a droite. Rien de net : la detection simple (une seule feuille).
     */
    fun detecterPlusieurs(b: Bitmap): List<Coins> {
        val k = 420f / max(b.width, b.height)
        val w = (b.width * k).roundToInt().coerceAtLeast(16)
        val h = (b.height * k).roundToInt().coerceAtLeast(16)
        val petit = Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(w * h)
        petit.getPixels(px, 0, w, 0, 0, w, h)
        if (petit !== b) petit.recycle()
        val n = w * h
        // couleur de la table : mediane des pixels du bord (3 pixels)
        val bord = ArrayList<Int>()
        for (y in 0 until h) for (x in 0 until w) if (x < 3 || y < 3 || x >= w - 3 || y >= h - 3) bord += px[y * w + x]
        fun med(dec: Int) = bord.map { it shr dec and 255 }.sorted()[bord.size / 2]
        val fr = med(16); val fg = med(8); val fb = med(0)
        val dist = IntArray(n) { i ->
            val c = px[i]
            kotlin.math.abs((c shr 16 and 255) - fr) + kotlin.math.abs((c shr 8 and 255) - fg) + kotlin.math.abs((c and 255) - fb)
        }
        val dBord = bord.map { c ->
            kotlin.math.abs((c shr 16 and 255) - fr) + kotlin.math.abs((c shr 8 and 255) - fg) + kotlin.math.abs((c and 255) - fb)
        }.sorted()
        val seuil = max(45, dBord[(dBord.size * 0.9).toInt().coerceAtMost(dBord.size - 1)] + 20)
        // le fond : ce qui ressemble a la table et touche le bord (les trous dans les photos restent dans les photos)
        val fond = BooleanArray(n)
        val pile = IntArray(n)
        var haut = 0
        for (i in 0 until n) {
            val x = i % w; val y = i / w
            if ((x == 0 || y == 0 || x == w - 1 || y == h - 1) && dist[i] < seuil) { fond[i] = true; pile[haut++] = i }
        }
        while (haut > 0) {
            val p = pile[--haut]; val x = p % w; val y = p / w
            fun voir(q: Int) { if (!fond[q] && dist[q] < seuil) { fond[q] = true; pile[haut++] = q } }
            if (x > 0) voir(p - 1); if (x < w - 1) voir(p + 1); if (y > 0) voir(p - w); if (y < h - 1) voir(p + w)
        }
        // les taches (le reste)
        val etiq = IntArray(n)
        val trouvees = ArrayList<Pair<Coins, Pair<Float, Float>>>()
        var num = 0
        for (dep in 0 until n) {
            if (fond[dep] || etiq[dep] != 0) continue
            num++
            haut = 0; pile[haut++] = dep; etiq[dep] = num
            val membres = ArrayList<Int>()
            while (haut > 0) {
                val p = pile[--haut]; membres += p
                val x = p % w; val y = p / w
                fun voir(q: Int) { if (!fond[q] && etiq[q] == 0) { etiq[q] = num; pile[haut++] = q } }
                if (x > 0) voir(p - 1); if (x < w - 1) voir(p + 1); if (y > 0) voir(p - w); if (y < h - 1) voir(p + w)
            }
            if (membres.size < n * 0.015 || membres.size > n * 0.97) continue
            // contour de la tache, puis le plus petit rectangle qui l'entoure
            val contour = ArrayList<Pair<Float, Float>>()
            for (p in membres) {
                val x = p % w; val y = p / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1 || etiq[p - 1] != num || etiq[p + 1] != num || etiq[p - w] != num || etiq[p + w] != num) {
                    contour += x.toFloat() to y.toFloat(); contour += x + 1f to y.toFloat()
                    contour += x.toFloat() to y + 1f; contour += x + 1f to y + 1f
                }
            }
            val rect = plusPetitRectangle(contour) ?: continue
            val aireRect = kotlin.math.abs(aire(rect))
            if (aireRect <= 0f || membres.size / aireRect < 0.72f) continue      // pas assez rectangulaire
            val cx = rect.map { it.first }.average().toFloat(); val cy = rect.map { it.second }.average().toFloat()
            trouvees += Coins(ordonner(rect).map { (it.first / w).coerceIn(0f, 1f) to (it.second / h).coerceIn(0f, 1f) }) to (cx / w to cy / h)
        }
        if (trouvees.isEmpty()) return listOf(detecter(b))
        // de haut en bas (par rangees), puis de gauche a droite
        return trouvees.sortedWith(compareBy({ (it.second.second * 4).toInt() }, { it.second.first })).map { it.first }
    }

    private fun aire(p: List<Pair<Float, Float>>): Float {
        var s = 0f
        for (i in p.indices) { val a = p[i]; val c = p[(i + 1) % p.size]; s += a.first * c.second - c.first * a.second }
        return s / 2f
    }

    /** Coins dans l'ordre haut-gauche, haut-droite, bas-droite, bas-gauche. */
    private fun ordonner(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val cx = p.map { it.first }.average(); val cy = p.map { it.second }.average()
        val tri = p.sortedBy { kotlin.math.atan2(it.second - cy, it.first - cx) }   // sens des aiguilles d'une montre (y vers le bas)
        val debut = tri.indices.minBy { tri[it].first + tri[it].second }
        return List(4) { tri[(debut + it) % 4] }
    }

    /** Enveloppe convexe (chaine monotone) puis le rectangle de plus petite aire (calipers tournants). */
    private fun plusPetitRectangle(pts: List<Pair<Float, Float>>): List<Pair<Float, Float>>? {
        val s = pts.distinct().sortedWith(compareBy({ it.first }, { it.second }))
        if (s.size < 3) return null
        fun croix(o: Pair<Float, Float>, a: Pair<Float, Float>, c: Pair<Float, Float>) =
            (a.first - o.first) * (c.second - o.second) - (a.second - o.second) * (c.first - o.first)
        val bas = ArrayList<Pair<Float, Float>>()
        for (p in s) { while (bas.size >= 2 && croix(bas[bas.size - 2], bas[bas.size - 1], p) <= 0) bas.removeAt(bas.size - 1); bas += p }
        val hautL = ArrayList<Pair<Float, Float>>()
        for (p in s.asReversed()) { while (hautL.size >= 2 && croix(hautL[hautL.size - 2], hautL[hautL.size - 1], p) <= 0) hautL.removeAt(hautL.size - 1); hautL += p }
        val env = bas.dropLast(1) + hautL.dropLast(1)
        if (env.size < 3) return null
        var meilleur: List<Pair<Float, Float>>? = null
        var meilleureAire = Float.MAX_VALUE
        for (i in env.indices) {
            val a = env[i]; val c = env[(i + 1) % env.size]
            val lx = c.first - a.first; val ly = c.second - a.second
            val l = hypot(lx, ly); if (l < 1e-3f) continue
            val ux = lx / l; val uy = ly / l          // direction du cote
            val vx = -uy; val vy = ux                  // perpendiculaire
            var minU = Float.MAX_VALUE; var maxU = -Float.MAX_VALUE; var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
            for (p in env) {
                val u = p.first * ux + p.second * uy; val v = p.first * vx + p.second * vy
                if (u < minU) minU = u; if (u > maxU) maxU = u; if (v < minV) minV = v; if (v > maxV) maxV = v
            }
            val ar = (maxU - minU) * (maxV - minV)
            if (ar < meilleureAire) {
                meilleureAire = ar
                fun pt(u: Float, v: Float) = (u * ux + v * vx) to (u * uy + v * vy)
                meilleur = listOf(pt(minU, minV), pt(maxU, minV), pt(maxU, maxV), pt(minU, maxV))
            }
        }
        return meilleur
    }
}
