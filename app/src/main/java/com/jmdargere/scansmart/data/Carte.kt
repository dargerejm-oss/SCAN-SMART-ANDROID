package com.jmdargere.scansmart.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF

/**
 * 1.2 : carte d'identite, carte Vitale, permis... Le recto et le verso places l'un au-dessus de l'autre
 * sur une seule page A4, a la taille reelle d'une carte (85,6 × 54 mm), comme le demandent les administrations.
 */
object Carte {
    /** Page A4 a 200 points par pouce. */
    private const val PPP = 200f
    private fun px(mm: Float) = mm / 25.4f * PPP

    fun page(recto: Bitmap, verso: Bitmap): Bitmap {
        val w = px(210f).toInt(); val h = px(297f).toInt()
        val page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(page)
        c.drawColor(Color.WHITE)
        val cw = px(85.6f); val ch = px(54f)
        val x = (w - cw) / 2
        val y1 = px(40f)
        val y2 = y1 + ch + px(25f)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for ((b, y) in listOf(recto to y1, verso to y2)) {
            // une carte prise en hauteur est remise a l'horizontale
            val m = Matrix()
            val couchee = b.height > b.width
            val bw = if (couchee) b.height else b.width
            val bh = if (couchee) b.width else b.height
            if (couchee) { m.postRotate(-90f); m.postTranslate(0f, b.width.toFloat()) }
            val k = minOf(cw / bw, ch / bh)
            m.postScale(k, k)
            m.postTranslate(x + (cw - bw * k) / 2, y + (ch - bh * k) / 2)
            c.drawBitmap(b, m, p)
        }
        // un leger cadre gris autour de chaque face, comme une photocopie
        val trait = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.rgb(200, 200, 200) }
        c.drawRect(RectF(x, y1, x + cw, y1 + ch), trait)
        c.drawRect(RectF(x, y2, x + cw, y2 + ch), trait)
        return page
    }
}
