package os.zinister.app.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** Shared dark-glass palette for the Diagnostics Lab. */
object Palette {
    const val BG = 0xFF05070B.toInt()
    const val PANEL_TOP = 0xE0141D2C.toInt()
    const val PANEL_BOTTOM = 0xD90A1019.toInt()
    const val INSET = 0x66101824
    const val INSET_STROKE = 0x24FFFFFF
    const val STROKE = 0x3D8FC7FF
    const val ACCENT = 0xFF7BD7FF.toInt()
    const val TEXT = 0xFFF2F7FF.toInt()
    const val MUTED = 0xFF93A4BC.toInt()
    const val OK = 0xFF4ADE80.toInt()
    const val WARN = 0xFFFBBF24.toInt()
    const val BAD = 0xFFF87171.toInt()
    const val GRID = 0x26FFFFFF
}

fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).roundToInt()

fun Context.sans(medium: Boolean = false): Typeface =
    Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)

fun Context.mono(): Typeface = Typeface.create("monospace", Typeface.NORMAL)

fun Context.textView(
    text: String,
    sizeSp: Float,
    color: Int = Palette.TEXT,
    typeface: Typeface = sans(),
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    this.typeface = typeface
    includeFontPadding = false
    setLineSpacing(0f, 1.15f)
}

fun Context.overline(text: String): TextView = textView(text, 11f, Palette.ACCENT, sans(true)).apply {
    letterSpacing = 0.14f
}

fun Context.pillBackground(color: Int): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dp(20).toFloat()
    setColor((0x26 shl 24) or (color and 0x00FFFFFF))
    setStroke(dp(1), (0x66 shl 24) or (color and 0x00FFFFFF))
}

fun Context.pill(text: String, color: Int): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
    setTextColor(color)
    typeface = sans(true)
    letterSpacing = 0.04f
    includeFontPadding = false
    setPadding(dp(10), dp(4), dp(10), dp(5))
    background = pillBackground(color)
}

fun Context.glassPanel(): LinearLayout {
    val background = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Palette.PANEL_TOP, Palette.PANEL_BOTTOM),
    ).apply {
        cornerRadius = dp(24).toFloat()
        setStroke(dp(1), Palette.STROKE)
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        this.background = background
        setPadding(dp(16), dp(14), dp(16), dp(16))
        elevation = dp(4).toFloat()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            bottomMargin = dp(14)
        }
    }
}

fun Context.insetBackground(): GradientDrawable = GradientDrawable().apply {
    cornerRadius = dp(12).toFloat()
    setColor(Palette.INSET)
    setStroke(dp(1), Palette.INSET_STROKE)
}

fun Context.divider(): View = View(this).apply {
    setBackgroundColor(0x1FFFFFFF)
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        dp(1),
    ).apply {
        topMargin = dp(10)
        bottomMargin = dp(10)
    }
}

fun Context.gap(heightDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
}

fun Context.space(widthDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(dp(widthDp), 1)
}

fun Context.kvRow(key: String, value: String, monoValue: Boolean = true): LinearLayout {
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(4), 0, dp(4))
        addView(
            TextView(this@kvRow).apply {
                text = key
                setTextColor(Palette.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f),
        )
        addView(
            TextView(this@kvRow).apply {
                text = value
                setTextColor(Palette.TEXT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = if (monoValue) mono() else sans()
                includeFontPadding = false
                setTextIsSelectable(true)
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.58f),
        )
    }
}

fun Context.actionButton(text: String, primary: Boolean = false): TextView {
    val background = GradientDrawable().apply {
        cornerRadius = dp(16).toFloat()
        if (primary) {
            setColor(Palette.ACCENT)
        } else {
            setColor(0x1F8FC7FF)
            setStroke(dp(1), Palette.STROKE)
        }
    }
    return TextView(this).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(if (primary) Color.parseColor("#04121C") else Palette.TEXT)
        typeface = sans(true)
        includeFontPadding = false
        setPadding(dp(10), dp(12), dp(10), dp(12))
        this.background = background
        isClickable = true
        isFocusable = true
        minHeight = dp(44)
    }
}
