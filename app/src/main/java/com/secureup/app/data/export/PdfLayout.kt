package com.secureup.app.data.export

import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict

/**
 * Geometría del PDF del historial, en puntos (1 pt = 1/72 in) sobre A4 vertical.
 *
 * Se separa del dibujo para poder probar en la JVM cuántas filas caben en cada
 * página y que ninguna se pierda: `PdfDocument` no existe fuera de Android.
 */
internal object PdfLayout {
    const val PAGE_WIDTH = 595
    const val PAGE_HEIGHT = 842
    const val MARGIN = 40f
    const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN

    /** Banda oscura de la cabecera. */
    const val HEADER_HEIGHT = 96f
    const val ACCENT_HEIGHT = 4f

    /** Tarjetas de resumen: solo en la primera página. */
    const val SUMMARY_TOP = 124f
    const val SUMMARY_HEIGHT = 62f
    const val SUMMARY_GAP = 10f
    const val SUMMARY_BOTTOM_GAP = 24f

    /** Tabla. */
    const val TABLE_HEADER_HEIGHT = 26f
    const val ROW_HEIGHT = 34f

    /** Pie de página. */
    const val FOOTER_LINE_Y = PAGE_HEIGHT - 46f
    const val FOOTER_TEXT_Y = PAGE_HEIGHT - 28f
    const val ROWS_BOTTOM_LIMIT = FOOTER_LINE_Y - 10f

    private const val TABLE_TOP_AFTER_HEADER = HEADER_HEIGHT + ACCENT_HEIGHT + 28f

    /** Dónde empieza el contenido en la primera página (debajo de las tarjetas). */
    val firstPageContentTop: Float
        get() = SUMMARY_TOP + SUMMARY_HEIGHT + SUMMARY_BOTTOM_GAP

    /** Dónde empieza el contenido en el resto de páginas (sin tarjetas). */
    val otherPageContentTop: Float
        get() = TABLE_TOP_AFTER_HEADER

    /** Dónde empieza la tabla en la primera página. */
    val firstPageTableTop: Float
        get() = firstPageContentTop + TABLE_HEADER_HEIGHT

    /** Dónde empieza la tabla en el resto de páginas. */
    val otherPageTableTop: Float
        get() = otherPageContentTop + TABLE_HEADER_HEIGHT

    /**
     * Filas que caben en una página. La primera pierde espacio por las tarjetas
     * de resumen; el resto aprovecha la cabecera compacta.
     */
    fun rowsCapacity(firstPage: Boolean): Int {
        val top = if (firstPage) firstPageTableTop else otherPageTableTop
        return ((ROWS_BOTTOM_LIMIT - top) / ROW_HEIGHT).toInt().coerceAtLeast(1)
    }

    /**
     * Reparte los registros en páginas sin perder ninguno. Un historial vacío
     * sigue generando una página para poder explicar que no hay datos.
     */
    fun paginate(records: List<ScanRecord>): List<List<ScanRecord>> {
        if (records.isEmpty()) return listOf(emptyList())

        val pages = mutableListOf<List<ScanRecord>>()
        var start = 0
        var firstPage = true
        while (start < records.size) {
            val end = minOf(start + rowsCapacity(firstPage), records.size)
            pages += records.subList(start, end)
            start = end
            firstPage = false
        }
        return pages
    }
}

/** Conteo por veredicto que alimenta las tarjetas de resumen del PDF. */
internal data class PdfSummary(
    val safe: Int,
    val suspicious: Int,
    val dangerous: Int,
) {
    val total: Int
        get() = safe + suspicious + dangerous

    companion object {
        fun of(records: List<ScanRecord>): PdfSummary = PdfSummary(
            safe = records.count { it.verdict == ScanVerdict.SAFE },
            suspicious = records.count { it.verdict == ScanVerdict.SUSPICIOUS },
            dangerous = records.count { it.verdict == ScanVerdict.DANGEROUS },
        )
    }
}
