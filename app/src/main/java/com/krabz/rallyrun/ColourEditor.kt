package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.*

object ColourCode {
    fun normalize(input: String): String? {
        val raw = input.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        val rgb = if (raw.length == 8 && raw.take(2).equals("ff", true)) raw.drop(2) else raw
        return if (rgb.matches(Regex("[0-9a-fA-F]{6}"))) "#${rgb.uppercase(java.util.Locale.ROOT)}" else null
    }
}

class ColourEditor(private val host: Activity, private val caption: String, initial: Int,
    private val onSave: (String) -> Unit) : Dialog(host, android.R.style.Theme_Material_NoActionBar) {
    private val look = Appearance(host)
    private var colour = initial
    private val sliders = mutableListOf<SeekBar>()
    private lateinit var hex: EditText
    private lateinit var swatch: TextView
    private lateinit var channels: TextView
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float = 15f) = TextView(host).apply {
        text = value; textSize = size; setTextColor(look.text); typeface = look.font()
        setPadding(0, dp(8), 0, dp(8))
    }
    private fun update(fromSliders: Boolean = false) {
        if (!fromSliders) {
            listOf(Color.red(colour), Color.green(colour), Color.blue(colour)).forEachIndexed { index, value -> sliders[index].progress = value }
        }
        hex.setText(String.format(java.util.Locale.ROOT, "#%06X", colour and 0xffffff))
        swatch.setBackgroundColor(colour)
        channels.text = "R ${Color.red(colour)}    G ${Color.green(colour)}    B ${Color.blue(colour)}"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(20), dp(22), dp(28)); setBackgroundColor(look.background)
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(dp(22), insets.systemWindowInsetTop + dp(20), dp(22), insets.systemWindowInsetBottom + dp(28)); insets
            }
        }
        content.addView(label(caption, 25f))
        content.addView(label("Drag the spectrum, adjust RGB, or enter an exact hex colour.", 13f))
        swatch = label("", 20f)
        content.addView(swatch, LinearLayout.LayoutParams(-1, dp(46)))
        content.addView(object : View(host) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(canvas: Canvas) {
                val palette = intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)
                paint.shader = LinearGradient(0f, 0f, width.toFloat(), 0f, palette, null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                paint.shader = null
            }
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE || event.action == MotionEvent.ACTION_UP) {
                    parent.requestDisallowInterceptTouchEvent(true)
                    colour = Color.HSVToColor(floatArrayOf((event.x / width).coerceIn(0f,1f)*360f, 1f, (1-event.y/height).coerceIn(0f,1f)))
                    update()
                    if (event.action == MotionEvent.ACTION_UP) performClick()
                    return true
                }
                return super.onTouchEvent(event)
            }
            override fun performClick(): Boolean { super.performClick(); return true }
        }.apply { contentDescription = "Colour spectrum. RGB sliders below provide an alternative." }, LinearLayout.LayoutParams(-1, dp(150)).apply { topMargin = dp(12) })
        channels = label("")
        content.addView(channels)
        for (channel in listOf("Red", "Green", "Blue")) {
            val slider = SeekBar(host).apply { max = 255; contentDescription = channel }
            sliders.add(slider)
            content.addView(slider, LinearLayout.LayoutParams(-1, dp(42)))
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        colour = Color.rgb(sliders[0].progress, sliders[1].progress, sliders[2].progress); update(true)
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        hex = EditText(host).apply {
            isSingleLine = true; hint = "#RRGGBB"; setTextColor(look.text); setHintTextColor(look.muted)
            typeface = android.graphics.Typeface.MONOSPACE
            contentDescription = "Hex colour code"
        }
        content.addView(hex)
        val row = LinearLayout(host)
        fun action(title: String, callback: () -> Unit) = Button(host).apply {
            text = title; isAllCaps = false; setTextColor(look.accentText)
            backgroundTintList = android.content.res.ColorStateList.valueOf(look.accent)
            setOnClickListener { callback() }
        }
        row.addView(action("Cancel") { dismiss() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        row.addView(action("Apply colour") {
            val value = ColourCode.normalize(hex.text.toString())
            if (value == null) hex.error = "Use #RRGGBB or opaque #FFRRGGBB"
            else { onSave(value); dismiss() }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        content.addView(row)
        content.addView(label("Opaque colours keep map controls visible. Pick readable combinations.", 12f))
        setContentView(ScrollView(host).apply { addView(content); isFillViewport = true })
        window?.setLayout(-1, -1); content.requestApplyInsets()
        update()
    }
}