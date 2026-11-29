package com.jmdargere.scansmart.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Mode d'emploi integre : le PDF assets/manuel_fr.pdf est affiche directement dans l'appli
 * (pas besoin d'un lecteur PDF). Il est fabrique par store/manuel/make_manual.py.
 */
@Composable
fun Manual() {
    val ctx = LocalContext.current
    var pages by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var erreur by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val res = withContext(Dispatchers.IO) { runCatching { dessiner(ctx, "manuel_fr.pdf") }.getOrNull() }
        if (res == null) erreur = true else pages = res
    }
    LazyColumn(contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (erreur) item { Text("Mode d'emploi introuvable.", color = Gris, modifier = Modifier.padding(24.dp)) }
        if (!erreur && pages.isEmpty()) item { Text("Chargement…", color = Gris, modifier = Modifier.padding(24.dp)) }
        items(pages) { p ->
            Image(p, null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
        }
    }
}

/** Copie le PDF des assets dans le cache (PdfRenderer a besoin d'un vrai fichier) puis dessine chaque page. */
private fun dessiner(ctx: Context, asset: String): List<ImageBitmap> {
    val f = File(ctx.cacheDir, asset)
    ctx.assets.open(asset).use { input -> f.outputStream().use { input.copyTo(it) } }
    val largeur = ctx.resources.displayMetrics.widthPixels.coerceIn(720, 1440)
    val out = ArrayList<ImageBitmap>()
    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { r ->
            for (i in 0 until r.pageCount) {
                r.openPage(i).use { page ->
                    val h = largeur * page.height / page.width
                    val bmp = Bitmap.createBitmap(largeur, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(AColor.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out += bmp.asImageBitmap()
                }
            }
        }
    }
    return out
}
