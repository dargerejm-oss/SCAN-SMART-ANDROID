package com.jmdargere.scansmart.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.io.File

/**
 * Une page du document en cours. [version] change a chaque retouche (pour rafraichir la miniature).
 * Fichiers dans files/doc/ : <id>.jpg (la page prete), <id>_o.jpg (la photo d'origine, pour recadrer),
 * <id>.coins (les coins choisis sur la photo d'origine).
 */
data class Page(val id: String, val version: Int = 0)

/**
 * Le document en cours, garde sur le telephone : meme si l'appli est fermee, les pages sont encore la au retour.
 * Ce sont des fichiers de travail internes a l'appli (pas les photos de l'utilisateur).
 */
class Document(ctx: Context) {
    private val dossier = File(ctx.filesDir, "doc").apply { mkdirs() }
    private val ordre = File(dossier, "ordre.txt")

    fun page(p: Page) = File(dossier, "${p.id}.jpg")
    fun origine(p: Page) = File(dossier, "${p.id}_o.jpg")
    private fun fichierCoins(p: Page) = File(dossier, "${p.id}.coins")

    fun coins(p: Page): Coins? = fichierCoins(p).takeIf { it.exists() }?.readText()?.let { Coins.lire(it) }

    fun charger(): List<Page> =
        if (!ordre.exists()) emptyList()
        else ordre.readLines().map { it.trim() }.filter { it.isNotEmpty() && File(dossier, "$it.jpg").exists() }.map { Page(it) }

    fun enregistrerOrdre(pages: List<Page>) {
        val tmp = File(dossier, "ordre.tmp")
        tmp.writeText(pages.joinToString("\n") { it.id })
        if (!tmp.renameTo(ordre)) { ordre.delete(); tmp.renameTo(ordre) }
    }

    private fun nouvelId() = "p" + System.currentTimeMillis().toString(36) + (100..999).random()

    /**
     * Ajoute une page. [origine] = la photo telle quelle ; [coins] = la feuille sur cette photo
     * (null : la photo est deja une page propre, venue du scanner de Google).
     */
    fun ajouter(origine: Bitmap, coins: Coins?): Page {
        val p = Page(nouvelId())
        Images.ecrire(origine, origine(p), 90)
        val prete = if (coins == null) origine else Images.redresser(origine, coins)
        Images.ecrire(prete, page(p))
        if (prete !== origine) prete.recycle()
        coins?.let { fichierCoins(p).writeText(it.texte()) }
        return p
    }

    /** Recadre a partir de la photo d'origine. */
    fun recadrer(p: Page, c: Coins): Page {
        val o = Images.lire(origine(p), 4096)
        val r = Images.redresser(o, c)
        Images.ecrire(r, page(p))
        fichierCoins(p).writeText(c.texte())
        if (r !== o) r.recycle(); o.recycle()
        return p.copy(version = p.version + 1)
    }

    /** Un quart de tour vers la droite (la page et sa photo d'origine). */
    fun tourner(p: Page): Page {
        for (f in listOf(page(p), origine(p))) {
            if (!f.exists()) continue
            val b = Images.lire(f, if (f == page(p)) Images.COTE_MAX else 4096)
            val t = Images.tourner(b)
            Images.ecrire(t, f, if (f == page(p)) 92 else 90)
            t.recycle(); b.recycle()
        }
        coins(p)?.let { fichierCoins(p).writeText(Images.tournerCoins(it).texte()) }
        return p.copy(version = p.version + 1)
    }

    /**
     * 1.2 : pose la signature sur la page. [x], [y] = coin haut gauche, [largeur] = largeur de la signature,
     * en fractions de la page (0..1). La photo d'origine n'est pas touchee.
     */
    fun signer(p: Page, signature: Bitmap, x: Float, y: Float, largeur: Float): Page {
        val b = Images.lire(page(p))
        val m = b.copy(Bitmap.Config.ARGB_8888, true)
        b.recycle()
        val w = largeur * m.width
        val h = w * signature.height / signature.width
        android.graphics.Canvas(m).drawBitmap(signature, null,
            android.graphics.RectF(x * m.width, y * m.height, x * m.width + w, y * m.height + h),
            android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG))
        Images.ecrire(m, page(p))
        m.recycle()
        return p.copy(version = p.version + 1)
    }

    /** Fichiers de travail d'une page retiree (seulement quand on commence un nouveau document). */
    fun oublier(p: Page) {
        page(p).delete(); origine(p).delete(); fichierCoins(p).delete()
    }

    /** Nouveau document : on vide le dossier de travail interne. */
    fun toutOublier() {
        dossier.listFiles()?.forEach { it.delete() }
    }
}
