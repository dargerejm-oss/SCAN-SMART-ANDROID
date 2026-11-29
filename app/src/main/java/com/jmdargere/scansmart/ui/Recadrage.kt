package com.jmdargere.scansmart.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.data.Coins
import com.jmdargere.scansmart.data.Images
import com.jmdargere.scansmart.data.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Recadrage a la main : la photo d'origine, et 4 gros ronds a faire glisser sur les coins de la feuille.
 * « Valider » redresse la page (perspective corrigee).
 */
@Composable
fun Recadrage(vm: AppViewModel, p: Page, fini: () -> Unit) {
    var photo by remember(p.id) { mutableStateOf<ImageBitmap?>(null) }
    var coins by remember(p.id) { mutableStateOf(vm.coins(p) ?: Coins.TOUT) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(p.id) {
        photo = withContext(Dispatchers.IO) { runCatching { Images.lire(vm.fichierOrigine(p), 1400).asImageBitmap() }.getOrNull() }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Text("Fais glisser les 4 ronds jaunes sur les coins de la feuille, puis touche « Valider ».",
            color = Texte, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val img = photo
            if (img == null) {
                Text("Chargement…", color = Gris, fontSize = 16.sp)
            } else {
                // la photo entiere, a la plus grande taille possible
                val rapport = img.width.toFloat() / img.height
                val lMax = constraints.maxWidth.toFloat(); val hMax = constraints.maxHeight.toFloat()
                val (lw, lh) = if (lMax / hMax > rapport) (hMax * rapport) to hMax else lMax to (lMax / rapport)
                val d = LocalDensity.current
                Box(Modifier.size(with(d) { lw.toDp() }, with(d) { lh.toDp() })) {
                    Image(img, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                    val rayon = with(d) { 16.dp.toPx() }
                    val prise = with(d) { 44.dp.toPx() }
                    var actif by remember { mutableStateOf(-1) }
                    Canvas(Modifier.fillMaxSize().pointerInput(lw, lh) {
                        detectDragGestures(
                            onDragStart = { o ->
                                // le coin le plus proche du doigt
                                actif = coins.pts.withIndex().minByOrNull { (_, c) ->
                                    val dx = c.first * lw - o.x; val dy = c.second * lh - o.y; dx * dx + dy * dy
                                }?.let { (i, c) ->
                                    val dx = c.first * lw - o.x; val dy = c.second * lh - o.y
                                    if (dx * dx + dy * dy < prise * prise * 4) i else -1
                                } ?: -1
                            },
                            onDragEnd = { actif = -1 }, onDragCancel = { actif = -1 },
                        ) { ch, delta ->
                            ch.consume()
                            if (actif >= 0) {
                                val c = coins.pts[actif]
                                val n = ((c.first + delta.x / lw).coerceIn(0f, 1f)) to ((c.second + delta.y / lh).coerceIn(0f, 1f))
                                coins = Coins(coins.pts.toMutableList().also { it[actif] = n })
                            }
                        }
                    }) {
                        val pts = coins.pts.map { Offset(it.first * size.width, it.second * size.height) }
                        val chemin = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                        // assombrit ce qui est hors de la feuille
                        drawPath(Path().apply {
                            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)); addPath(chemin)
                        }, Color.Black.copy(alpha = 0.45f))
                        drawPath(chemin, Color(0xFFFFC107), style = Stroke(width = 3.dp.toPx()))
                        pts.forEachIndexed { i, o ->
                            drawCircle(Color.White, rayon + 3.dp.toPx(), o)
                            drawCircle(if (i == actif) Orange else Color(0xFFFFC107), rayon, o)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("🔍 Trouver", Modifier.weight(1f), color = Carte2) { scope.launch { coins = vm.detecter(p) } }
            BigButton("⬜ Tout", Modifier.weight(1f), color = Carte2) { coins = Coins.TOUT }
        }
        Gap(8)
        BigButton("✅ Valider", color = Vert) { vm.recadrer(p, coins, fini) }
    }
}
