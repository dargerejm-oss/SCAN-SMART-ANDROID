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

/**
 * Les quelques reglages de l'appli (peu d'options, comme Clean Smart).
 * - tailleMo : taille maximale d'un envoi (2 Mo par defaut, pour passer par mail) ; 0 = pas de limite.
 * - pdf : enregistrer en PDF (sinon en images JPEG).
 * - noirEtBlanc : page en noir et blanc nette (plus lisible et plus leger) ; sinon en couleurs.
 */
data class Reglages(val tailleMo: Float = 2f, val pdf: Boolean = true, val noirEtBlanc: Boolean = false) {
    val octetsMax: Long get() = if (tailleMo <= 0f) Long.MAX_VALUE else (tailleMo * 1024 * 1024).toLong()

    fun save(ctx: Context) {
        ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit()
            .putFloat("taille", tailleMo).putBoolean("pdf", pdf).putBoolean("nb", noirEtBlanc).apply()
    }

    companion object {
        fun load(ctx: Context): Reglages {
            val p = ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE)
            return Reglages(p.getFloat("taille", 2f), p.getBoolean("pdf", true), p.getBoolean("nb", false))
        }
    }
}
