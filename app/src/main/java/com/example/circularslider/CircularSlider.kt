package com.example.circularslider

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Parcel
import android.os.Parcelable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import androidx.core.content.withStyledAttributes

class CircularSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {


    private class SavedState : BaseSavedState {

        var value: Float = 0f

        constructor(superState: Parcelable?) : super(superState)

        private constructor(parcel: Parcel) : super(parcel) {
            value = parcel.readFloat()
        }

        override fun writeToParcel(out: Parcel, flags: Int) {
            super.writeToParcel(out, flags)
            out.writeFloat(value)
        }

        companion object {

            @JvmField
            val CREATOR = object : Parcelable.Creator<SavedState> {

                override fun createFromParcel(parcel: Parcel): SavedState {
                    return SavedState(parcel)
                }

                override fun newArray(size: Int): Array<SavedState?> {
                    return arrayOfNulls(size)
                }
            }
        }
    }


    companion object {
        private const val MIN_VALUE = 0f
        private const val MAX_VALUE = 100f
        private const val DEFAULT_VALUE = 0f

        private const val DEFAULT_TRACK_WIDTH_DP = 55f
        private const val MIN_TRACK_RADIUS_DP = 40f
    }

    var onValueChange: ((Float) -> Unit)? = null

    var value: Float = DEFAULT_VALUE
        set(value) {
            val newValue = value.coerceIn(MIN_VALUE, MAX_VALUE)

            if (field != newValue) {
                field = newValue
                invalidate()
                onValueChange?.invoke(field)
            }
        }

    private data class DrawDims(
        val centerX: Float,
        val centerY: Float,
        val outerRadius: Float,
        val trackRadius: Float,
        val innerRadius: Float,
        val progressRadius: Float
    )

    var outerColor: Int = 0
    var trackColor: Int = 0
    var innerColor: Int = 0
    var progressColor: Int = 0
    var graduationColor: Int = 0

    lateinit var outerPaint: Paint
    lateinit var trackPaint: Paint
    lateinit var innerPaint: Paint
    lateinit var progressPaint: Paint
    lateinit var graduationPaint: Paint
    lateinit var textPaint: Paint

    private var lastAngle = 0f
    private var dragging = false

    private var lastCenterTapTime: Long? = null
    private var doubleTapInProgress = false
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var trackWidth = DEFAULT_TRACK_WIDTH_DP.dpToPx()

    private fun Float.dpToPx(): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            this,
            resources.displayMetrics
        )

    private fun adaptDims(): DrawDims {

        val availableWidth = width - paddingLeft - paddingRight
        val availableHeight = height - paddingTop - paddingBottom

        // Use the smallest dimension to keep the view circular
        val size = minOf(availableWidth, availableHeight).toFloat()

        val centerX = paddingLeft + availableWidth / 2f
        val centerY = paddingTop + availableHeight / 2f

        val outerRadius = size / 2f

        // Grey border thickness
        val borderWidth = 8f.dpToPx()

        // Navy track
        val trackRadius = outerRadius - borderWidth

        // Light blue center
        val innerRadius = trackRadius - trackWidth

        // Progress arc in the middle of the track
        val progressRadius = (trackRadius + innerRadius) / 2f

        return DrawDims(
            centerX = centerX,
            centerY = centerY,
            outerRadius = outerRadius,
            trackRadius = trackRadius,
            innerRadius = innerRadius,
            progressRadius = progressRadius
        )
    }


    private fun drawGraduations(canvas: Canvas, d: DrawDims) {

        val longLength = 12f.dpToPx()
        val shortLength = 6f.dpToPx()

        // Center of the navy track
        val middleRadius = (d.trackRadius + d.innerRadius) / 2f

        for (i in 0 until 16) {

            val angle = Math.toRadians(i * 22.5)

            val isLong = i % 2 == 0

            val tickLength = if (isLong) longLength else shortLength

            // Center each graduation around the middle radius
            val startRadius = middleRadius + tickLength / 2f
            val endRadius = middleRadius - tickLength / 2f

            val startX = d.centerX + startRadius * sin(angle).toFloat()
            val startY = d.centerY - startRadius * cos(angle).toFloat()

            val endX = d.centerX + endRadius * sin(angle).toFloat()
            val endY = d.centerY - endRadius * cos(angle).toFloat()

            graduationPaint.strokeWidth = 4f.dpToPx()

            canvas.drawLine(
                startX,
                startY,
                endX,
                endY,
                graduationPaint
            )
        }
    }

    private fun drawProgress(canvas: Canvas, d: DrawDims) {

        val rect = RectF(
            d.centerX - d.progressRadius,
            d.centerY - d.progressRadius,
            d.centerX + d.progressRadius,
            d.centerY + d.progressRadius
        )

        val sweepAngle = value * 3.6f

        progressPaint.strokeWidth = trackWidth
        progressPaint.strokeCap = Paint.Cap.BUTT

        canvas.drawArc(
            rect,
            -90f,
            sweepAngle,
            false,
            progressPaint
        )
    }


    private fun drawValue(canvas: Canvas, d: DrawDims) {

        val text = "${value.toInt()}%"

        textPaint.textSize = 60f.dpToPx()

        // Center the text vertically
        val textY = d.centerY - (textPaint.ascent() + textPaint.descent()) / 2f

        canvas.drawText(
            text,
            d.centerX,
            textY,
            textPaint
        )
    }


    private fun getAngle(x: Float, y: Float, d: DrawDims): Float {

        val dx = x - d.centerX
        val dy = y - d.centerY

        var angle = Math.toDegrees(
            atan2(dy.toDouble(), dx.toDouble())
        ).toFloat() + 90f

        if (angle < 0f) {
            angle += 360f
        }

        return angle
    }


    override fun onTouchEvent(event: MotionEvent): Boolean {

        val d = adaptDims()

        when (event.action) {

            MotionEvent.ACTION_DOWN -> {

                val dx = event.x - d.centerX
                val dy = event.y - d.centerY

                val distance = kotlin.math.sqrt(dx * dx + dy * dy)

                touchDownX = event.x
                touchDownY = event.y

                // Touch inside the inner circle
                if (distance < d.innerRadius) {
                    doubleTapInProgress = true
                    dragging = false
                    return true
                }

                // Touch on the track
                if (distance <= d.trackRadius &&
                    distance >= d.innerRadius) {

                    dragging = true
                    doubleTapInProgress = false
                    lastAngle = getAngle(event.x, event.y, d)

                    return true
                }

                return false
            }

            MotionEvent.ACTION_MOVE -> {

                if (dragging) {

                    val currentAngle = getAngle(event.x, event.y, d)

                    var difference = currentAngle - lastAngle

                    if (difference > 180f) {
                        difference -= 360f
                    }

                    if (difference < -180f) {
                        difference += 360f
                    }

                    value += difference / 3.6f

                    lastAngle = currentAngle
                }

                if (doubleTapInProgress) {

                    val dx = event.x - touchDownX
                    val dy = event.y - touchDownY

                    val distance = kotlin.math.sqrt(dx * dx + dy * dy)

                    if (distance > ViewConfiguration.get(context).scaledTouchSlop) {
                        doubleTapInProgress = false
                    }
                }

                return true
            }

            MotionEvent.ACTION_UP -> {

                if (doubleTapInProgress) {

                    val now = event.eventTime
                    val previousTap = lastCenterTapTime

                    if (previousTap != null &&
                        now - previousTap <= ViewConfiguration.getDoubleTapTimeout()) {

                        value = 0f
                        lastCenterTapTime = null

                    } else {
                        lastCenterTapTime = now
                    }
                }

                dragging = false
                doubleTapInProgress = false

                performClick()

                return true
            }

            MotionEvent.ACTION_CANCEL -> {

                dragging = false
                doubleTapInProgress = false

                return true
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredSize = 200f.dpToPx().toInt()
        val measuredWidth = resolveSize(desiredSize, widthMeasureSpec)
        val measuredHeight = resolveSize(desiredSize, heightMeasureSpec)
        val size = minOf(measuredWidth, measuredHeight)

        setMeasuredDimension(size, size)
    }

    override fun onSaveInstanceState(): Parcelable {
        val state = SavedState(super.onSaveInstanceState())
        state.value = value
        return state
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        if (state is SavedState) {
            super.onRestoreInstanceState(state.superState)
            value = state.value
        } else {
            super.onRestoreInstanceState(state)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val d = adaptDims()

        canvas.drawCircle(d.centerX, d.centerY, d.outerRadius, outerPaint)
        canvas.drawCircle(d.centerX, d.centerY, d.trackRadius, trackPaint)

        drawProgress(canvas, d)
        drawGraduations(canvas, d)

        canvas.drawCircle(d.centerX, d.centerY, d.innerRadius, innerPaint)
        drawValue(canvas, d)
    }

    init {
        context.withStyledAttributes(
            attrs,
            R.styleable.CircularSlider,
            defStyleAttr,
            0
        ) {

            outerColor = getColor(R.styleable.CircularSlider_outerColor, ContextCompat.getColor(context, R.color.outer_gray))
            trackColor = getColor(R.styleable.CircularSlider_trackColor, ContextCompat.getColor(context, R.color.track_navy))
            innerColor = getColor(R.styleable.CircularSlider_innerColor, ContextCompat.getColor(context, R.color.inner_blue))
            progressColor = getColor(R.styleable.CircularSlider_progressColor, ContextCompat.getColor(context, R.color.progress_dark))
            graduationColor = getColor(R.styleable.CircularSlider_graduationColor, ContextCompat.getColor(context, R.color.graduation_white))
            trackWidth = getDimension(R.styleable.CircularSlider_trackWidth, DEFAULT_TRACK_WIDTH_DP.dpToPx())
        }

        outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = outerColor
            style = Paint.Style.FILL
        }

        trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = trackColor
            style = Paint.Style.FILL
        }

        innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = innerColor
            style = Paint.Style.FILL
        }

        progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = progressColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        graduationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = graduationColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.text_navy)
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
}