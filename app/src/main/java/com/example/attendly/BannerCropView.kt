package com.example.attendly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.max
import kotlin.math.roundToInt

class BannerCropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var sourceBitmap: Bitmap? = null
    private var aspectRatio: Float = 2f

    private val cropRect = RectF()
    private val imageMatrix = Matrix()
    private val matrixValues = FloatArray(9)

    private var minScale = 1f
    private var maxScale = 4f

    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false

    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val overlayPaint = Paint().apply {
        color = Color.parseColor("#B3000000")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val bmp = sourceBitmap ?: return false
                imageMatrix.getValues(matrixValues)
                val currentScale = matrixValues[Matrix.MSCALE_X]
                val desiredScale = (currentScale * detector.scaleFactor).coerceIn(minScale, maxScale)
                val factor = desiredScale / currentScale

                imageMatrix.postScale(factor, factor, detector.focusX, detector.focusY)
                constrainMatrix(bmp)
                invalidate()
                return true
            }
        }
    )

    fun setImage(bitmap: Bitmap, targetAspectRatio: Float) {
        sourceBitmap = bitmap
        aspectRatio = targetAspectRatio.coerceIn(0.5f, 4f)
        if (width > 0 && height > 0) {
            setupCropRectAndMatrix()
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            setupCropRectAndMatrix()
        }
    }

    private fun setupCropRectAndMatrix() {
        val padding = 16f * resources.displayMetrics.density
        val availW = (width - padding * 2).coerceAtLeast(1f)
        val availH = (height - padding * 2).coerceAtLeast(1f)

        var cropW = availW
        var cropH = cropW / aspectRatio
        if (cropH > availH) {
            cropH = availH
            cropW = cropH * aspectRatio
        }

        val left = (width - cropW) / 2f
        val top = (height - cropH) / 2f
        cropRect.set(left, top, left + cropW, top + cropH)

        val bmp = sourceBitmap ?: return
        minScale = max(cropRect.width() / bmp.width, cropRect.height() / bmp.height)
        maxScale = minScale * 4f

        val dx = cropRect.centerX() - (bmp.width * minScale) / 2f
        val dy = cropRect.centerY() - (bmp.height * minScale) / 2f

        imageMatrix.reset()
        imageMatrix.setScale(minScale, minScale)
        imageMatrix.postTranslate(dx, dy)
        constrainMatrix(bmp)
    }

    private fun constrainMatrix(bmp: Bitmap) {
        imageMatrix.getValues(matrixValues)
        val scale = matrixValues[Matrix.MSCALE_X]
        val transX = matrixValues[Matrix.MTRANS_X]
        val transY = matrixValues[Matrix.MTRANS_Y]

        val minTransX = cropRect.right - bmp.width * scale
        val maxTransX = cropRect.left
        val clampedX = transX.coerceIn(minTransX, maxTransX)

        val minTransY = cropRect.bottom - bmp.height * scale
        val maxTransY = cropRect.top
        val clampedY = transY.coerceIn(minTransY, maxTransY)

        imageMatrix.postTranslate(clampedX - transX, clampedY - transY)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = sourceBitmap ?: return

        canvas.drawBitmap(bmp, imageMatrix, imagePaint)

        // Darken areas outside the banner crop box
        canvas.drawRect(0f, 0f, width.toFloat(), cropRect.top, overlayPaint)
        canvas.drawRect(0f, cropRect.bottom, width.toFloat(), height.toFloat(), overlayPaint)
        canvas.drawRect(0f, cropRect.top, cropRect.left, cropRect.bottom, overlayPaint)
        canvas.drawRect(cropRect.right, cropRect.top, width.toFloat(), cropRect.bottom, overlayPaint)

        // Draw crisp frame around the crop area
        canvas.drawRect(cropRect, borderPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bmp = sourceBitmap ?: return false
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                isDragging = true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging && !scaleDetector.isInProgress && event.pointerCount == 1) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    imageMatrix.postTranslate(dx, dy)
                    constrainMatrix(bmp)
                    invalidate()
                    lastX = event.x
                    lastY = event.y
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                isDragging = false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
            }
        }
        return true
    }

    fun getCroppedBitmap(): Bitmap? {
        val bmp = sourceBitmap ?: return null
        imageMatrix.getValues(matrixValues)
        val scale = matrixValues[Matrix.MSCALE_X]
        val transX = matrixValues[Matrix.MTRANS_X]
        val transY = matrixValues[Matrix.MTRANS_Y]

        val x = ((cropRect.left - transX) / scale).roundToInt().coerceIn(0, bmp.width - 1)
        val y = ((cropRect.top - transY) / scale).roundToInt().coerceIn(0, bmp.height - 1)
        val w = (cropRect.width() / scale).roundToInt().coerceIn(1, bmp.width - x)
        val h = (cropRect.height() / scale).roundToInt().coerceIn(1, bmp.height - y)

        return Bitmap.createBitmap(bmp, x, y, w, h)
    }
}