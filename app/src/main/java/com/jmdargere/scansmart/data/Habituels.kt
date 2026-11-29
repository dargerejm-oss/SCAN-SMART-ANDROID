package com.jmdargere.scansmart.data

import android.content.Context

/** 1.5 : un contact a qui on envoie souvent (mutuelle, comptable, notaire, famille...). */
data class Habituel(val nom: String, val mail: String)

/** Les contacts habituels, gardes sur le telephone seulement (« nom<TAB>adresse » par ligne). */
object Habituels {
    private fun prefs(c: Context) = c.getSharedPreferences("habituels", Context.MODE_PRIVATE)

    fun liste(c: Context): List<Habituel> =
        (prefs(c).getString("liste", "") ?: "").lines().mapNotNull { l ->
            val p = l.split('\t'); if (p.size == 2 && p[1].isNotBlank()) Habituel(p[0], p[1]) else null
        }

    fun enregistrer(c: Context, l: List<Habituel>) {
        prefs(c).edit().putString("liste", l.joinToString("\n") { "${it.nom.replace('\t', ' ')}\t${it.mail.trim()}" }).apply()
    }

    fun adresseValide(m: String) = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(m.trim())
}
