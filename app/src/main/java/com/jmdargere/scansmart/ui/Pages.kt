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
import com.jmdargere.scansmart.data.fmtMo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Miniatures des pages (gardees en memoire, rafraichies a chaque retouche). */
object Miniatures {
    private val cache = android.util.LruCache<String, ImageBitmap>(60)
    fun cle(p: Page) = "${p.id}#${p.version}"
    fun deja(p: Page): ImageBitmap? = cache.get(cle(p))
    suspend fun charger(f: File, p: Page, cote: Int = 500): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching { Images.lire(f, cote).asImageBitmap().also { cache.put(cle(p), it) } }.getOrNull()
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
        itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
            CartePage(vm, p, i, pages.size,
                monter = { vm.monter(i) }, descendre = { vm.descendre(i) }, tourner = { vm.tourner(i) },
                recadrer = { recadrer(p.id) },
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
                    OutlinedTextField(vm.nom, { vm.nom = it.take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Gap(12)
                    ChoixFormat(vm.reglages) { vm.changerReglages(it) }
                    Gap(8)
                    ChoixCouleur(vm.reglages) { vm.changerReglages(it) }
                    Gap(10)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = taille).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("📏", fontSize = 22.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(if (vm.reglages.tailleMo <= 0f) "Taille : pas de limite" else "Taille maximale : ${fmtMo(vm.reglages.tailleMo)}",
                            fontSize = 16.sp, color = Texte, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("Changer ›", color = Violet, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
            item {
                BigButton(if (vm.reglages.pdf) "💾 Enregistrer le PDF" else "💾 Enregistrer les images", color = Vert,
                    modifier = Modifier.height(64.dp)) { vm.enregistrer() }
            }
            item {
                Text(if (vm.reglages.pdf) "Toutes les pages vont dans un seul fichier PDF." else "Chaque page devient une image JPEG.",
                    color = Gris, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    }
}

@Composable
private fun CartePage(vm: AppViewModel, p: Page, i: Int, n: Int, monter: () -> Unit, descendre: () -> Unit,
                      tourner: () -> Unit, recadrer: () -> Unit, retirer: () -> Unit) {
    var img by remember(Miniatures.cle(p)) { mutableStateOf(Miniatures.deja(p)) }
    LaunchedEffect(Miniatures.cle(p)) { if (img == null) img = Miniatures.charger(vm.fichierPage(p), p) }
    BoxCard {
        Row {
            Box(Modifier.width(120.dp).height(160.dp).clip(RoundedCornerShape(10.dp)).background(Carte2)
                .border(1.dp, Carte2, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                img?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth()) }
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
                Outil("🗑️", "Retirer cette page", true, Modifier.fillMaxWidth(), retirer, fond = Rouge.copy(alpha = 0.12f))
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

/** Couleurs ou noir et blanc net (plus lisible et plus leger pour du texte). */
@Composable
fun ChoixCouleur(r: Reglages, changer: (Reglages) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GrosChoix("🎨", "Couleurs", "comme la photo", !r.noirEtBlanc, Modifier.weight(1f)) { changer(r.copy(noirEtBlanc = false)) }
        GrosChoix("📃", "Noir et blanc", "net et léger", r.noirEtBlanc, Modifier.weight(1f)) { changer(r.copy(noirEtBlanc = true)) }
    }
}

@Composable
private fun GrosChoix(emoji: String, titre: String, sous: String, choisi: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(if (choisi) Violet else Carte2).clickable(onClick = onClick)
        .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 24.sp)
        Text((if (choisi) "✓ " else "") + titre, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp,
            color = if (choisi) Color.White else Texte)
        Text(sous, fontSize = 13.sp, color = if (choisi) Color(0xE6FFFFFF) else Gris, textAlign = TextAlign.Center)
    }
}
