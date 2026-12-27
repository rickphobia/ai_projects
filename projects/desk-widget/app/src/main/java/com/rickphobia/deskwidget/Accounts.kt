package com.rickphobia.deskwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt

fun RemoteViews.accounts(
    app: DeskApp,
    model: Desk,
    size: Dimensions,
    header: Float,
) {
    val machine = model.machine
    val cpu = machine.cpu?.let { "$it%" } ?: UNKNOWN
    setTextViewText(R.id.cpu, accent(cpu, cpu, if (machine.hot) orange else teal))
    setInt(R.id.cpu, "setBackgroundResource", if (machine.hot) R.drawable.hot else R.drawable.cool)
    setTextViewText(R.id.usage, accent("Usage ${model.usage}", model.usage))
    setTextViewText(R.id.chats, accent("Chats ${model.chats}", model.chats))
    listOf(R.id.cpu, R.id.usage, R.id.chats).forEach { textDp(it, header) }
    control(R.id.cpu, "CPU $cpu", app.box(Box(Kind.CPU)))
    control(R.id.usage, "Usage ${model.usage}", app.box(Box(Kind.USAGE)))
    control(R.id.chats, "Chats ${model.chats}", app.box(Box(Kind.CHATS)))
    removeAllViews(R.id.lines)
    val renderer = Accounts(app, size)
    model.rows.forEach { addView(R.id.lines, renderer.line(it)) }
}

private val buttons =
    mapOf(
        Job.RUN to R.id.run,
        Job.BUILD to R.id.build,
        Job.CHECK to R.id.check,
    )

private class Accounts(
    private val app: DeskApp,
    private val size: Dimensions,
) {
    private val density = app.resources.displayMetrics.density

    @Suppress("MagicNumber")
    fun line(data: Line) =
        RemoteViews(app.packageName, R.layout.account).apply {
            setViewLayoutHeight(R.id.line, size.row.toFloat(), TypedValue.COMPLEX_UNIT_DIP)
            // Some launchers draw a widget narrower than they say. The bars give way then, not the name.
            width(R.id.left, size.name)
            val planOnly = data.account == null
            show(R.id.name, !planOnly)
            show(R.id.plan, planOnly)
            show(R.id.gap, planOnly)
            setTextViewText(R.id.plan, data.name)
            textDp(R.id.plan, size.textDp)
            width(R.id.plan, size.name / 2)
            if (data.head) setInt(R.id.line, "setBackgroundResource", R.drawable.divider)
            val bold = data.head && !data.pale
            setTextViewText(R.id.name, if (bold) accent(data.name, data.name, Color.WHITE) else data.name)
            textDp(R.id.name, size.textDp)
            setTextColor(R.id.name, if (data.pale) soft else Color.WHITE)
            setTextViewText(R.id.saved, data.saved?.let { "↺ $it " })
            textDp(R.id.saved, size.textDp)
            roles(data)
            val gift = data.gift
            show(R.id.gift, gift != null)
            setTextViewText(R.id.gift, gift)
            textDp(R.id.gift, if (planOnly) size.textDp else size.textDp * .75f)
            if (gift != null) {
                control(R.id.gift, "Free refill $gift", app.box(Box(Kind.REFILL, data.plan.orEmpty())))
            }
            data.account?.let {
                val label = "${data.name}, 5 hours ${data.five.number}, week ${data.week.number}"
                control(R.id.line, label, app.box(Box(Kind.ACCOUNT, it.ref)))
            }
            val five = Slots(R.id.fivebar, R.id.fivenum, R.id.fivetime)
            val week = Slots(R.id.weekbar, R.id.weeknum, R.id.weektime)
            gauge(five, data.five, data)
            gauge(week, data.week, data)
        }

    @Suppress("MagicNumber")
    private fun RemoteViews.roles(data: Line) {
        for ((job, id) in buttons) {
            show(id, job in data.jobs)
            if (job in data.jobs) {
                width(id, if (data.account == null) minOf(26, size.name / 2 / data.jobs.size - 2) else size.icon)
                control(id, "${job.name.lowercase()} on ${data.name}", app.box(Box(Kind.JOB, job.name)))
            }
        }
    }

    private data class Slots(
        val bar: Int,
        val number: Int,
        val time: Int,
    )

    private fun RemoteViews.gauge(
        ids: Slots,
        gauge: Gauge,
        data: Line,
    ) {
        listOf(ids.bar, ids.number, ids.time).forEach { show(it, data.account != null) }
        if (data.account == null) return
        width(ids.number, size.number)
        width(ids.time, size.time)
        textDp(ids.number, size.textDp)
        textDp(ids.time, size.textDp)
        setTextViewText(ids.number, gauge.number)
        setTextViewText(ids.time, gauge.time)
        val tint =
            when {
                data.pale || gauge.left == null -> soft
                gauge.low -> orange
                else -> teal
            }
        setTextColor(ids.number, tint)
        setImageViewBitmap(ids.bar, bar(gauge, data.pale))
    }

    @Suppress("MagicNumber") // The bar is 5 dp high and its keep marker is 2 dp wide.
    private fun bar(
        gauge: Gauge,
        pale: Boolean,
    ): Bitmap {
        val width = (size.bar * density).roundToInt().coerceAtLeast(1)
        val height = (5 * density).roundToInt().coerceAtLeast(1)
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = h / 2
        paint.color = 0xFF33415A.toInt()
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        val end = w * (gauge.left ?: 0).coerceIn(0, 100) / 100f
        if (end > 0) {
            if (gauge.low) {
                paint.color = orange
            } else {
                paint.shader =
                    LinearGradient(0f, 0f, end, 0f, 0xFF3B82F6.toInt(), 0xFF2DD4BF.toInt(), Shader.TileMode.CLAMP)
            }
            if (pale) paint.alpha = 100
            canvas.drawRoundRect(0f, 0f, end, h, radius, radius, paint)
        }
        gauge.keep?.let {
            paint.shader = null
            paint.color = Color.WHITE
            val x = (w * it / 100f).coerceIn(density, w - density)
            canvas.drawRect(x - density, 0f, x + density, h, paint)
        }
        return bitmap
    }
}
