package com.jmdargere.scansmart.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.BuildConfig
import com.jmdargere.scansmart.data.Chiffrement
import com.jmdargere.scansmart.data.DocEnregistre
import com.jmdargere.scansmart.data.fmtBytes

/** Une fenetre simple, comme les autres de l'appli. */
@Composable
private fun Fenetre(fermer: () -> Unit, contenu: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = fermer) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(20.dp).fillMaxWidth()) { contenu() }
        }
    }
}

/**
 * 1.2 : « Plus… » (rangé à part pour que le chemin de base reste simple) :
 * protéger un document par mot de passe, ou assembler plusieurs documents en un seul PDF.
 */
@Composable
fun PlusDialog(vm: AppViewModel, fermer: () -> Unit) {
    var choix by remember { mutableStateOf(0) }
    when (choix) {
        1 -> ProtegerDialog(vm, fermer)
        2 -> AssemblerDialog(vm, fermer)
        else -> Fenetre(fermer) {
            Text("Pour aller plus loin", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
            Gap(4)
            Text("L'original n'est jamais modifié : une copie est créée.", color = Gris, fontSize = 14.sp)
            Gap(14)
            BigButton("🔒 Protéger par mot de passe", color = Violet) { choix = 1 }
            Gap(8)
            BigButton("📎 Assembler des PDF", color = Turquoise) { choix = 2 }
            TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fermer", color = Gris, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun ListeChoix(docs: List<DocEnregistre>, rang: (DocEnregistre) -> Int?, toucher: (DocEnregistre) -> Unit) {
    LazyColumn(Modifier.heightIn(max = 300.dp)) {
        items(docs, key = { it.uri.toString() }) { d ->
            val n = rang(d)
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
                .background(if (n != null) Violet.copy(alpha = 0.12f) else Carte2).clickable { toucher(d) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(if (n != null) Violet else Color.White), contentAlignment = Alignment.Center) {
                    Text(if (n != null) "$n" else "", color = Color.White, fontWeight = FontWeight.Black, fontSize = 15.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text((if (d.pdf) "📄 " else "🖼️ ") + d.nom, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Texte,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(fmtBytes(d.octets), color = Gris, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ProtegerDialog(vm: AppViewModel, fermer: () -> Unit) {
    val docs = vm.documents.filter { !it.nom.contains("(protégé)") }
    var doc by remember { mutableStateOf<DocEnregistre?>(null) }
    var m1 by remember { mutableStateOf("") }
    var m2 by remember { mutableStateOf("") }
    Fenetre(fermer) {
        Text("🔒 Protéger par mot de passe", fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Texte)
        Gap(6)
        if (doc == null) {
            Text("Touche le document à protéger :", color = Gris, fontSize = 15.sp)
            Gap(8)
            if (docs.isEmpty()) Text("Aucun document enregistré pour l'instant.", color = Gris)
            ListeChoix(docs, { null }) { doc = it }
        } else {
            Text(doc!!.nom, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Texte, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Gap(10)
            OutlinedTextField(m1, { m1 = it.take(32) }, label = { Text("Mot de passe") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth())
            Gap(6)
            OutlinedTextField(m2, { m2 = it.take(32) }, label = { Text("Le même, une 2e fois") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth())
            Gap(6)
            val probleme = when {
                m1.isEmpty() -> null
                !Chiffrement.motDePasseValide(m1) -> "Au moins 4 caractères, sans emoji."
                m2.isNotEmpty() && m1 != m2 -> "Les deux mots de passe ne sont pas pareils."
                else -> null
            }
            Text(probleme ?: "Retiens-le bien : sans lui, la copie protégée ne s'ouvre plus. L'appli ne le garde pas.",
                color = if (probleme != null) Rouge else Gris, fontSize = 13.sp)
            Gap(12)
            BigButton("🔒 Créer la copie protégée", color = Violet, enabled = Chiffrement.motDePasseValide(m1) && m1 == m2) {
                vm.proteger(doc!!, m1); fermer()
            }
            TextButton(onClick = { doc = null; m1 = ""; m2 = "" }) { Text("‹ Choisir un autre document", color = Gris) }
        }
        TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fermer", color = Gris, fontSize = 16.sp) }
    }
}

@Composable
private fun AssemblerDialog(vm: AppViewModel, fermer: () -> Unit) {
    val docs = vm.documents.filter { !it.nom.contains("(protégé)") }
    var choisis by remember { mutableStateOf<List<DocEnregistre>>(emptyList()) }
    Fenetre(fermer) {
        Text("📎 Assembler des PDF", fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Texte)
        Gap(4)
        Text("Touche les documents dans l'ordre voulu : ils seront mis bout à bout dans un seul PDF.", color = Gris, fontSize = 14.sp)
        Gap(8)
        if (docs.size < 2) Text("Il faut au moins deux documents enregistrés.", color = Gris)
        ListeChoix(docs, { d -> choisis.indexOfFirst { it.uri == d.uri }.takeIf { it >= 0 }?.plus(1) }) { d ->
            choisis = if (choisis.any { it.uri == d.uri }) choisis.filter { it.uri != d.uri } else choisis + d
        }
        Gap(12)
        BigButton(if (choisis.size >= 2) "📎 Assembler (${choisis.size} documents)" else "📎 Assembler", color = Turquoise, enabled = choisis.size >= 2) {
            vm.assembler(choisis); fermer()
        }
        TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fermer", color = Gris, fontSize = 16.sp) }
    }
}

/** 1.2 : « Un souci ? Écris-moi » : message deja rempli (appli, version, telephone). Rien ne part tout seul. */
@Composable
fun SouciDialog(fermer: () -> Unit) {
    val ctx = LocalContext.current
    val fiche = "Scan Smart ${BuildConfig.VERSION_NAME}\nTéléphone : ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n\nMon souci : "
    fun ouvrir(i: Intent) { runCatching { ctx.startActivity(i) } }
    Fenetre(fermer) {
        Text("💬 Un souci ? Écris-moi", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
        Gap(6)
        Text("Ton message est déjà prêt avec le nom de l'appli, sa version et ton modèle de téléphone : écris juste ton souci. Je réponds moi-même.",
            color = Gris, fontSize = 14.sp, lineHeight = 19.sp)
        Gap(14)
        BigButton("💬 WhatsApp", color = Color(0xFF25D366)) {
            ouvrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/33613371042?text=" + Uri.encode(fiche))))
        }
        Gap(8)
        BigButton("✉️ E-mail", color = Bleu) {
            ouvrir(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:dargerejm@gmail.com"))
                .putExtra(Intent.EXTRA_SUBJECT, "Scan Smart").putExtra(Intent.EXTRA_TEXT, fiche))
        }
        Gap(6)
        Text("+33 6 13 37 10 42 · dargerejm@gmail.com", color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Fermer", color = Gris, fontSize = 16.sp) }
    }
}

/** Fin de l'essai de 30 jours : un seul ecran, pour obtenir la version complete (les documents restent sur le telephone). */
@Composable
fun EssaiTermine() {
    val ctx = LocalContext.current
    val message = "Bonjour, je voudrais la version complète de Scan Smart.\nTéléphone : ${Build.MANUFACTURER} ${Build.MODEL}"
    fun ouvrir(i: Intent) { runCatching { ctx.startActivity(i) } }
    Column(Modifier.fillMaxWidth().background(Fond).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Gap(40)
        Text("📄", fontSize = 64.sp)
        Gap(12)
        Text("Scan Smart", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Texte)
        Gap(16)
        Text("Ta période d'essai de 30 jours est terminée.", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Texte, textAlign = TextAlign.Center)
        Gap(10)
        Text("Merci d'avoir essayé Scan Smart ! Installe la version complète pour continuer à scanner. Tes documents déjà enregistrés restent sur le téléphone (Documents › Scan Smart).",
            color = Gris, textAlign = TextAlign.Center, lineHeight = 22.sp)
        Gap(20)
        Text("Pour obtenir la version complète, écris-moi :", fontWeight = FontWeight.Bold, color = Texte, textAlign = TextAlign.Center)
        Gap(10)
        BigButton("💬 WhatsApp", color = Color(0xFF25D366)) {
            ouvrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/33613371042?text=" + Uri.encode(message))))
        }
        Gap(8)
        BigButton("✉️ E-mail", color = Bleu) {
            ouvrir(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:dargerejm@gmail.com"))
                .putExtra(Intent.EXTRA_SUBJECT, "Scan Smart : version complète").putExtra(Intent.EXTRA_TEXT, message))
        }
        Gap(8)
        Text("+33 6 13 37 10 42 · dargerejm@gmail.com", color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
