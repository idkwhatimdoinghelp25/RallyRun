package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.*

/** Edits only the caller's unsaved draft after an explicit, field-by-field review. */
class GarageVinDialog(private val host: Activity, private val current: Map<String,String>,
    private val onApply: (Map<String,String>) -> Unit
) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val look get()=Appearance(host)
    private var vin=current["vin"].orEmpty()
    private var modelPlate=""
    private fun dp(n: Int)=(host.resources.displayMetrics.density*n).toInt()
    private fun text(value: String, size: Float=15f)=TextView(host).apply {
        text=value;textSize=size;setTextColor(look.text);setPadding(0,dp(6),0,dp(6))
    }
    private fun button(value: String, key: String, action: () -> Unit)=Button(host).apply {
        text=value;tag=key;isAllCaps=false;setSingleLine(false)
        setTextColor(look.accentText);backgroundTintList=android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { action() }
    }
    private fun page(title: String): LinearLayout {
        val body=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(8),dp(16),dp(16)) }
        body.addView(text(title,24f))
        val scroll=ScrollView(host).apply { isFillViewport=true;tag="vin_scroll";background=look.backdrop();addView(body) }
        scroll.setOnApplyWindowInsetsListener { view,i ->
            @Suppress("DEPRECATION")
            view.setPadding(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom);i
        }
        setContentView(scroll);window?.setLayout(-1,-1);scroll.requestApplyInsets()
        return body
    }
    private fun entry(body: LinearLayout, label: String, value: String, key: String)=EditText(host).apply {
        body.addView(text(label,13f));tag=key;setText(value);setTextColor(look.text);setHintTextColor(look.muted)
        isSingleLine=true;filters=arrayOf(InputFilter.LengthFilter(80))
        inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        if(Build.VERSION.SDK_INT>=26) importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
        body.addView(this,LinearLayout.LayoutParams(-1,-2))
    }
    override fun onCreate(state: Bundle?) { super.onCreate(state);input() }
    override fun onStart() { super.onStart();window?.setLayout(-1,-1)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    private fun input() {
        val body=page("Decode VIN · offline")
        body.addView(text("Verified lookup: Holden VT/VX and domestic VY sedans/wagons only. Early body plates, VN–VS, VU, VZ, VE, VF and ZB are not supported yet. No internet lookup or AI guessing."))
        val v=entry(body,"VIN · 17 characters",vin,"vin_input")
        val p=entry(body,"Optional build-plate MODEL · e.g. VX8VK69-714",modelPlate,"vin_plate")
        body.addView(text("The MODEL entry checks the family against the VIN. Pack suffixes do not currently resolve K-family trim. Leave it blank if unavailable."))
        body.addView(text("Decode stays on this phone. Applying fills only this car editor; Save car is still required. Garage VIN/details can be included if you later explicitly share/update this car through Ring."))
        body.addView(button("Decode and review","vin_decode") {
            vin=v.text.toString();modelPlate=p.text.toString()
            (host.getSystemService(Activity.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(v.windowToken,0)
            review(HoldenVin.decode(vin,modelPlate))
        })
        body.addView(button("Cancel · keep editor unchanged","vin_cancel") { dismiss() })
    }
    private fun review(reading: VinReading) {
        val body=page("Review decoded details")
        body.addView(text(reading.era,19f))
        body.addView(text((reading.facts+reading.notes).joinToString("\n\n")).apply { tag="vin_review_notes" })
        val selected=VinAutofill.defaultKeys(current,reading).toMutableSet()
        if(reading.suggestions.isNotEmpty()) {
            body.addView(text("Choose each field to apply. Existing entries are UNCHECKED by default; checking one explicitly replaces that field in the draft. Nothing is saved or shared here."))
            for(s in reading.suggestions) {
                val existing=current[s.key].orEmpty()
                body.addView(CheckBox(host).apply {
                    tag="vin_choose_${s.key}";setTextColor(look.text)
                    text="${GarageFields.labels.getValue(s.key)} → ${s.value}\n${s.evidence}"+
                        if(existing.isNotBlank()) "\nExisting: $existing (kept unless checked)" else "\nCurrently blank"
                    isChecked=s.key in selected
                    setOnCheckedChangeListener { _,checked -> if(checked) selected.add(s.key) else selected.remove(s.key) }
                },LinearLayout.LayoutParams(-1,-2))
            }
            body.addView(button("Apply selected to editor · not saved","vin_apply") {
                onApply(VinAutofill.apply(current,reading,selected.toSet()));dismiss()
            })
        }
        body.addView(button("Back · edit inputs","vin_back") { input() })
        body.addView(button("Cancel · keep editor unchanged","vin_cancel") { dismiss() })
    }
}