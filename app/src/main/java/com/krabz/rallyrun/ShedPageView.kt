package com.krabz.rallyrun

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.min

/** Static PDF raster only: embedded scripts, URLs, launch actions and forms are never executed. */
class ShedPageView(context: Context): View(context) {
    private var bitmap: Bitmap?=null
    private val transform=Matrix()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var base=1f
    private var zoom=1f
    private var x=0f;private var y=0f
    private val scale=ScaleGestureDetector(context,object: ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            magnify(detector.scaleFactor,detector.focusX,detector.focusY);return true
        }
    })
    init { setBackgroundColor(Color.DKGRAY);contentDescription="Factory PDF page. Pinch to zoom and drag to pan; zoom buttons are also available." }
    fun replace(image: Bitmap) { val old=bitmap;bitmap=image;fit();old?.recycle() }
    fun fit() {
        val image=bitmap ?: return
        if(width==0 || height==0) return
        base=min(width.toFloat()/image.width,height.toFloat()/image.height);zoom=1f
        transform.reset();transform.postScale(base,base)
        transform.postTranslate((width-image.width*base)/2f,(height-image.height*base)/2f);invalidate()
    }
    fun magnify(factor: Float,cx: Float=width/2f,cy: Float=height/2f) {
        val target=(zoom*factor).coerceIn(1f,7f);transform.postScale(target/zoom,target/zoom,cx,cy);zoom=target;invalidate()
    }
    override fun onSizeChanged(w: Int,h: Int,oldw: Int,oldh: Int) { fit() }
    override fun onDraw(canvas: Canvas) { super.onDraw(canvas);bitmap?.let { canvas.drawBitmap(it,transform,paint) } }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scale.onTouchEvent(event)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x=event.x;y=event.y;parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> {
                if(!scale.isInProgress && event.pointerCount==1) { transform.postTranslate(event.x-x,event.y-y);invalidate() }
                x=event.x;y=event.y
            }
            MotionEvent.ACTION_UP -> { performClick();parent?.requestDisallowInterceptTouchEvent(false) }
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick();return true }
    fun release() { bitmap?.recycle();bitmap=null;invalidate() }
}