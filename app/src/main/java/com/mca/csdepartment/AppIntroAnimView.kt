package com.mca.csdepartment

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Premium cinematic intro animation inspired by Apple-keynote style product reveals.
 * Renders a clean, minimal, 5-stage feature showcase with:
 *   - Smooth fade/scale icon transitions
 *   - Gradient-highlighted headline keywords
 *   - Subtle ambient glow behind the active icon
 *   - A thin horizontal light-streak reveal line
 *   - Gentle floating dot accents
 *   - A sleek progress pill at the bottom
 */
class AppIntroAnimView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ── Paints ──────────────────────────────────────────────
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }
    private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }
    private val tagPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isSubpixelText = true
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // ── Animation state ─────────────────────────────────────
    private var progress = 0f   // 0 → 1 over entire intro
    private var time = 0f

    // ── Drawables ───────────────────────────────────────────
    private val iconSchool: Drawable? = context.getDrawable(R.drawable.ic_school)
    private val iconNotes: Drawable? = context.getDrawable(R.drawable.ic_lecture_notes)
    private val iconPyq: Drawable? = context.getDrawable(R.drawable.ic_pyqs_bank)
    private val iconPractical: Drawable? = context.getDrawable(R.drawable.ic_practical_files)
    private val iconSyllabus: Drawable? = context.getDrawable(R.drawable.ic_syllabus)

    // ── Stage model ─────────────────────────────────────────
    private data class Stage(
        val icon: Drawable?,
        val headline: String,      // entire line (for measuring)
        val hlStart: Int,          // highlight range start char index
        val hlEnd: Int,            // highlight range end char index
        val desc: String,
        val c1: String,            // gradient start hex
        val c2: String             // gradient end hex
    )

    private val stages = arrayOf(
        Stage(iconSchool,
            "Your Academic Portal",  0, 4,
            "MDU MCA & CS • Dept. of Computer Science",
            "#8B5CF6", "#EC4899"),
        Stage(iconNotes,
            "Lecture Notes & Syllabus", 0, 13,
            "Access comprehensive study material offline",
            "#3B82F6", "#06B6D4"),
        Stage(iconPyq,
            "Previous Year Papers", 0, 13,
            "Prepare smarter with solved question banks",
            "#0D9488", "#10B981"),
        Stage(iconPractical,
            "Practical Lab Files", 0, 9,
            "Ready-to-use code and lab manuals",
            "#F59E0B", "#EF4444"),
        Stage(iconSyllabus,
            "Everything You Need", 0, 10,
            "M. D. University, Rohtak",
            "#EC4899", "#8B5CF6")
    )

    // ── Floating accent dots ────────────────────────────────
    private class FloatingDot(
        val relX: Float, val relY: Float,   // 0-1 normalised position
        val radius: Float,                   // dp
        val speed: Float,
        val phase: Float,
        val drift: Float,                    // px amplitude of gentle drift
        val color: Int
    )

    private val dots = listOf(
        FloatingDot(0.12f, 0.18f, 4f, 1.1f, 0f, 8f, Color.parseColor("#8B5CF6")),
        FloatingDot(0.88f, 0.22f, 3f, 1.5f, 1.2f, 6f, Color.parseColor("#06B6D4")),
        FloatingDot(0.08f, 0.75f, 3.5f, 0.9f, 2.4f, 10f, Color.parseColor("#10B981")),
        FloatingDot(0.92f, 0.70f, 2.5f, 1.3f, 3.6f, 7f, Color.parseColor("#F59E0B")),
        FloatingDot(0.50f, 0.12f, 3f, 1.7f, 0.8f, 5f, Color.parseColor("#EC4899")),
        FloatingDot(0.30f, 0.85f, 2.5f, 1.0f, 1.6f, 9f, Color.parseColor("#3B82F6"))
    )

    init {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3200
            interpolator = DecelerateInterpolator(1.2f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    // ── Smooth ease helpers ─────────────────────────────────
    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun elasticOut(t: Float): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val p = 0.4f
        return (Math.pow(2.0, -10.0 * t) * sin((t - p / 4) * (2 * Math.PI) / p) + 1).toFloat()
    }

    // ── Draw ────────────────────────────────────────────────
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return

        time += 0.016f  // ~60 fps tick
        val dp = resources.displayMetrics.density

        val cx = w / 2f
        val iconCy = h * 0.38f       // icon vertical centre
        val titleY = h * 0.60f
        val descY  = h * 0.66f

        // ── Determine stage ─────────────────────────────────
        val stageCount = stages.size
        val sd = 1f / stageCount
        val si = (progress / sd).toInt().coerceIn(0, stageCount - 1)
        val sp = ((progress - si * sd) / sd).coerceIn(0f, 1f)
        val stage = stages[si]

        // Entrance / active / exit curves
        val enterAlpha = smoothStep(0f, 0.20f, sp)
        val exitAlpha  = 1f - smoothStep(0.82f, 1f, sp)
        val alpha = (enterAlpha * exitAlpha * 255).toInt().coerceIn(0, 255)

        val enterScale = elasticOut(smoothStep(0f, 0.25f, sp))
        val exitScale  = 1f - 0.15f * smoothStep(0.82f, 1f, sp)
        val scale = enterScale * exitScale

        val textSlideIn  = 18 * dp * (1f - smoothStep(0f, 0.22f, sp))
        val textSlideOut = -12 * dp * smoothStep(0.82f, 1f, sp)
        val textOffset = textSlideIn + textSlideOut

        // ── 1. Floating accent dots ─────────────────────────
        for (dot in dots) {
            val dx = dot.relX * w + dot.drift * dp * sin(time * dot.speed + dot.phase)
            val dy = dot.relY * h + dot.drift * dp * cos(time * dot.speed * 0.7f + dot.phase)
            val da = ((sin(time * dot.speed * 1.3f + dot.phase) + 1f) / 2f * 0.4f + 0.15f)
            dotPaint.color = dot.color
            dotPaint.alpha = (da * 255).toInt()
            canvas.drawCircle(dx, dy, dot.radius * dp, dotPaint)
        }

        // ── 2. Ambient radial glow behind icon ──────────────
        val glowR = 72 * dp * (1f + 0.06f * sin(time * 1.5f))
        val glowGrad = RadialGradient(
            cx, iconCy, glowR,
            intArrayOf(
                Color.parseColor(stage.c1),
                Color.parseColor(stage.c2),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        glowPaint.shader = glowGrad
        glowPaint.alpha = (alpha * 0.30f).toInt()
        canvas.drawCircle(cx, iconCy, glowR, glowPaint)

        // ── 3. Thin horizontal light-streak reveal ──────────
        val streakW = 120 * dp * smoothStep(0f, 0.18f, sp) * exitAlpha
        val streakGrad = LinearGradient(
            cx - streakW / 2f, iconCy, cx + streakW / 2f, iconCy,
            intArrayOf(Color.TRANSPARENT, Color.parseColor(stage.c1), Color.parseColor(stage.c2), Color.TRANSPARENT),
            floatArrayOf(0f, 0.3f, 0.7f, 1f),
            Shader.TileMode.CLAMP
        )
        streakPaint.shader = streakGrad
        streakPaint.strokeWidth = 2f * dp
        streakPaint.alpha = (alpha * 0.6f).toInt()
        canvas.drawLine(cx - streakW / 2f, iconCy + 52 * dp, cx + streakW / 2f, iconCy + 52 * dp, streakPaint)

        // ── 4. Icon ─────────────────────────────────────────
        val icon = stage.icon
        if (icon != null) {
            val iconSizePx = 80 * dp * scale
            val half = iconSizePx / 2f
            icon.setBounds(
                (cx - half).toInt(), (iconCy - half).toInt(),
                (cx + half).toInt(), (iconCy + half).toInt()
            )
            icon.alpha = alpha
            icon.setTint(Color.WHITE)
            icon.draw(canvas)
        }

        // ── 5. Headline with gradient highlight ─────────────
        titlePaint.textSize = 22 * dp
        titlePaint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        titlePaint.alpha = alpha

        val headY = titleY + textOffset
        val headText = stage.headline
        val fullWidth = titlePaint.measureText(headText)
        val startX = cx - fullWidth / 2f

        // Draw normal (white) text
        titlePaint.color = Color.WHITE
        titlePaint.shader = null
        canvas.drawText(headText, cx, headY, titlePaint)

        // Overdraw highlighted portion with gradient
        val hlText = headText.substring(stage.hlStart, stage.hlEnd)
        val preText = headText.substring(0, stage.hlStart)
        val preWidth = titlePaint.measureText(preText)
        val hlWidth = titlePaint.measureText(hlText)
        val hlX = startX + preWidth

        canvas.save()
        canvas.clipRect(hlX, headY - 30 * dp, hlX + hlWidth, headY + 8 * dp)
        val hlGrad = LinearGradient(
            hlX, headY, hlX + hlWidth, headY,
            Color.parseColor(stage.c1), Color.parseColor(stage.c2),
            Shader.TileMode.CLAMP
        )
        titlePaint.shader = hlGrad
        canvas.drawText(headText, cx, headY, titlePaint)
        titlePaint.shader = null
        canvas.restore()

        // ── 6. Description text ─────────────────────────────
        subtitlePaint.textSize = 13 * dp
        subtitlePaint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        subtitlePaint.color = Color.parseColor("#94A3B8")
        subtitlePaint.alpha = (alpha * 0.85f).toInt()
        canvas.drawText(stage.desc, cx, descY + textOffset, subtitlePaint)

        // ── 7. University tagline (persistent, faint) ───────
        tagPaint.textSize = 10 * dp
        tagPaint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        tagPaint.color = Color.parseColor("#475569")
        tagPaint.letterSpacing = 0.12f
        tagPaint.alpha = (progress.coerceIn(0f, 0.15f) / 0.15f * 180).toInt()
        canvas.drawText("M. D. UNIVERSITY, ROHTAK", cx, h - 58 * dp, tagPaint)

        // ── 8. Progress pill ────────────────────────────────
        val pillW = 100 * dp
        val pillH = 3.5f * dp
        val pillL = cx - pillW / 2f
        val pillT = h - 40 * dp

        // Track
        barPaint.shader = null
        barPaint.color = Color.parseColor("#1AFFFFFF")
        canvas.drawRoundRect(pillL, pillT, pillL + pillW, pillT + pillH, 50f, 50f, barPaint)

        // Fill
        val fillGrad = LinearGradient(
            pillL, pillT, pillL + pillW, pillT,
            Color.parseColor(stage.c1), Color.parseColor(stage.c2),
            Shader.TileMode.CLAMP
        )
        barPaint.shader = fillGrad
        canvas.drawRoundRect(pillL, pillT, pillL + pillW * progress, pillT + pillH, 50f, 50f, barPaint)

        // ── 9. Stage indicator dots ─────────────────────────
        val dotSpacing = 14 * dp
        val totalDotsW = (stageCount - 1) * dotSpacing
        val dotsStartX = cx - totalDotsW / 2f
        val dotsY = h - 26 * dp

        for (i in 0 until stageCount) {
            val dx = dotsStartX + i * dotSpacing
            if (i == si) {
                // Active dot — gradient colored, slightly larger
                dotPaint.color = Color.parseColor(stage.c2)
                dotPaint.alpha = 255
                canvas.drawCircle(dx, dotsY, 3.5f * dp, dotPaint)
            } else {
                // Inactive dot
                dotPaint.color = Color.WHITE
                dotPaint.alpha = 50
                canvas.drawCircle(dx, dotsY, 2f * dp, dotPaint)
            }
        }

        // ── Keep rendering ──────────────────────────────────
        postInvalidateOnAnimation()
    }
}
