package com.krabz.rallyrun

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

class Appearance(private val context: Context) {
    private val prefs get() = context.getSharedPreferences("rallyrun", Context.MODE_PRIVATE)
    val dark: Boolean get() = when (prefs.getString("appearance", "dark")) {
        "light" -> false
        "system" -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        else -> true
    }
    val skin get() = prefs.getString("skin", "solid") ?: "solid"
    val background get() = if (skin != "solid") Color.parseColor(prefs.getString("primary", "#101827") ?: "#101827")
        else Color.parseColor(if (dark) "#0e1218" else "#f6f8fc")
    val secondary get() = Color.parseColor(prefs.getString("secondary", "#263961") ?: "#263961")
    private val lightPanel get() = Color.red(background) * 0.299 + Color.green(background) * 0.587 + Color.blue(background) * 0.114 > 150
    private fun mix(colour: Int, amount: Double): Int {
        val target = if (lightPanel) 0 else 255
        return Color.rgb((Color.red(colour) * (1-amount) + target * amount).toInt(),
            (Color.green(colour) * (1-amount) + target * amount).toInt(),
            (Color.blue(colour) * (1-amount) + target * amount).toInt())
    }
    val surface get() = mix(background, 0.045)
    val button get() = mix(background, 0.10)
    val text get() = Color.parseColor(if (!lightPanel) "#eff4fa" else "#152133")
    val muted get() = Color.parseColor(if (!lightPanel) "#aab8c7" else "#526176")
    val border get() = mix(background, 0.21)
    val accent get() = Color.parseColor(prefs.getString("accent", "#c8ff4d") ?: "#c8ff4d")
    val route get() = Color.parseColor(prefs.getString("route_colour", "#784dff") ?: "#784dff")
    val accentInk get() = if (!lightPanel) accent else Color.rgb(
        (Color.red(accent) * 0.43).toInt(), (Color.green(accent) * 0.43).toInt(),
        (Color.blue(accent) * 0.43).toInt())
    val accentText get(): Int {
        val brightness = Color.red(accent) * 0.299 + Color.green(accent) * 0.587 + Color.blue(accent) * 0.114
        return if (brightness > 150) Color.rgb(14, 18, 24) else Color.WHITE
    }
    fun font(bold: Boolean = false): Typeface = Typeface.create(
        prefs.getString("font", "sans-serif"), if (bold) Typeface.BOLD else Typeface.NORMAL)

    fun backdrop(radius: Float = 0f): Drawable {
        val base = background
        val end = if (skin == "solid") background else secondary
        val wave = skin == "wave"
        val highlight = accent
        val edge = border
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun draw(canvas: Canvas) {
                val rect = RectF(bounds)
                val clip = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
                val save = canvas.save()
                canvas.clipPath(clip)
                paint.shader = LinearGradient(0f, 0f, rect.width(), rect.height(), base, end, Shader.TileMode.CLAMP)
                canvas.drawRect(rect, paint)
                paint.shader = null
                // Bounded, static geometry only: no timers, bitmaps or per-pixel textures.
                // Low-alpha decoration is behind content; these aren't paint-material simulations.
                fun tint(alpha: Int) = Color.argb(alpha,Color.red(highlight),Color.green(highlight),Color.blue(highlight))
                val w=rect.width();val h=rect.height()
                if (w>0f && h>0f) when (skin) {
                    "carbon" -> {
                        val step=(14f*context.resources.displayMetrics.density).coerceAtLeast(maxOf(w,h)/48f)
                        paint.strokeWidth=step*0.38f
                        // Crossing diagonal fibres with alternating light/dark strokes.
                        for (i in -48..48) {
                            val x=rect.left+i*step
                            paint.color=if (i%2==0) Color.argb(18,255,255,255) else Color.argb(24,0,0,0)
                            canvas.drawLine(x,rect.top,x+h,rect.bottom,paint)
                            paint.color=if (i%2==0) Color.argb(20,0,0,0) else Color.argb(9,255,255,255)
                            canvas.drawLine(x,rect.top,x-h,rect.bottom,paint)
                        }
                    }
                    "brushed" -> {
                        paint.strokeWidth=context.resources.displayMetrics.density*0.65f
                        for (i in 0..48) {
                            paint.color=if (i%3==0) Color.argb(12,255,255,255) else Color.argb(16,0,0,0)
                            val y=rect.top+h*i/48f
                            canvas.drawLine(rect.left,y,rect.right,y,paint)
                        }
                        paint.shader=LinearGradient(rect.left,rect.top,rect.right,rect.bottom,
                            intArrayOf(Color.TRANSPARENT,Color.TRANSPARENT,Color.argb(10,255,255,255),Color.TRANSPARENT,Color.TRANSPARENT),
                            floatArrayOf(0f,0.3f,0.48f,0.64f,1f),Shader.TileMode.CLAMP)
                        paint.color=Color.WHITE
                        canvas.drawRect(rect,paint);paint.shader=null
                    }
                    "grid" -> {
                        val step=(24f*context.resources.displayMetrics.density).coerceAtLeast(maxOf(w,h)/32f)
                        paint.strokeWidth=context.resources.displayMetrics.density*0.65f
                        for (i in 0..32) {
                            paint.color=tint(if (i%4==0) 18 else 8)
                            val x=rect.left+i*step;val y=rect.top+i*step
                            if (x<=rect.right) canvas.drawLine(x,rect.top,x,rect.bottom,paint)
                            if (y<=rect.bottom) canvas.drawLine(rect.left,y,rect.right,y,paint)
                        }
                    }
                    "prism" -> {
                        // Straight-edged facets, not another wave palette.
                        val facets=listOf(
                            floatArrayOf(0f,0f,0.68f,0f,0.26f,0.62f),
                            floatArrayOf(0.68f,0f,1f,0f,1f,0.76f),
                            floatArrayOf(0.26f,0.62f,1f,0.76f,0.56f,1f),
                            floatArrayOf(0f,0.34f,0.26f,0.62f,0f,1f))
                        facets.forEachIndexed { i,points ->
                            val facet=Path().apply {
                                moveTo(rect.left+w*points[0],rect.top+h*points[1])
                                lineTo(rect.left+w*points[2],rect.top+h*points[3])
                                lineTo(rect.left+w*points[4],rect.top+h*points[5]);close()
                            }
                            paint.color=tint(6+i*3);canvas.drawPath(facet,paint)
                        }
                    }
                }
                if (wave) {
                    for (i in 0..3) {
                        val y = rect.height() * (0.36f + i * 0.09f)
                        val path = Path().apply {
                            moveTo(0f, y)
                            cubicTo(rect.width()*0.32f, y-rect.height()*0.26f,
                                rect.width()*0.65f, y+rect.height()*0.34f, rect.width(), y-rect.height()*0.10f)
                            lineTo(rect.width(), y+rect.height()*0.12f)
                            cubicTo(rect.width()*0.64f, y+rect.height()*0.40f,
                                rect.width()*0.31f, y-rect.height()*0.18f, 0f, y+rect.height()*0.06f)
                            close()
                        }
                        paint.color = Color.argb(10+i*4, Color.red(highlight), Color.green(highlight), Color.blue(highlight))
                        canvas.drawPath(path, paint)
                    }
                }
                canvas.restoreToCount(save)
                paint.color = edge; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f
                canvas.drawRoundRect(RectF(rect.left+1,rect.top+1,rect.right-1,rect.bottom-1), radius, radius, paint)
                paint.style = Paint.Style.FILL
            }
            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
            @Deprecated("Deprecated Android API")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }
}