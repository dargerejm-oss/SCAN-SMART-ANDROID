package com.jmdargere.scansmart.ui

import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.jmdargere.scansmart.BuildConfig

/** 1.6 : le petit « ❓ » du bandeau : deux lignes qui disent a quoi sert l'ecran. */
fun texteAide(ecran: Ecran): String = when (ecran) {
    Ecran.ACCUEIL -> "Touche la grande tuile verte pour scanner une feuille : pose-la à plat, Scan Smart trouve les bords et la redresse. " +
        "Les autres tuiles servent aux photos de la galerie, aux cartes (recto-verso) et aux vieux tirages papier. Tes documents enregistrés sont plus bas : ✉️ envoie par mail, 💬 par WhatsApp."
    Ecran.PAGES -> "Voici les pages de ton document. Tu peux les monter, les baisser, les tourner, les recadrer ou les retirer. " +
        "Quand c'est bon, choisis le nom et le format, puis touche « Enregistrer »."
    Ecran.RECADRER -> "Fais glisser les 4 ronds jaunes sur les coins de la feuille. « Trouver » les place tout seuls, « Tout » reprend toute la photo, puis touche « Valider »."
    Ecran.MANUEL -> "Le mode d'emploi complet, avec des images. Fais glisser pour tourner les pages."
    Ecran.REGLAGES -> "Ici tu choisis la taille des envois, le format (PDF ou photo), le rendu des pages et tes contacts habituels. Rien n'est obligatoire : les réglages de départ conviennent à presque tout le monde."
}

/** La petite fenetre d'aide (deux lignes + le mode d'emploi complet). */
@Composable
fun AideDialog(texte: String, ouvrirManuel: (() -> Unit)?, fermer: () -> Unit) {
    Fenetre(fermer) {
        Text("❓ À quoi sert cet écran ?", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
        Gap(8)
        Text(texte, color = Texte, fontSize = 16.sp, lineHeight = 23.sp)
        Gap(14)
        if (ouvrirManuel != null) {
            BigButton("📖 Voir le mode d'emploi", color = Violet) { fermer(); ouvrirManuel() }
            Gap(6)
        }
        TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("J'ai compris", color = Gris, fontSize = 16.sp) }
    }
}

/** 1.6 : la fiche « Nouveautes », une seule fois apres une mise a jour (jamais sur une installation neuve). */
@Composable
fun NouveautesDialog(fermer: () -> Unit) {
    Fenetre(fermer) {
        Text("✨ Nouveautés de la version ${BuildConfig.VERSION_NAME.substringBefore(' ')}", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
        Gap(10)
        Column(Modifier.verticalScroll(rememberScrollState()).height(280.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "💬 Envoyer par WhatsApp : un bouton vert, directement sur chaque document.",
                "❓ Un petit « ? » en haut de chaque écran explique à quoi il sert.",
                "ℹ️ Un écran « À propos » avec mes coordonnées.",
                "▶️ Une courte présentation animée, que tu peux revoir quand tu veux (dans « À propos »).",
                "🆕 Quand une mise à jour est proposée, tu vois ce qu'elle apporte.",
            ).forEach { Text(it, color = Texte, fontSize = 16.sp, lineHeight = 22.sp) }
        }
        Gap(12)
        BigButton("J'ai compris", color = Vert, onClick = fermer)
    }
}

/** 1.6 : la presentation animee (GIF dans les assets), lue par Android sans bibliotheque en plus. */
@Composable
fun PresentationDialog(fermer: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = fermer) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                AndroidView(
                    factory = { c ->
                        ImageView(c).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            runCatching {
                                val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(c.assets, "presentation.gif"))
                                setImageDrawable(d)
                                (d as? AnimatedImageDrawable)?.apply { repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; start() }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(430.dp),
                )
                Gap(10)
                BigButton("Commencer", color = Vert, onClick = fermer)
            }
        }
    }
}

/** 1.6 : « À propos » : l'appli, la version, qui l'a faite, comment me joindre, la presentation. */
@Composable
fun AProposDialog(presentation: () -> Unit, manuel: () -> Unit, fermer: () -> Unit) {
    val ctx = LocalContext.current
    fun ouvrir(i: Intent) { runCatching { ctx.startActivity(i) } }
    Fenetre(fermer) {
        Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📄", fontSize = 44.sp)
            Text("Scan Smart", fontWeight = FontWeight.Black, fontSize = 24.sp, color = Texte)
            Text("Version ${BuildConfig.VERSION_NAME}", color = Gris, fontSize = 14.sp)
            Gap(8)
            Text("Application créée par JM Dargère, avec la collaboration de Claude (Anthropic).",
                color = Texte, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Gap(14)
            BigButton("▶️ Revoir la présentation", color = Violet) { fermer(); presentation() }
            Gap(8)
            BigButton("📖 Mode d'emploi", color = Carte2) { fermer(); manuel() }
            Gap(8)
            BigButton("💬 WhatsApp", color = Color(0xFF25D366)) {
                ouvrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/33613371042")))
            }
            Gap(8)
            BigButton("✉️ E-mail", color = Bleu) {
                ouvrir(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:dargerejm@gmail.com")).putExtra(Intent.EXTRA_SUBJECT, "Scan Smart"))
            }
            Gap(8)
            BigButton("📷 Instagram", color = Pourpre) {
                ouvrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/jean_michel_dargere")))
            }
            Gap(8)
            Text("dargerejm@gmail.com · Instagram @jean_michel_dargere", color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center)
            TextButton(onClick = fermer) { Text("Fermer", color = Gris, fontSize = 16.sp) }
        }
    }
}
