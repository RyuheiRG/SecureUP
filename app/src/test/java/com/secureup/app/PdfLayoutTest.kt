package com.secureup.app

import com.secureup.app.data.export.PdfLayout
import com.secureup.app.data.export.PdfSummary
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de la maquetación del PDF: cuántas filas caben por página, que ningún
 * registro se pierda al paginar y que el resumen cuente bien cada veredicto.
 *
 * El dibujo no se prueba aquí porque `PdfDocument` solo existe en Android.
 */
class PdfLayoutTest {

    @Test
    fun emptyHistoryProducesOnePageWithoutRows() {
        val pages = PdfLayout.paginate(emptyList())

        assertEquals(1, pages.size)
        assertTrue(pages.single().isEmpty())
    }

    @Test
    fun everyRecordEndsUpOnExactlyOnePage() {
        val records = (1..200).map { record(it, ScanVerdict.SAFE) }

        val pages = PdfLayout.paginate(records)

        assertEquals(records, pages.flatten())
        assertTrue(pages.size > 1)
    }

    @Test
    fun firstPageHoldsFewerRowsBecauseOfTheSummary() {
        assertTrue(
            PdfLayout.rowsCapacity(firstPage = true) <
                PdfLayout.rowsCapacity(firstPage = false),
        )
    }

    @Test
    fun rowsNeverOverflowIntoTheFooter() {
        listOf(true, false).forEach { firstPage ->
            val top = if (firstPage) {
                PdfLayout.firstPageTableTop
            } else {
                PdfLayout.otherPageTableTop
            }
            val usedHeight = top + PdfLayout.rowsCapacity(firstPage) * PdfLayout.ROW_HEIGHT

            assertTrue(
                "La tabla de ${if (firstPage) "la primera página" else "las demás páginas"} " +
                    "invade el pie de página",
                usedHeight <= PdfLayout.ROWS_BOTTOM_LIMIT,
            )
        }
    }

    @Test
    fun summaryCountsEachVerdict() {
        val records = listOf(
            record(1, ScanVerdict.SAFE),
            record(2, ScanVerdict.SAFE),
            record(3, ScanVerdict.SUSPICIOUS),
            record(4, ScanVerdict.DANGEROUS),
        )

        val summary = PdfSummary.of(records)

        assertEquals(2, summary.safe)
        assertEquals(1, summary.suspicious)
        assertEquals(1, summary.dangerous)
        assertEquals(4, summary.total)
    }

    private fun record(index: Int, verdict: ScanVerdict): ScanRecord = ScanRecord(
        url = "https://ejemplo-$index.example/ruta",
        verdict = verdict,
        scannedAt = 1_000L * index,
    )
}
