package com.jmdargere.scansmart.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer

import android.content.Context
import android.content.Intent
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jmdargere.scansmart.Busy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
/** Carte arrondie standard. */
@Composable
fun BoxCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().padding(vertical = 6.dp)
    Card(
        modifier = if (onClick != null) m.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick) else m,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Carte),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) { Column(Modifier.padding(16.dp), content = content) }
}
/** Grande tuile de couleur : icone dans un rond blanc, titre, nombre et taille. */
@Composable
fun CatTile(emoji: String, title: String, sub: String, value: String, badge: String, color: Color,
            modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.height(150.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = color),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Text(emoji, fontSize = 22.sp)
                }
                Spacer(Modifier.weight(1f))
                if (badge.isNotEmpty()) Text(badge, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color(0x33FFFFFF), RoundedCornerShape(8.dp)).padding(6.dp, 2.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 2, lineHeight = 18.sp)
            Text(if (value.isEmpty()) sub else "${sub} · ${value}", color = Color(0xE6FFFFFF), fontSize = 12.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
    }
}
/** Gros bouton pleine largeur. */
@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, color: Color = Violet, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().height(58.dp),
        shape = RoundedCornerShape(16.dp),
        // fond clair (gris pale) : texte fonce, sinon le texte blanc est illisible
        colors = ButtonDefaults.buttonColors(containerColor = color,
            contentColor = if (color.luminance() > 0.6f) Texte else Color.White),
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

/** Ligne : pastille emoji + titre/sous-titre + valeur a droite. */
@Composable
fun InfoRow(emoji: String, title: String, sub: String, value: String = "", onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Carte2), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 22.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = Gris, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value.isNotEmpty()) Text(value, fontWeight = FontWeight.ExtraBold, color = Violet2, fontSize = 16.sp)
        if (onClick != null) Text("  ›", color = Gris, fontSize = 22.sp)
    }
}
/** "1 min 05 s" */
private fun duree(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s < 60) "${s} s" else "${s / 60} min ${"%02d".format(s % 60)} s"
}

/**
 * Fenetre de travail (bloquante), comme dans Mail Simple et Photo Simple :
 * le sablier, la barre, le pourcentage, le temps passe et le temps restant.
 */
@Composable
fun BusyDialog(b: Busy) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    // 2.3 : temps restant « intelligent ». Il suit la vitesse RECENTE (les etapes n'avancent pas toutes au meme
    // rythme), il continue de baisser entre deux mises a jour, il est lisse (pas de sauts) et arrondi.
    val mesures = remember(b.start) { ArrayDeque<Pair<Long, Int>>() }
    var lisse by remember(b.start) { mutableStateOf(-1.0) }
    // 2.3.1 : avancement AFFICHE, qui continue de glisser doucement entre deux nouvelles du moteur (jamais d'arret net,
    // jamais plus de 3 % d'avance sur le vrai chiffre, jamais en arriere sauf si une nouvelle etape repart de zero)
    var vitesse by remember(b.start) { mutableStateOf(0.0) }      // % par ms
    var glisse by remember(b.start) { mutableStateOf(b.pct.toFloat()) }
    LaunchedEffect(b.pct) {
        val t = System.currentTimeMillis()
        if (mesures.isNotEmpty() && b.pct < mesures.last().second) { mesures.clear(); lisse = -1.0; glisse = b.pct.toFloat() }
        mesures.addLast(t to b.pct)
        while (mesures.size > 2 && t - mesures.first().first > 30_000) mesures.removeFirst()
        if (glisse < b.pct) glisse = b.pct.toFloat()
    }
    LaunchedEffect(b.start) {
        var tick = System.currentTimeMillis()
        while (true) {
            kotlinx.coroutines.delay(100)
            val t = System.currentTimeMillis()
            val dt = t - tick; tick = t
            now = t
            val passeMs = now - b.start
            val (tDer, pDer) = mesures.lastOrNull() ?: continue
            if (pDer in 1..99) {
                val global = pDer / passeMs.toDouble().coerceAtLeast(1.0)
                val (t0, p0) = mesures.first()
                val recent = if (tDer - t0 >= 3000 && pDer > p0) (pDer - p0) / (tDer - t0).toDouble() else global
                vitesse = 0.65 * recent + 0.35 * global
                // le pourcentage affiche avance au rythme estime, en ralentissant pres de la limite (+3 %)
                val limite = (pDer + 3f).coerceAtMost(99f)
                val pas = (vitesse * dt).toFloat() * ((limite - glisse) / 3f).coerceIn(0f, 1f)
                glisse = (glisse + pas).coerceAtMost(limite)
            } else glisse = pDer.toFloat()
            if (passeMs < 4000 || pDer < 2 || pDer >= 100) { lisse = -1.0; continue }
            val brut = ((100 - pDer) / vitesse - (now - tDer)).coerceAtLeast(5_000.0)
            // le temps restant descend seconde par seconde, et se recale tout doucement sur l'estimation
            lisse = if (lisse < 0) brut else ((lisse - dt).coerceAtLeast(0.0) * 0.97 + brut * 0.03)
        }
    }
    val passe = now - b.start
    // lisible : a la seconde sous 2 min (il descend en continu), a la minute au-dela
    val reste = if (lisse < 0) -1L else lisse.toLong().let { r ->
        if (r < 120_000) (r / 1000) * 1000 else ((r + 30_000) / 60_000) * 60_000
    }
    val affiche by androidx.compose.animation.core.animateFloatAsState(
        glisse.coerceIn(0f, 100f) / 100f,
        androidx.compose.animation.core.tween(400, easing = androidx.compose.animation.core.LinearEasing), label = "avance")
    // l'ecran reste allume pendant le travail (le telephone ne se met pas en veille)
    val vue = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        vue.keepScreenOn = true
        onDispose { vue.keepScreenOn = false }
    }

    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Carte)) {
            Column(Modifier.padding(22.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(b.title, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, color = Bleu, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Sablier(affiche)
                Spacer(Modifier.height(10.dp))
                Text("${(affiche * 100).toInt()} %", fontWeight = FontWeight.Black, fontSize = 34.sp, color = sableCouleur(affiche))
                Text(b.step.ifEmpty { "Préparation…" }, color = Gris, fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { affiche },
                    modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(99.dp)),
                    color = sableCouleur(affiche), trackColor = Carte2,
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f)) {
                        Text("Temps passé", color = Gris, fontSize = 12.sp)
                        Text(duree(passe), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Texte)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("Temps restant", color = Gris, fontSize = 12.sp)
                        Text(if (reste >= 0) "≈ ${duree(reste)}" else "calcul…", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Texte)
                    }
                }
            }
        }
    }
}

/**
 * Sablier repris de Nettoyage Pro : verre avec reflets, socles en bois, sable qui change de couleur avec
 * l'avancement (rouge → orange → jaune → vert), filet de sable qui coule, petit balancement a la fin.
 * Dessine dans un repere de 150 x 220 (comme le dessin d'origine), mis a l'echelle.
 */
@Composable
fun Sablier(progress: Float, largeur: androidx.compose.ui.unit.Dp = 96.dp) {
    val p = progress.coerceIn(0f, 1f)
    val anim = androidx.compose.animation.core.rememberInfiniteTransition(label = "sablier")
    val flot by anim.animateFloat(
        initialValue = 0f, targetValue = 7f, label = "flot",
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(350, easing = androidx.compose.animation.core.LinearEasing)),
    )
    // petit balancement quand c'est fini
    val balance = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(p >= 1f) {
        if (p >= 1f) repeat(2) {
            balance.animateTo(-8f, androidx.compose.animation.core.tween(300))
            balance.animateTo(8f, androidx.compose.animation.core.tween(400))
            balance.animateTo(0f, androidx.compose.animation.core.tween(300))
        }
    }
    val couleur = sableCouleur(p)
    androidx.compose.foundation.Canvas(
        Modifier.size(width = largeur, height = largeur * (220f / 150f))
            .graphicsLayer { rotationZ = balance.value }
    ) {
        val k = size.width / 150f
        fun X(v: Float) = v * k
        fun path(bloc: androidx.compose.ui.graphics.Path.() -> Unit) = androidx.compose.ui.graphics.Path().apply(bloc)
        val haut = path { // ampoule du haut
            moveTo(X(30f), X(28f)); lineTo(X(120f), X(28f))
            cubicTo(X(120f), X(70f), X(88f), X(92f), X(80f), X(110f)); lineTo(X(70f), X(110f))
            cubicTo(X(62f), X(92f), X(30f), X(70f), X(30f), X(28f)); close()
        }
        val bas = path { // ampoule du bas
            moveTo(X(70f), X(110f)); lineTo(X(80f), X(110f))
            cubicTo(X(88f), X(128f), X(120f), X(150f), X(120f), X(192f)); lineTo(X(30f), X(192f))
            cubicTo(X(30f), X(150f), X(62f), X(128f), X(70f), X(110f)); close()
        }
        val bois = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFA1672F), Color(0xFF7B4A1D), Color(0xFF4E2C0E)))
        val reflet = androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(Color.White.copy(alpha = .45f), Color.Transparent), center = Offset(X(55f), X(60f)), radius = X(120f))

        // ombre au sol
        drawOval(Color.Black.copy(alpha = .22f), topLeft = Offset(X(13f), X(205f)), size = androidx.compose.ui.geometry.Size(X(124f), X(14f)))
        // socle du bas
        drawRoundRect(bois, topLeft = Offset(X(16f), X(196f)), size = androidx.compose.ui.geometry.Size(X(118f), X(16f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(X(6f)))

        // sable du haut : il descend
        val h = 82f * (1f - p)
        if (h > 0.5f) clipPath(haut) {
            drawRect(couleur, topLeft = Offset(X(20f), X(110f - h)), size = androidx.compose.ui.geometry.Size(X(110f), X(h)))
            drawRect(reflet, topLeft = Offset(X(20f), X(110f - h)), size = androidx.compose.ui.geometry.Size(X(110f), X(h)))
        }
        // sable du bas : un petit tas qui monte
        if (p > 0.005f) clipPath(bas) {
            val tas = path {
                moveTo(X(20f), X(192f)); lineTo(X(130f), X(192f)); lineTo(X(130f), X(192f - 58f * p))
                quadraticTo(X(100f), X(192f - 58f * p), X(75f), X(192f - 70f * p - 6f))
                quadraticTo(X(50f), X(192f - 58f * p), X(20f), X(192f - 58f * p)); close()
            }
            drawPath(tas, couleur)
            drawPath(tas, reflet)
        }
        // filet de sable qui coule (pointilles qui defilent)
        if (p > 0f && p < 1f) drawLine(couleur, Offset(X(75f), X(108f)), Offset(X(75f), X(192f - 70f * p - 6f)), strokeWidth = X(2.6f),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(X(3f), X(4f)), -X(flot)))

        // le verre (par-dessus) et ses reflets
        val verre = androidx.compose.ui.graphics.Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = .75f), Color(0x40CFE9F5), Color(0x2E9FD0E8), Color.White.copy(alpha = .6f)))
        drawPath(haut, verre); drawPath(bas, verre)
        val trait = androidx.compose.ui.graphics.drawscope.Stroke(width = X(2.5f))
        drawPath(haut, Color(0xFF8FB9CC), style = trait); drawPath(bas, Color(0xFF8FB9CC), style = trait)
        val rond = androidx.compose.ui.graphics.drawscope.Stroke(width = X(5f), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawPath(path { moveTo(X(40f), X(36f)); cubicTo(X(42f), X(66f), X(60f), X(84f), X(66f), X(104f)) }, Color.White.copy(alpha = .75f), style = rond)
        drawPath(path { moveTo(X(40f), X(184f)); cubicTo(X(42f), X(160f), X(52f), X(148f), X(58f), X(138f)) }, Color.White.copy(alpha = .45f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = X(4f), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        // socle du haut
        drawRoundRect(bois, topLeft = Offset(X(18f), X(14f)), size = androidx.compose.ui.geometry.Size(X(114f), X(16f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(X(6f)))
        drawRoundRect(Color.White.copy(alpha = .25f), topLeft = Offset(X(18f), X(14f)), size = androidx.compose.ui.geometry.Size(X(114f), X(4f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(X(2f)))
        drawRoundRect(Color.White.copy(alpha = .25f), topLeft = Offset(X(16f), X(196f)), size = androidx.compose.ui.geometry.Size(X(118f), X(4f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(X(2f)))
    }
}

/** Couleur du sable selon l'avancement : rouge, orange, jaune, puis vert a la fin (comme Nettoyage Pro). */
fun sableCouleur(p: Float): Color {
    val etapes = listOf(0f to Color(0xFFE53935), 0.45f to Color(0xFFFB8C00), 0.75f to Color(0xFFFDD835), 1f to Color(0xFF43A047))
    for (i in 1 until etapes.size) if (p <= etapes[i].first) {
        val (a, ca) = etapes[i - 1]; val (b, cb) = etapes[i]
        return androidx.compose.ui.graphics.lerp(ca, cb, ((p - a) / (b - a)).coerceIn(0f, 1f))
    }
    return Color(0xFF43A047)
}

/** Grand bandeau vert « TERMINÉ » (comme Photo Simple). */
@Composable
fun DoneDialog(title: String, onClose: () -> Unit) {
    LaunchedEffect(title) { kotlinx.coroutines.delay(3000); onClose() }
    Dialog(onDismissRequest = onClose) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Vert),
            modifier = Modifier.clickable(onClick = onClose)) {
            Column(Modifier.padding(26.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("✅", fontSize = 56.sp)
                Text("TERMINÉ", fontWeight = FontWeight.Black, fontSize = 32.sp, color = Color.White)
                Text(title, color = Color(0xE6FFFFFF), fontSize = 15.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Demande de confirmation. */
data class Confirm(val title: String, val text: String, val ok: String, val danger: Boolean = true, val action: () -> Unit)

@Composable
fun ConfirmDialog(c: Confirm, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Carte,
        title = { Text(c.title, fontWeight = FontWeight.Bold) },
        text = { Text(c.text, color = Gris) },
        confirmButton = {
            Button(onClick = { onClose(); c.action() },
                colors = ButtonDefaults.buttonColors(containerColor = if (c.danger) Rouge else Violet)) { Text(c.ok) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler", color = Gris) } },
    )
}
@Composable
fun SectionTitle(t: String) {
    Text(t, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Gris, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp, start = 4.dp))
}

@Composable
fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun RowGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

val Centered = Arrangement.Center
