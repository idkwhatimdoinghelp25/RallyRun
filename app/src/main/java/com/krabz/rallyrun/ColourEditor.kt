package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.widget.*

object ColourCode {
    enum class Order { RGBA, ARGB }
    data class Parsed(val hex: String, val ignoredAlpha: Int?)
    fun parse(input: String, order: Order = Order.RGBA): Parsed? {
        val value=input.trim()
        val raw=when {
            value.startsWith("#") -> value.drop(1)
            value.startsWith("0x",true) -> value.drop(2)
            else -> value
        }
        if (!raw.matches(Regex("(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))) return null
        val rgb=if (raw.length==6 || order==Order.RGBA) raw.take(6) else raw.drop(2)
        val alpha=if (raw.length==6) null else (if (order==Order.RGBA) raw.takeLast(2) else raw.take(2)).toInt(16)
        return Parsed("#${rgb.uppercase(java.util.Locale.ROOT)}",alpha)
    }
    fun normalize(input: String, order: Order = Order.RGBA): String? = parse(input,order)?.hex
}

class ColourEditor(private val host: Activity, private val caption: String, initial: Int,
    private val onSave: (String) -> Unit) : Dialog(host, android.R.style.Theme_Material_NoActionBar) {
    private val look = Appearance(host)
    private var colour = initial
    private val sliders = mutableListOf<SeekBar>()
    private lateinit var hex: EditText
    private lateinit var swatch: TextView
    private lateinit var channels: TextView
    private var order=ColourCode.Order.RGBA
    private var writing=false
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float = 15f) = TextView(host).apply {
        text = value; textSize = size; setTextColor(look.text); typeface = look.font()
        setPadding(0, dp(8), 0, dp(8))
    }
    private fun update(fromSliders: Boolean = false) {
        writing=true
        if (!fromSliders) {
            listOf(Color.red(colour), Color.green(colour), Color.blue(colour)).forEachIndexed { index, value -> sliders[index].progress = value }
        }
        hex.setText(String.format(java.util.Locale.ROOT, "#%06X", colour and 0xffffff))
        writing=false
        previewHex()
    }
    private fun previewHex() {
        if (writing || !::hex.isInitialized) return
        val parsed=ColourCode.parse(hex.text.toString(),order)
        if (parsed==null) {
            channels.text="Enter 6 or 8 hex digits. Preview stays on the last valid colour; invalid text cannot be applied."
            return
        }
        colour=Color.parseColor(parsed.hex)
        hex.error=null
        swatch.setBackgroundColor(colour)
        listOf(Color.red(colour),Color.green(colour),Color.blue(colour)).forEachIndexed { i,v -> sliders[i].progress=v }
        channels.text="${parsed.hex}  ·  R ${Color.red(colour)}  G ${Color.green(colour)}  B ${Color.blue(colour)}"+
            (parsed.ignoredAlpha?.let { "\n${if (order==ColourCode.Order.RGBA) "Trailing" else "Leading"} alpha $it/255 is ignored. Dashboard colour is fully opaque." } ?: "\nFully opaque RGB colour.")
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
        content.addView(label("Drag the spectrum, adjust RGB, or paste hex. Eight digits default to RRGGBBAA (alpha at the end). Preview updates before saving.", 13f))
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
            isSingleLine = true; hint = "#RRGGBB or #RRGGBBAA"; setTextColor(look.text); setHintTextColor(look.muted)
            typeface = android.graphics.Typeface.MONOSPACE
            contentDescription = "Hex colour code"
        }
        content.addView(hex)
        content.addView(label("Eight-digit format · choose explicitly; six-digit RGB is unaffected",12f))
        content.addView(Spinner(host).apply {
            adapter=ArrayAdapter(host,android.R.layout.simple_spinner_dropdown_item,listOf("RRGGBBAA · alpha last (default)","AARRGGBB · Android alpha first"))
            onItemSelectedListener=object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    order=if (position==1) ColourCode.Order.ARGB else ColourCode.Order.RGBA;previewHex()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        },LinearLayout.LayoutParams(-1,dp(52)))
        hex.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { previewHex() }
        })
        val row = LinearLayout(host)
        fun action(title: String, callback: () -> Unit) = Button(host).apply {
            text = title; isAllCaps = false; setTextColor(look.accentText)
            backgroundTintList = android.content.res.ColorStateList.valueOf(look.accent)
            setOnClickListener { callback() }
        }
        row.addView(action("Cancel") { dismiss() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        row.addView(action("Apply colour") {
            val value = ColourCode.normalize(hex.text.toString(),order)
            if (value == null) hex.error = "Use 6 or 8 hex digits. Eight-digit order is selected above."
            else { onSave(value); dismiss() }
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        content.addView(row)
        content.addView(label("Alpha is discarded to keep controls opaque. Hex defines a flat base colour—not a glossy, metallic or colour-shifting paint material. Game-specific A/F suffix tricks aren't paint effects here; use 6 or 8 digits.", 12f))
        setContentView(ScrollView(host).apply { addView(content); isFillViewport = true })
        window?.setLayout(-1, -1); content.requestApplyInsets()
        update()
    }
}