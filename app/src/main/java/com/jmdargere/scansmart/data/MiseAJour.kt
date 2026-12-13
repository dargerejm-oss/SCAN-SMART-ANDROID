package com.jmdargere.scansmart.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.File
import com.jmdargere.scansmart.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Mise a jour en un geste : a chaque retour dans l'appli (au plus toutes les 10 minutes), l'appli regarde sur GitHub le numero de la derniere version
 * (petit fichier version.json publie avec l'APK). Aucune donnee personnelle n'est envoyee.
 * Si une version plus recente existe, un bandeau propose de l'installer : l'appli telecharge elle-meme le fichier et lance
 * l'installation d'Android (repli sur le navigateur si ca echoue).
 */
object MiseAJour {

    private const val DEPOT = "https://github.com/dargerejm-oss/SCAN-SMART-ANDROID/releases/latest/download/"

    /** Le lien direct (toujours la derniere version) ; la version d'essai se met a jour avec l'APK d'essai. */
    val lienApk: String get() = DEPOT + if (Essai.actif) "SCAN_SMART_TEST_30_JOURS.apk" else "SCAN_SMART.apk"

    /** Retourne le nom de la nouvelle version (ex. "1.8"), ou null si on est a jour. */
    fun verifier(ctx: Context, forcer: Boolean = false): String? {
        val p = ctx.getSharedPreferences("mise_a_jour", Context.MODE_PRIVATE)
        val maintenant = System.currentTimeMillis()
        // toutes les 10 minutes au plus : le petit fichier version.json est minuscule, une nouvelle version se voit presque tout de suite
        if (!forcer && maintenant - p.getLong("dernier", 0) < 10L * 60 * 1000) {
            return p.getString("nouvelle", null)?.takeIf { p.getInt("code", 0) > BuildConfig.VERSION_CODE }
        }
        return runCatching {
            val c = URL(DEPOT + "version.json").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.instanceFollowRedirects = true
            val js = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val code = js.optInt("versionCode")
            val nom = js.optString("versionName")
            val notes = js.optJSONObject("notes")?.optString("fr").orEmpty()
            p.edit().putLong("dernier", maintenant).putInt("code", code).putString("nouvelle", nom).putString("notes_fr", notes).apply()
            nom.takeIf { code > BuildConfig.VERSION_CODE }
        }.getOrNull()
    }

    /** 1.6 : ce que la nouvelle version apporte (texte court publie dans version.json), ou null. */
    fun notes(ctx: Context): String? =
        ctx.getSharedPreferences("mise_a_jour", Context.MODE_PRIVATE).getString("notes_fr", null)?.takeIf { it.isNotBlank() }

    /** Telecharge la nouvelle version dans le cache de l'appli (avec la progression du sablier). */
    fun telecharger(ctx: Context, progress: (String, Int) -> Unit): File {
        val dossier = File(ctx.cacheDir, "maj").apply { mkdirs() }
        dossier.listFiles()?.forEach { it.delete() }
        val f = File(dossier, "ScanSmart.apk")
        val c = URL(lienApk).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000
        c.instanceFollowRedirects = true
        val total = c.contentLengthLong
        if (c.responseCode != 200) throw IllegalStateException("HTTP " + c.responseCode)
        c.inputStream.use { i ->
            f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var lu = 0L
                var dernier = -1
                while (true) {
                    val n = i.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n); lu += n
                    val pct = if (total > 0) (100 * lu / total).toInt() else 50
                    if (pct != dernier) { dernier = pct; progress("Téléchargement : ${fmtBytes(lu)} sur ${fmtBytes(total.coerceAtLeast(lu))}", pct) }
                }
            }
        }
        if (total > 0 && f.length() != total) throw IllegalStateException("incomplet")
        return f
    }

    /** Donne le fichier a l'installateur d'Android, qui demande la confirmation (et une seule fois l'autorisation). */
    fun installer(ctx: Context, f: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            f.inputStream().use { i ->
                s.openWrite("ScanSmart", 0, f.length()).use { o -> i.copyTo(o); s.fsync(o) }
            }
            val intent = Intent(ctx, Recepteur::class.java).setPackage(ctx.packageName)
            val pend = PendingIntent.getBroadcast(ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pend.intentSender)
        }
    }

    /** Reponse de l'installateur : on ouvre sa fenetre de confirmation. */
    class Recepteur : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                @Suppress("DEPRECATION")
                val confirmer = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirmer.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(confirmer) }
            }
        }
    }
}
