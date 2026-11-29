package com.jmdargere.scansmart.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.MainActivity
import com.jmdargere.scansmart.R
import com.jmdargere.scansmart.data.Habituels
import com.jmdargere.scansmart.data.Rappels

/** 1.5 : a qui envoyer ? Les contacts habituels en gros boutons, ou « Autre adresse ». */
@Composable
fun ChoixDestinataire(vm: AppViewModel) {
    var ajout by remember { mutableStateOf(false) }
    if (ajout) AjoutHabituelDialog(vm) { ajout = false }
    Dialog(onDismissRequest = { vm.mailEnAttente = null }) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(20.dp).fillMaxWidth()) {
                Text("✉️ Envoyer à…", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
                Gap(10)
                vm.habituels.forEach { h ->
                    BigButton("✉️ ${h.nom}", color = Violet) { vm.choisirDestinataire(h.mail) }
                    Text(h.mail, color = Gris, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
                }
                BigButton("✉️ Autre adresse", color = Carte2) { vm.choisirDestinataire(null) }
                TextButton(onClick = { ajout = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("➕ Ajouter un contact habituel", color = Violet, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { vm.mailEnAttente = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Annuler", color = Gris, fontSize = 16.sp)
                }
            }
        }
    }
}

/** Ajouter un contact habituel : un nom (« Mutuelle ») et une adresse mail. */
@Composable
fun AjoutHabituelDialog(vm: AppViewModel, fermer: () -> Unit) {
    var nom by remember { mutableStateOf("") }
    var mail by remember { mutableStateOf("") }
    Dialog(onDismissRequest = fermer) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(20.dp).fillMaxWidth()) {
                Text("➕ Contact habituel", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Texte)
                Text("Par exemple ta mutuelle, ton comptable, ton notaire… Ensuite, « Envoyer par mail » te propose ce contact : son adresse est déjà remplie.",
                    color = Gris, fontSize = 14.sp, lineHeight = 19.sp)
                Gap(10)
                OutlinedTextField(nom, { nom = it.take(40) }, label = { Text("Nom (ex. Mutuelle)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Gap(6)
                OutlinedTextField(mail, { mail = it.take(80).trim() }, label = { Text("Adresse mail") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                if (mail.isNotEmpty() && !Habituels.adresseValide(mail)) Text("Cette adresse mail ne semble pas complète.", color = Rouge, fontSize = 13.sp)
                Gap(12)
                BigButton("✓ Ajouter", color = Vert, enabled = Habituels.adresseValide(mail)) { vm.ajouterHabituel(nom, mail); fermer() }
                TextButton(onClick = fermer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Annuler", color = Gris, fontSize = 16.sp) }
            }
        }
    }
}

/** Dans les réglages : la liste des contacts habituels (retirer, ajouter). */
@Composable
fun ContactsHabituels(vm: AppViewModel) {
    var ajout by remember { mutableStateOf(false) }
    if (ajout) AjoutHabituelDialog(vm) { ajout = false }
    Text("✉️ Contacts habituels", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Texte)
    Text("Les personnes à qui tu envoies souvent : leur adresse est déjà remplie dans le mail.", color = Gris, fontSize = 14.sp)
    Gap(8)
    vm.habituels.forEach { h ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp)).background(Carte2).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(h.nom, fontWeight = FontWeight.Bold, color = Texte, fontSize = 15.sp)
                Text(h.mail, color = Gris, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.retirerHabituel(h) }, contentAlignment = Alignment.Center) {
                Text("✕", color = Rouge, fontWeight = FontWeight.Black, fontSize = 18.sp)
            }
        }
    }
    Gap(6)
    BigButton("➕ Ajouter un contact", color = Violet) { ajout = true }
}

/** 1.5 : date limite reperee (« à payer avant le… ») : rappel la veille. */
@Composable
fun CarteEcheance(vm: AppViewModel, echeance: Long, titre: String) {
    val ctx = LocalContext.current
    // Android 13 et plus : il faut l'accord pour afficher la notification de rappel
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.programmerRappel(echeance, titre)
        if (!ok) Toast.makeText(ctx, "Sans l'autorisation des notifications, le rappel ne pourra pas s'afficher.", Toast.LENGTH_LONG).show()
    }
    Column(Modifier.fillMaxWidth().background(Orange.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
        .border(1.dp, Orange.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(12.dp)) {
        Text("📅 Date limite repérée : ${Rappels.date(echeance)}", fontWeight = FontWeight.Bold, color = Texte, fontSize = 15.sp)
        Gap(6)
        BigButton("🔔 Me le rappeler la veille", color = Orange) {
            val besoin = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (besoin) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.programmerRappel(echeance, titre)
        }
    }
}

/** Une petite puce de dossier (filtre de « Mes documents »). */
@Composable
fun Puce(texte: String, choisie: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (choisie) Violet else Carte2)
        .clickable(onClick = onClick).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(texte, color = if (choisie) Color.White else Texte, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

/** 1.5 : pose le bouton « Scanner » sur l'ecran d'accueil du telephone (Android demande confirmation). */
fun poserRaccourci(ctx: Context, vm: AppViewModel) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(ctx)) {
        Toast.makeText(ctx, "Ce téléphone ne permet pas de poser le bouton : garde le doigt sur l'icône de Scan Smart et choisis « Scanner ».", Toast.LENGTH_LONG).show()
        return
    }
    val info = ShortcutInfoCompat.Builder(ctx, "scanner_epingle")
        .setShortLabel("Scanner").setLongLabel("Scanner un document")
        .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
        .setIntent(Intent(MainActivity.ACTION_SCANNER).setClassName(ctx, MainActivity::class.java.name))
        .build()
    if (ShortcutManagerCompat.requestPinShortcut(ctx, info, null)) vm.noterRaccourci()
}
