package com.jmdargere.scansmart.ui

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jmdargere.scansmart.AppViewModel
import com.jmdargere.scansmart.data.Images
import com.jmdargere.scansmart.data.Page
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 1.2 : signer une page du doigt. 1) dessiner sa signature (gardee pour la prochaine fois),
 * 2) la placer sur la page en la faisant glisser, et choisir sa taille.
 */
@Composable
fun SignatureDialog(vm: AppViewModel, p: Page, fermer: () -> Unit) {
    var dessiner by remember { mutableStateOf(!vm.aUneSignature) }
    Dialog(onDismissRequest = fermer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Fond).padding(16.dp, 16.dp, 16.dp, 34.dp)) {
            Text("✍️ Signer la page", fontWeight = FontWeight.Black, fontSize = 22.sp, color = Texte)
            Gap(6)
            if (dessiner) Dessin(vm, annuler = if (vm.aUneSignature) ({ dessiner = false }) else fermer) { dessiner = false }
            else Placement(vm, p, refaire = { dessiner = true }, fermer = fermer)
        }
    }
}

@Composable
private fun Dessin(vm: AppViewModel, annuler: () -> Unit, fini: () -> Unit) {
    val traits = remember { mutableStateListOf<List<Offset>>() }
    var enCours by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var taille by remember { mutableStateOf(IntSize.Zero) }
    Text("Signe avec le doigt dans le cadre blanc, comme sur un papier.", color = Gris, fontSize = 15.sp)
    Gap(10)
    Box(Modifier.fillMaxWidth().aspectRatio(2f).background(Color.White, RoundedCornerShape(16.dp))
        .border(2.dp, Carte2, RoundedCornerShape(16.dp))
        .onSizeChanged { taille = it }
        .pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { enCours = listOf(it) },
                onDragEnd = { if (enCours.size > 1) traits.add(enCours); enCours = emptyList() },
            ) { change, _ -> change.consume(); enCours = enCours + change.position }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            for (t in traits + listOf(enCours)) {
                if (t.size < 2) continue
                val path = Path().apply { moveTo(t[0].x, t[0].y); t.drop(1).forEach { lineTo(it.x, it.y) } }
                drawPath(path, Color(0xFF14213D), style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (traits.isEmpty() && enCours.isEmpty())
            Text("Ta signature ici", color = Gris.copy(alpha = 0.5f), fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
    }
    Gap(12)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BigButton("🧽 Effacer", Modifier.weight(1f), color = Carte2) { traits.clear() }
        BigButton("Annuler", Modifier.weight(1f), color = Carte2, onClick = annuler)
    }
    Gap(10)
    val epaisseur = with(LocalDensity.current) { 6.dp.toPx() }
    BigButton("✓ Garder ma signature", color = Vert, enabled = traits.isNotEmpty()) {
        val b = image(traits, taille, epaisseur) ?: return@BigButton
        vm.garderSignature(b); b.recycle(); fini()
    }
    Gap(6)
    Text("Elle reste seulement sur ton téléphone, pour la prochaine fois.", color = Gris, fontSize = 13.sp,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** La signature dessinee, recadree au plus juste, sur fond transparent. */
private fun image(traits: List<List<Offset>>, taille: IntSize, epaisseur: Float): Bitmap? {
    val pts = traits.flatten()
    if (pts.isEmpty() || taille.width == 0) return null
    val marge = epaisseur * 2
    val x0 = (pts.minOf { it.x } - marge).coerceAtLeast(0f); val y0 = (pts.minOf { it.y } - marge).coerceAtLeast(0f)
    val x1 = (pts.maxOf { it.x } + marge).coerceAtMost(taille.width.toFloat()); val y1 = (pts.maxOf { it.y } + marge).coerceAtMost(taille.height.toFloat())
    val k = 2f // un peu plus fin que l'ecran, pour une signature nette sur la page
    val b = Bitmap.createBitmap(((x1 - x0) * k).roundToInt().coerceAtLeast(1), ((y1 - y0) * k).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(20, 33, 61); style = Paint.Style.STROKE; strokeWidth = epaisseur * k
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    for (t in traits) {
        val path = android.graphics.Path()
        path.moveTo((t[0].x - x0) * k, (t[0].y - y0) * k)
        t.drop(1).forEach { path.lineTo((it.x - x0) * k, (it.y - y0) * k) }
        c.drawPath(path, paint)
    }
    return b
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Placement(vm: AppViewModel, p: Page, refaire: () -> Unit, fermer: () -> Unit) {
    val page by produceState<ImageBitmap?>(null, p.id, p.version) {
        value = withContext(Dispatchers.IO) { runCatching { Images.lire(vm.fichierPage(p), 1400).asImageBitmap() }.getOrNull() }
    }
    val sig by produceState<ImageBitmap?>(null, vm.aUneSignature) {
        value = withContext(Dispatchers.IO) { vm.signature()?.asImageBitmap() }
    }
    // position (coin haut gauche) et largeur de la signature, en fractions de la page
    var x by remember { mutableFloatStateOf(0.55f) }
    var y by remember { mutableFloatStateOf(0.80f) }
    var l by remember { mutableFloatStateOf(0.30f) }
    Text("Fais glisser la signature à sa place, puis choisis sa taille.", color = Gris, fontSize = 15.sp)
    Gap(8)
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val pg = page; val s = sig
        if (pg != null && s != null) {
            // la page affichee en entier dans la place disponible
            val ratio = pg.width.toFloat() / pg.height
            val wDispo = constraints.maxWidth.toFloat(); val hDispo = constraints.maxHeight.toFloat()
            val w = if (wDispo / hDispo > ratio) hDispo * ratio else wDispo
            val h = w / ratio
            val d = LocalDensity.current
            Box(Modifier.size(with(d) { w.toDp() }, with(d) { h.toDp() }).border(1.dp, Carte2)) {
                Image(pg, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                val sw = l * w
                val sh = sw * s.height / s.width
                Image(s, null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier.offset { IntOffset((x * w).roundToInt(), (y * h).roundToInt()) }
                        .size(with(d) { sw.toDp() }, with(d) { sh.toDp() })
                        .border(1.dp, Violet.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .pointerInput(w, h) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                x = (x + drag.x / w).coerceIn(0f, 1f - l)
                                y = (y + drag.y / h).coerceIn(0f, (1f - sh / h).coerceAtLeast(0f))
                            }
                        })
            }
        } else Text("Chargement…", color = Gris)
    }
    Gap(8)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Petite", color = Gris, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Slider(l, { l = it; x = x.coerceAtMost(1f - it) }, valueRange = 0.12f..0.6f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = SliderDefaults.colors(thumbColor = Violet, activeTrackColor = Violet, inactiveTrackColor = Carte2))
        Text("Grande", color = Gris, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
    BigButton("✓ Poser la signature", color = Vert, enabled = page != null && sig != null) { vm.signer(p, x, y, l); fermer() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = refaire) { Text("✍️ Refaire ma signature", color = Violet, fontWeight = FontWeight.Bold) }
        TextButton(onClick = fermer) { Text("Annuler", color = Gris) }
    }
}
