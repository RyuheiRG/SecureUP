package com.secureup.app.data.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import com.secureup.app.R
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Genera el PDF del historial de escaneos y lo escribe en el `Uri` que devuelve
 * el selector de documentos (SAF). No requiere permisos de almacenamiento.
 *
 * El diseño usa la misma tipografía Inter de la app y una versión para papel de
 * la paleta: la interfaz es oscura, pero un PDF oscuro sería caro de imprimir y
 * difícil de leer. La geometría y la paginación viven en [PdfLayout].
 */
class ScanHistoryPdfWriter(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun write(uri: Uri, records: List<ScanRecord>): Boolean = withContext(ioDispatcher) {
        val document = PdfDocument()
        try {
            val pages = PdfLayout.paginate(records)
            val summary = PdfSummary.of(records)
            val generatedAt = context.getString(
                R.string.pdf_generated_at,
                generatedAtFormatter.format(Date()),
            )

            var firstRecordNumber = 1
            pages.forEachIndexed { index, pageRecords ->
                drawPage(
                    document = document,
                    pageNumber = index + 1,
                    totalPages = pages.size,
                    summary = summary,
                    records = pageRecords,
                    firstRecordNumber = firstRecordNumber,
                    isFirstPage = index == 0,
                    generatedAt = generatedAt,
                )
                firstRecordNumber += pageRecords.size
            }

            context.contentResolver.openOutputStream(uri)?.use { output ->
                document.writeTo(output)
            } ?: return@withContext false
            true
        } catch (e: IOException) {
            false
        } finally {
            document.close()
        }
    }

    private fun drawPage(
        document: PdfDocument,
        pageNumber: Int,
        totalPages: Int,
        summary: PdfSummary,
        records: List<ScanRecord>,
        firstRecordNumber: Int,
        isFirstPage: Boolean,
        generatedAt: String,
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(
            PdfLayout.PAGE_WIDTH,
            PdfLayout.PAGE_HEIGHT,
            pageNumber,
        ).create()
        val page = document.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        drawHeader(canvas, generatedAt)
        if (isFirstPage) drawSummary(canvas, summary)

        val tableTop = if (isFirstPage) PdfLayout.firstPageTableTop else PdfLayout.otherPageTableTop

        if (records.isEmpty()) {
            val contentTop = if (isFirstPage) {
                PdfLayout.firstPageContentTop
            } else {
                PdfLayout.otherPageContentTop
            }
            drawEmptyState(canvas, contentTop)
        } else {
            drawTableHeader(canvas, tableTop)
            drawRows(canvas, tableTop + PdfLayout.TABLE_HEADER_HEIGHT, records, firstRecordNumber)
        }

        drawFooter(canvas, pageNumber, totalPages)
        document.finishPage(page)
    }

    /** Banda oscura con la marca y la fecha de generación, como el splash de la app. */
    private fun drawHeader(canvas: Canvas, generatedAt: String) {
        val width = PdfLayout.PAGE_WIDTH.toFloat()
        canvas.drawRect(0f, 0f, width, PdfLayout.HEADER_HEIGHT, headerBandPaint)
        canvas.drawRect(
            0f,
            PdfLayout.HEADER_HEIGHT,
            width,
            PdfLayout.HEADER_HEIGHT + PdfLayout.ACCENT_HEIGHT,
            accentPaint,
        )

        canvas.drawText(context.getString(R.string.pdf_brand), PdfLayout.MARGIN, 46f, brandPaint)
        canvas.drawText(
            context.getString(R.string.pdf_title),
            PdfLayout.MARGIN,
            68f,
            headerSubtitlePaint,
        )
        canvas.drawText(generatedAt, width - PdfLayout.MARGIN, 46f, headerRightPaint)
    }

    /** Cuatro tarjetas con el total y el conteo de cada veredicto. */
    private fun drawSummary(canvas: Canvas, summary: PdfSummary) {
        val cards = listOf(
            SummaryCard(
                value = summary.total,
                label = context.getString(R.string.pdf_summary_total),
                background = Color.rgb(238, 242, 251),
                accent = Color.rgb(15, 17, 21),
            ),
            SummaryCard(
                value = summary.safe,
                label = context.getString(R.string.pdf_summary_safe),
                background = Color.rgb(232, 247, 239),
                accent = Color.rgb(21, 128, 61),
            ),
            SummaryCard(
                value = summary.suspicious,
                label = context.getString(R.string.pdf_summary_suspicious),
                background = Color.rgb(253, 243, 227),
                accent = Color.rgb(180, 83, 9),
            ),
            SummaryCard(
                value = summary.dangerous,
                label = context.getString(R.string.pdf_summary_dangerous),
                background = Color.rgb(253, 236, 239),
                accent = Color.rgb(185, 28, 28),
            ),
        )

        val cardWidth = (PdfLayout.CONTENT_WIDTH - PdfLayout.SUMMARY_GAP * (cards.size - 1)) / cards.size
        var left = PdfLayout.MARGIN
        val top = PdfLayout.SUMMARY_TOP
        val bottom = top + PdfLayout.SUMMARY_HEIGHT

        cards.forEach { card ->
            val right = left + cardWidth
            fillPaint.color = card.background
            canvas.drawRoundRect(left, top, right, bottom, CARD_RADIUS, CARD_RADIUS, fillPaint)

            // Barra de acento vertical: da color sin oscurecer el fondo de la tarjeta.
            fillPaint.color = card.accent
            canvas.drawRoundRect(
                left + 14f,
                top + 14f,
                left + 18f,
                bottom - 14f,
                2f,
                2f,
                fillPaint,
            )

            numberPaint.color = card.accent
            canvas.drawText(card.value.toString(), left + 28f, top + 38f, numberPaint)
            canvas.drawText(
                card.label.uppercase(Locale.getDefault()),
                left + 28f,
                top + 52f,
                cardLabelPaint,
            )

            left = right + PdfLayout.SUMMARY_GAP
        }
    }

    private fun drawTableHeader(canvas: Canvas, top: Float) {
        val bottom = top + PdfLayout.TABLE_HEADER_HEIGHT
        fillPaint.color = Color.rgb(238, 241, 247)
        canvas.drawRoundRect(
            PdfLayout.MARGIN,
            top,
            PdfLayout.MARGIN + PdfLayout.CONTENT_WIDTH,
            bottom,
            6f,
            6f,
            fillPaint,
        )

        val baseline = top + 17f
        canvas.drawText(context.getString(R.string.pdf_column_index), COL_INDEX_X, baseline, columnPaint)
        canvas.drawText(context.getString(R.string.pdf_column_url), COL_URL_X, baseline, columnPaint)
        canvas.drawText(
            context.getString(R.string.pdf_column_verdict),
            COL_VERDICT_X,
            baseline,
            columnPaint,
        )
        canvas.drawText(
            context.getString(R.string.pdf_column_date),
            PdfLayout.PAGE_WIDTH - PdfLayout.MARGIN,
            baseline,
            columnRightPaint,
        )
    }

    private fun drawRows(
        canvas: Canvas,
        top: Float,
        records: List<ScanRecord>,
        firstRecordNumber: Int,
    ) {
        records.forEachIndexed { index, record ->
            val rowTop = top + index * PdfLayout.ROW_HEIGHT
            val rowBottom = rowTop + PdfLayout.ROW_HEIGHT

            if (index % 2 == 1) {
                fillPaint.color = Color.rgb(250, 251, 253)
                canvas.drawRect(
                    PdfLayout.MARGIN,
                    rowTop,
                    PdfLayout.MARGIN + PdfLayout.CONTENT_WIDTH,
                    rowBottom,
                    fillPaint,
                )
            }

            val baseline = rowTop + 22f
            canvas.drawText(
                (firstRecordNumber + index).toString(),
                COL_INDEX_X,
                baseline,
                rowNumberPaint,
            )
            canvas.drawText(
                ellipsize(record.url, bodyPaint, URL_WIDTH),
                COL_URL_X,
                baseline,
                bodyPaint,
            )
            drawVerdictPill(canvas, record.verdict, rowTop)
            canvas.drawText(
                dateFormatter.format(Date(record.scannedAt)),
                PdfLayout.PAGE_WIDTH - PdfLayout.MARGIN,
                baseline,
                dateRightPaint,
            )

            canvas.drawLine(
                PdfLayout.MARGIN,
                rowBottom,
                PdfLayout.MARGIN + PdfLayout.CONTENT_WIDTH,
                rowBottom,
                separatorPaint,
            )
        }
    }

    /** Píldora con el color del veredicto, igual que los badges de la app. */
    private fun drawVerdictPill(canvas: Canvas, verdict: ScanVerdict, rowTop: Float) {
        val label = verdictLabel(verdict)
        val pillWidth = pillTextPaint.measureText(label) + PILL_HORIZONTAL_PADDING * 2
        val top = rowTop + (PdfLayout.ROW_HEIGHT - PILL_HEIGHT) / 2f
        val bottom = top + PILL_HEIGHT

        fillPaint.color = verdictBackground(verdict)
        canvas.drawRoundRect(
            COL_VERDICT_X,
            top,
            COL_VERDICT_X + pillWidth,
            bottom,
            PILL_RADIUS,
            PILL_RADIUS,
            fillPaint,
        )

        pillTextPaint.color = verdictTextColor(verdict)
        canvas.drawText(
            label,
            COL_VERDICT_X + PILL_HORIZONTAL_PADDING,
            top + 13f,
            pillTextPaint,
        )
    }

    /** Tarjeta centrada en el espacio libre: sin filas no hay cabecera de tabla. */
    private fun drawEmptyState(canvas: Canvas, contentTop: Float) {
        val left = PdfLayout.MARGIN
        val right = left + PdfLayout.CONTENT_WIDTH
        val height = EMPTY_CARD_HEIGHT
        val cardTop = contentTop + (PdfLayout.ROWS_BOTTOM_LIMIT - contentTop - height) / 2f
        val cardBottom = cardTop + height

        fillPaint.color = Color.rgb(247, 249, 252)
        canvas.drawRoundRect(left, cardTop, right, cardBottom, 10f, 10f, fillPaint)

        val centerX = left + PdfLayout.CONTENT_WIDTH / 2f
        canvas.drawText(
            context.getString(R.string.pdf_empty_title),
            centerX,
            cardTop + height / 2f - 2f,
            emptyTitlePaint,
        )
        canvas.drawText(
            context.getString(R.string.pdf_empty_body),
            centerX,
            cardTop + height / 2f + 22f,
            emptyBodyPaint,
        )
    }

    private fun drawFooter(canvas: Canvas, pageNumber: Int, totalPages: Int) {
        val right = PdfLayout.PAGE_WIDTH - PdfLayout.MARGIN
        canvas.drawLine(
            PdfLayout.MARGIN,
            PdfLayout.FOOTER_LINE_Y,
            right,
            PdfLayout.FOOTER_LINE_Y,
            separatorPaint,
        )
        canvas.drawText(
            context.getString(R.string.pdf_footer),
            PdfLayout.MARGIN,
            PdfLayout.FOOTER_TEXT_Y,
            footerPaint,
        )
        canvas.drawText(
            context.getString(R.string.pdf_page, pageNumber, totalPages),
            right,
            PdfLayout.FOOTER_TEXT_Y,
            footerRightPaint,
        )
    }

    private fun verdictLabel(verdict: ScanVerdict): String = context.getString(
        when (verdict) {
            ScanVerdict.SAFE -> R.string.result_badge_safe
            ScanVerdict.SUSPICIOUS -> R.string.result_badge_suspicious
            ScanVerdict.DANGEROUS -> R.string.result_badge_dangerous
        },
    )

    private fun verdictBackground(verdict: ScanVerdict): Int = when (verdict) {
        ScanVerdict.SAFE -> Color.rgb(232, 247, 239)
        ScanVerdict.SUSPICIOUS -> Color.rgb(253, 243, 227)
        ScanVerdict.DANGEROUS -> Color.rgb(253, 236, 239)
    }

    private fun verdictTextColor(verdict: ScanVerdict): Int = when (verdict) {
        ScanVerdict.SAFE -> Color.rgb(21, 128, 61)
        ScanVerdict.SUSPICIOUS -> Color.rgb(180, 83, 9)
        ScanVerdict.DANGEROUS -> Color.rgb(185, 28, 28)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 4 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private data class SummaryCard(
        val value: Int,
        val label: String,
        val background: Int,
        val accent: Int,
    )

    // Tipografía Inter, la misma de la app; si el recurso no está, cae a la del sistema.
    private val regularTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.inter_regular) ?: Typeface.SANS_SERIF
    private val mediumTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.inter_medium)
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val semiboldTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.inter_semibold)
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    private val boldTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.inter_bold)
            ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private val fillPaint = Paint().apply { isAntiAlias = true }

    private val headerBandPaint = Paint().apply {
        isAntiAlias = true
        color = Color.rgb(15, 17, 21)
    }

    private val accentPaint = Paint().apply {
        isAntiAlias = true
        color = Color.rgb(79, 140, 255)
    }

    private val brandPaint = Paint().apply {
        isAntiAlias = true
        textSize = 22f
        typeface = boldTypeface
        color = Color.WHITE
    }

    private val headerSubtitlePaint = Paint().apply {
        isAntiAlias = true
        textSize = 11f
        typeface = regularTypeface
        color = Color.rgb(154, 163, 181)
    }

    private val headerRightPaint = Paint().apply {
        isAntiAlias = true
        textSize = 9f
        typeface = regularTypeface
        color = Color.rgb(154, 163, 181)
        textAlign = Paint.Align.RIGHT
    }

    private val numberPaint = Paint().apply {
        isAntiAlias = true
        textSize = 20f
        typeface = semiboldTypeface
    }

    private val cardLabelPaint = Paint().apply {
        isAntiAlias = true
        textSize = 7.5f
        typeface = mediumTypeface
        color = Color.rgb(110, 118, 132)
    }

    private val columnPaint = Paint().apply {
        isAntiAlias = true
        textSize = 8f
        typeface = semiboldTypeface
        color = Color.rgb(110, 118, 132)
    }

    private val columnRightPaint = Paint().apply {
        isAntiAlias = true
        textSize = 8f
        typeface = semiboldTypeface
        color = Color.rgb(110, 118, 132)
        textAlign = Paint.Align.RIGHT
    }

    private val rowNumberPaint = Paint().apply {
        isAntiAlias = true
        textSize = 9f
        typeface = mediumTypeface
        color = Color.rgb(110, 118, 132)
    }

    private val bodyPaint = Paint().apply {
        isAntiAlias = true
        textSize = 9.5f
        typeface = regularTypeface
        color = Color.rgb(30, 34, 42)
    }

    private val dateRightPaint = Paint().apply {
        isAntiAlias = true
        textSize = 9f
        typeface = regularTypeface
        color = Color.rgb(70, 78, 94)
        textAlign = Paint.Align.RIGHT
    }

    private val pillTextPaint = Paint().apply {
        isAntiAlias = true
        textSize = 8.5f
        typeface = semiboldTypeface
    }

    private val separatorPaint = Paint().apply {
        isAntiAlias = true
        color = Color.rgb(230, 234, 240)
        strokeWidth = 0.8f
    }

    private val emptyTitlePaint = Paint().apply {
        isAntiAlias = true
        textSize = 13f
        typeface = semiboldTypeface
        color = Color.rgb(40, 48, 62)
        textAlign = Paint.Align.CENTER
    }

    private val emptyBodyPaint = Paint().apply {
        isAntiAlias = true
        textSize = 9.5f
        typeface = regularTypeface
        color = Color.rgb(110, 118, 132)
        textAlign = Paint.Align.CENTER
    }

    private val footerPaint = Paint().apply {
        isAntiAlias = true
        textSize = 8f
        typeface = regularTypeface
        color = Color.rgb(138, 147, 165)
    }

    private val footerRightPaint = Paint().apply {
        isAntiAlias = true
        textSize = 8f
        typeface = mediumTypeface
        color = Color.rgb(110, 118, 132)
        textAlign = Paint.Align.RIGHT
    }

    private val dateFormatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
    private val generatedAtFormatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    private companion object {
        const val CARD_RADIUS = 10f
        const val EMPTY_CARD_HEIGHT = 132f
        const val PILL_HEIGHT = 18f
        const val PILL_RADIUS = 9f
        const val PILL_HORIZONTAL_PADDING = 10f

        /** Columna de numeración. */
        const val COL_INDEX_X = PdfLayout.MARGIN + 10f

        /** La URL empieza después del número y termina antes de la píldora. */
        const val COL_URL_X = PdfLayout.MARGIN + 34f
        const val URL_WIDTH = 280f

        /** Columna del veredicto, alineada a la izquierda de su píldora. */
        const val COL_VERDICT_X = PdfLayout.MARGIN + 334f
    }
}
