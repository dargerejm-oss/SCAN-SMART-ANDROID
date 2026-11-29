package com.jmdargere.scansmart.data

import android.content.Context
import java.util.Locale

/** « 1,4 Mo », « 850 Ko » (a la francaise). */
fun fmtBytes(b: Long): String = when {
    b >= 1024L * 1024 * 1024 -> String.format(Locale.FRANCE, "%.1f Go", b / 1024.0 / 1024 / 1024)
    b >= 1024L * 1024 -> String.format(Locale.FRANCE, "%.1f Mo", b / 1024.0 / 1024)
    b >= 1024 -> "${b / 1024} Ko"
    else -> "$b octets"
}

/** « 2 Mo », « 1,5 Mo » pour la taille maximale choisie. */
fun fmtMo(mo: Float): String =
    if (mo == mo.toInt().toFloat()) "${mo.toInt()} Mo" else String.format(Locale.FRANCE, "%.1f Mo", mo)

/** Les trois rendus des pages (1.1). */
object Rendu {
    /** Net et contraste, papier blanc et ecriture noire (le rendu de la 1.0). */
    const val DOCUMENT = 0
    /** Sans retouche (choisi au depart). */
    const val NATUREL = 1
    /** Photos papier : couleurs ravivees, plusieurs tirages decoupes, JPEG haute qualite. */
    const val PHOTO = 2
}

/**
 * Les quelques reglages de l'appli (peu d'options, comme Clean Smart).
 * - tailleMo : taille d'une copie ENVOYEE (mail, WhatsApp) ; 2 Mo par defaut ; 0 = pas de limite.
 *   La version gardee sur le telephone n'est jamais reduite (1.1).
 * - pdf : enregistrer en PDF (sinon en images JPEG).
 * - rendu : Document / Naturel / Photo (voir [Rendu]).
 * - contraste : curseur « Doux ↔ Fort », 0..1, 0,5 au depart.
 */
data class Reglages(val tailleMo: Float = 2f, val pdf: Boolean = true, val rendu: Int = Rendu.NATUREL, val contraste: Float = 0.5f) {
    val octetsMax: Long get() = if (tailleMo <= 0f) Long.MAX_VALUE else (tailleMo * 1024 * 1024).toLong()
    val photos: Boolean get() = rendu == Rendu.PHOTO

    fun save(ctx: Context) {
        ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit()
            .putFloat("taille", tailleMo).putBoolean("pdf", pdf).putInt("rendu", rendu).putFloat("contraste", contraste).apply()
    }

    companion object {
        fun load(ctx: Context): Reglages {
            val p = ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE)
            return Reglages(p.getFloat("taille", 2f), p.getBoolean("pdf", true),
                p.getInt("rendu", Rendu.NATUREL).coerceIn(0, 2), p.getFloat("contraste", 0.5f).coerceIn(0f, 1f))
        }
    }
}
