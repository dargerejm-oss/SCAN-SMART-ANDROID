package com.jmdargere.scansmart.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Ouvrir, partager, envoyer par mail un document enregistre. */
object Partage {

    private fun mime(pdf: Boolean) = if (pdf) "application/pdf" else "image/jpeg"

    fun ouvrir(ctx: Context, uri: Uri, pdf: Boolean) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime(pdf)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(i) }.onFailure {
            Toast.makeText(ctx, "Aucune appli pour ouvrir ce fichier sur ce téléphone.", Toast.LENGTH_LONG).show()
        }
    }

    private fun envoi(uris: List<Uri>, pdf: Boolean, sujet: String, a: String? = null): Intent {
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
                else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.type = mime(pdf)
        i.putExtra(Intent.EXTRA_SUBJECT, sujet)
        // 1.5 : contact habituel : son adresse est deja remplie
        if (!a.isNullOrBlank()) i.putExtra(Intent.EXTRA_EMAIL, arrayOf(a))
        i.clipData = ClipData.newRawUri(sujet, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return i
    }

    /** Toutes les applis (WhatsApp, Drive, Messages...). */
    fun partager(ctx: Context, uris: List<Uri>, pdf: Boolean, sujet: String) {
        if (uris.isEmpty()) return
        runCatching { ctx.startActivity(Intent.createChooser(envoi(uris, pdf, sujet), "Envoyer avec…")) }
    }

    /** 1.6 : directement WhatsApp (ou WhatsApp Business) ; s'il n'est pas installe, on propose toutes les applis. */
    fun whatsapp(ctx: Context, uris: List<Uri>, pdf: Boolean, sujet: String) {
        if (uris.isEmpty()) return
        for (pk in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val ok = runCatching { ctx.startActivity(envoi(uris, pdf, sujet).setPackage(pk)) }.isSuccess
            if (ok) return
        }
        Toast.makeText(ctx, "WhatsApp n'est pas installé sur ce téléphone : choisis une autre appli.", Toast.LENGTH_LONG).show()
        partager(ctx, uris, pdf, sujet)
    }

    /** Seulement les applis de mail (Gmail, Outlook...) ; s'il n'y en a pas, toutes les applis. */
    fun envoyerMail(ctx: Context, uris: List<Uri>, pdf: Boolean, sujet: String, a: String? = null) {
        if (uris.isEmpty()) return
        val dest = a
        // les applis de mail du telephone (celles qui savent ouvrir un lien « mailto: »)
        // on vise directement leur fenetre « nouveau mail » (sinon Gmail propose aussi « Chat »)
        val pm = ctx.packageManager
        val intents = pm.queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0)
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { ri ->
                val a = ri.activityInfo
                envoi(uris, pdf, sujet, dest).setClassName(a.packageName, a.name).takeIf { it.resolveActivity(pm) != null }
                    ?: envoi(uris, pdf, sujet, dest).setPackage(a.packageName).takeIf { it.resolveActivity(pm) != null }
            }
        val ok = runCatching {
            when (intents.size) {
                0 -> error("aucune appli de mail")
                1 -> ctx.startActivity(intents[0])
                else -> ctx.startActivity(Intent.createChooser(intents[0], "Envoyer par mail avec…")
                    .putExtra(Intent.EXTRA_INITIAL_INTENTS, intents.drop(1).toTypedArray()))
            }
        }.isSuccess
        if (!ok) partager(ctx, uris, pdf, sujet)
    }
}
