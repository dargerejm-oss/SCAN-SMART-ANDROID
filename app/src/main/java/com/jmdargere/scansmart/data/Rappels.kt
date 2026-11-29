package com.jmdargere.scansmart.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jmdargere.scansmart.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 1.5 : rappel d'une date limite (facture a payer, impots...). Une notification la veille, a 10 h.
 * Les rappels sont gardes sur le telephone et reprogrammes apres un redemarrage (Recepteur, BOOT_COMPLETED).
 */
object Rappels {
    private const val CANAL = "rappels"
    private const val JOUR = 24L * 3600 * 1000

    private fun prefs(c: Context) = c.getSharedPreferences("rappels", Context.MODE_PRIVATE)

    /** « quand<TAB>echeance<TAB>titre » par ligne. */
    private fun lire(c: Context): List<Triple<Long, Long, String>> =
        (prefs(c).getString("liste", "") ?: "").lines().mapNotNull { l ->
            val p = l.split('\t'); if (p.size == 3) Triple(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toLongOrNull() ?: 0L, p[2]) else null
        }

    private fun ecrire(c: Context, l: List<Triple<Long, Long, String>>) {
        prefs(c).edit().putString("liste", l.joinToString("\n") { "${it.first}\t${it.second}\t${it.third.replace('\t', ' ')}" }).apply()
    }

    fun date(ms: Long): String = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE).format(Date(ms))

    /** Programme un rappel la veille de [echeance] (a 10 h), ou dans une heure si la veille est deja passee. */
    fun programmer(c: Context, echeance: Long, titre: String): Long {
        var quand = echeance - JOUR + 10 * 3600 * 1000L
        if (quand < System.currentTimeMillis()) quand = System.currentTimeMillis() + 3600 * 1000L
        ecrire(c, lire(c).filter { it.first > System.currentTimeMillis() - JOUR } + Triple(quand, echeance, titre))
        armer(c, quand, echeance, titre)
        return quand
    }

    private fun intention(c: Context, quand: Long, echeance: Long, titre: String): PendingIntent {
        val i = Intent(c, Recepteur::class.java).setAction("com.jmdargere.scansmart.RAPPEL")
            .putExtra("titre", titre).putExtra("echeance", echeance)
        return PendingIntent.getBroadcast(c, (quand / 1000).toInt(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun armer(c: Context, quand: Long, echeance: Long, titre: String) {
        val am = c.getSystemService(AlarmManager::class.java)
        // a peu pres a l'heure (sans permission speciale) : largement assez pour un rappel la veille
        am.setWindow(AlarmManager.RTC_WAKEUP, quand, 30 * 60 * 1000L, intention(c, quand, echeance, titre))
    }

    /** Apres un redemarrage du telephone, les rappels a venir sont reprogrammes. */
    fun rearmer(c: Context) {
        val maintenant = System.currentTimeMillis()
        lire(c).forEach { (quand, ech, titre) -> if (ech > maintenant - JOUR) armer(c, maxOf(quand, maintenant + 60_000L), ech, titre) }
    }

    fun montrer(c: Context, titre: String, echeance: Long) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL, "Rappels de dates limites", NotificationManager.IMPORTANCE_DEFAULT))
        val ouvrir = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CANAL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("📅 À faire avant ${date(echeance)}")
            .setContentText(titre)
            .setStyle(NotificationCompat.BigTextStyle().bigText("« $titre » : date limite ${date(echeance)}."))
            .setContentIntent(ouvrir).setAutoCancel(true).build()
        runCatching { NotificationManagerCompat.from(c).notify((echeance / 1000).toInt() xor titre.hashCode(), n) }
    }

    class Recepteur : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_BOOT_COMPLETED -> rearmer(c)
                "com.jmdargere.scansmart.RAPPEL" -> montrer(c, i.getStringExtra("titre") ?: "Document", i.getLongExtra("echeance", 0L))
            }
        }
    }
}
