package com.jmdargere.scansmart.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.data.Images
import com.jmdargere.scansmart.data.Page
import com.jmdargere.scansmart.data.Reglages
import com.jmdargere.scansmart.data.Rendu
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.mutableFloatStateOf
import kotlinx.coroutines.launch
import com.jmdargere.scansmart.data.fmtMo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Miniatures des pages : la page « naturelle » reduite, puis le rendu choisi applique dessus
 * (les vignettes montrent tout de suite le resultat). Rafraichies a chaque retouche ou changement de rendu.
 */
object Miniatures {
    private val base = android.util.LruCache<String, android.graphics.Bitmap>(40)
    private val rendus = android.util.LruCache<String, ImageBitmap>(80)
    private val originaux = android.util.LruCache<String, ImageBitmap>(40)
    private fun cleBase(p: Page) = "${p.id}#${p.version}"
    fun cle(p: Page, r: Reglages) = "${cleBase(p)}#${r.rendu}#${(r.contraste * 100).toInt()}"
    fun deja(p: Page, r: Reglages): ImageBitmap? = rendus.get(cle(p, r))
    fun dejaOriginal(p: Page): ImageBitmap? = originaux.get(cleBase(p))
    private fun lireBase(f: File, p: Page): android.graphics.Bitmap =
        base.get(cleBase(p)) ?: Images.lire(f, 500).also { base.put(cleBase(p), it) }
    suspend fun charger(f: File, p: Page, r: Reglages): ImageBitmap? = withContext(Dispatchers.Default) {
        runCatching { Images.rendu(lireBase(f, p), r.rendu, r.contraste).asImageBitmap().also { rendus.put(cle(p, r), it) } }.getOrNull()
    }
    /** La page sans aucune retouche (appui long : avant / apres). */
    suspend fun original(f: File, p: Page): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching { lireBase(f, p).asImageBitmap().also { originaux.put(cleBase(p), it) } }.getOrNull()
    }
}

/**
 * Le document en cours : les pages dans l'ordre (monter, descendre, tourner, recadrer, retirer),
 * puis le choix PDF / JPEG, couleurs / noir et blanc, le nom, et le gros bouton « Enregistrer ».
 */
@Composable
fun PagesEcran(vm: AppViewModel, scanner: () -> Unit, galerie: () -> Unit, recadrer: (String) -> Unit,
               taille: () -> Unit) {
    val pages = vm.pages
    var aSigner by remember { mutableStateOf<Page?>(null) }
    aSigner?.let { s -> vm.pages.firstOrNull { it.id == s.id }?.let { SignatureDialog(vm, it) { aSigner = null } } }
    Column {
    // « Remettre » reste toujours visible en haut, meme si la liste est descendue
    vm.retiree?.let {
        Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp, 16.dp, 0.dp).background(Color(0xFFFFF0E0), RoundedCornerShape(16.dp))
            .border(1.dp, Orange.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Page retirée du document.", color = Texte, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Orange).clickable { vm.remettre() }.padding(14.dp, 10.dp)) {
                Text("↩️ Remettre", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
    LazyColumn(contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 30.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (pages.isEmpty()) item {
            BoxCard {
                Text("Aucune page pour l'instant.", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Texte)
                Text("Touche « Scanner » pour commencer.", color = Gris, fontSize = 15.sp)
            }
        }
        if (pages.isNotEmpty()) item { CarteRendu(vm.reglages) { vm.changerReglages(it) } }
        itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
            CartePage(vm, p, i, pages.size,
                monter = { vm.monter(i) }, descendre = { vm.descendre(i) }, tourner = { vm.tourner(i) },
                recadrer = { recadrer(p.id) },
                signer = { aSigner = p },
                retirer = { vm.retirer(i) })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(if (pages.isEmpty()) "📷 Scanner" else "➕ Scanner", Modifier.weight(1f), color = Bleu, onClick = scanner)
                BigButton("🖼️ Galerie", Modifier.weight(1f), color = Pourpre, onClick = galerie)
            }
        }
        if (pages.isNotEmpty()) {
            item { SectionTitle("💾 Enregistrer") }
            item {
                BoxCard {
                    Text("Nom du document", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Gris)
                    OutlinedTextField(vm.nom, { vm.changerNom(it) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Gap(12)
                    if (vm.reglages.photos) {
                        Text("🖼️ Chaque photo est enregistrée à part, en haute qualité, dans la galerie (album « Photos numérisées »).",
                            color = Texte, fontSize = 15.sp, lineHeight = 20.sp)
                    } else ChoixFormat(vm.reglages) { vm.changerReglages(it) }
                    Gap(10)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = taille).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("📏", fontSize = 22.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(if (vm.reglages.tailleMo <= 0f) "Taille pour l'envoi : pas de limite" else "Taille pour l'envoi : ${fmtMo(vm.reglages.tailleMo)}",
                            fontSize = 16.sp, color = Texte, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("Changer ›", color = Violet, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
            item {
                BigButton(when { vm.reglages.photos -> "💾 Enregistrer les photos"; vm.reglages.pdf -> "💾 Enregistrer le PDF"; else -> "💾 Enregistrer les images" }, color = Vert,
                    modifier = Modifier.height(64.dp)) { vm.enregistrer() }
            }
            item {
                Text((when { vm.reglages.photos -> "Chaque photo devient une image à part."; vm.reglages.pdf -> "Toutes les pages vont dans un seul fichier PDF."; else -> "Chaque page devient une image JPEG." }) +
                    " La version de bonne qualité reste sur le téléphone ; seule la copie envoyée est réduite.",
                    color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    }
}

@Composable
private fun CartePage(vm: AppViewModel, p: Page, i: Int, n: Int, monter: () -> Unit, descendre: () -> Unit,
                      tourner: () -> Unit, recadrer: () -> Unit, signer: () -> Unit, retirer: () -> Unit) {
    val r = vm.reglages
    var img by remember(Miniatures.cle(p, r)) { mutableStateOf(Miniatures.deja(p, r)) }
    LaunchedEffect(Miniatures.cle(p, r)) { if (img == null) img = Miniatures.charger(vm.fichierPage(p), p, r) }
    // appui long sur la vignette : l'original, pour comparer (avant / apres)
    var original by remember(p.id, p.version) { mutableStateOf(Miniatures.dejaOriginal(p)) }
    var montrer by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    BoxCard {
        Row {
            Box(Modifier.width(120.dp).height(160.dp).clip(RoundedCornerShape(10.dp)).background(Carte2)
                .border(1.dp, Carte2, RoundedCornerShape(10.dp))
                .pointerInput(p.id, p.version) {
                    detectTapGestures(onPress = {
                        if (original == null) scope.launch { original = Miniatures.original(vm.fichierPage(p), p) }
                        montrer = true
                        tryAwaitRelease()
                        montrer = false
                    })
                }, contentAlignment = Alignment.Center) {
                val vue = if (montrer) original ?: img else img
                vue?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth()) }
                if (montrer) Text("Original", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(6.dp)).padding(6.dp, 2.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Page ${i + 1}", fontWeight = FontWeight.Black, fontSize = 22.sp, color = Texte)
                Text("sur $n", color = Gris, fontSize = 14.sp)
                Gap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Outil("⬆️", "Monter", i > 0, Modifier.weight(1f), monter)
                    Outil("⬇️", "Baisser", i < n - 1, Modifier.weight(1f), descendre)
                }
                Gap(6)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Outil("🔄", "Tourner", true, Modifier.weight(1f), tourner)
                    Outil("✂️", "Recadrer", true, Modifier.weight(1f), recadrer)
                }
                Gap(6)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Outil("✍️", "Signer", true, Modifier.weight(1f), signer)
                    Outil("🗑️", "Retirer", true, Modifier.weight(1f), retirer, fond = Rouge.copy(alpha = 0.12f))
                }
            }
        }
    }
}

/** Petit bouton d'outil : emoji + mot, grise s'il ne sert a rien (ex. monter la 1re page). */
@Composable
private fun Outil(emoji: String, texte: String, actif: Boolean, modifier: Modifier, onClick: () -> Unit, fond: Color = Carte2) {
    Row(modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(fond)
        .then(if (actif) Modifier.clickable(onClick = onClick) else Modifier).alpha(if (actif) 1f else 0.35f)
        .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(emoji, fontSize = 17.sp)
        Spacer(Modifier.width(4.dp))
        Text(texte, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Texte, maxLines = 1)
    }
}

/** PDF (un seul fichier) ou JPEG (une image par page). */
@Composable
fun ChoixFormat(r: Reglages, changer: (Reglages) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GrosChoix("📄", "PDF", "un seul fichier", r.pdf, Modifier.weight(1f)) { changer(r.copy(pdf = true)) }
        GrosChoix("🖼️", "JPEG", "une image par page", !r.pdf, Modifier.weight(1f)) { changer(r.copy(pdf = false)) }
    }
}

/** Les trois rendus (1.1) : Document (net), Naturel (sans retouche), Photo (photos papier). */
@Composable
fun ChoixRendu(r: Reglages, changer: (Reglages) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GrosChoix("📄", "Document", "net, pour le texte", r.rendu == Rendu.DOCUMENT, Modifier.weight(1f), 15) { changer(r.copy(rendu = Rendu.DOCUMENT)) }
        GrosChoix("🎨", "Naturel", "sans retouche", r.rendu == Rendu.NATUREL, Modifier.weight(1f), 15) { changer(r.copy(rendu = Rendu.NATUREL)) }
        GrosChoix("🖼️", "Photo", "photos papier", r.rendu == Rendu.PHOTO, Modifier.weight(1f), 15) { changer(r.copy(rendu = Rendu.PHOTO)) }
    }
}

/** Le rendu, le petit curseur « Doux ↔ Fort » et, pour les photos, le conseil contre les reflets. */
@Composable
fun CarteRendu(r: Reglages, changer: (Reglages) -> Unit) {
    BoxCard {
        ChoixRendu(r, changer)
        Gap(6)
        var c by remember(r.contraste) { mutableFloatStateOf(r.contraste) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Doux", color = Gris, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Slider(c, { c = it }, onValueChangeFinished = { changer(r.copy(contraste = c)) },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(thumbColor = Violet, activeTrackColor = Violet, inactiveTrackColor = Carte2))
            Text("Fort", color = Gris, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (r.photos) Text("💡 Sans flash, près d'une fenêtre, pour éviter les reflets.", color = Texte, fontSize = 14.sp)
        Text("Garde le doigt sur une page pour voir l'original.", color = Gris, fontSize = 13.sp)
    }
}

@Composable
private fun GrosChoix(emoji: String, titre: String, sous: String, choisi: Boolean, modifier: Modifier, taille: Int = 17, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (choisi) Violet else Carte2).clickable(onClick = onClick)
        .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 24.sp)
        Text((if (choisi) "✓ " else "") + titre, fontWeight = FontWeight.ExtraBold, fontSize = taille.sp, maxLines = 1,
            color = if (choisi) Color.White else Texte)
        Text(sous, fontSize = 13.sp, color = if (choisi) Color(0xE6FFFFFF) else Gris, textAlign = TextAlign.Center)
    }
}
