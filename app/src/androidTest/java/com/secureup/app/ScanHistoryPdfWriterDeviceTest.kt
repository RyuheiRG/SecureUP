package com.secureup.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.secureup.app.data.export.PdfLayout
import com.secureup.app.data.export.ScanHistoryPdfWriter
import com.secureup.app.domain.model.ScanRecord
import com.secureup.app.domain.model.ScanVerdict
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prueba de dispositivo del PDF del historial.
 *
 * `PdfDocument` y `PdfRenderer` solo existen en Android, así que esta prueba
 * comprueba en un dispositivo o emulador lo que la prueba JVM no puede: que el
 * archivo se genera, que se puede abrir y que el número de páginas coincide con
 * el reparto de [PdfLayout].
 */
@RunWith(AndroidJUnit4::class)
class ScanHistoryPdfWriterDeviceTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val writer = ScanHistoryPdfWriter(context)

    @Test
    fun historyWithManyScansProducesOnePagePerLayoutPage() = runBlocking {
        val records = (1..40).map { index ->
            ScanRecord(
                url = "https://ejemplo-$index.example/oferta?utm=campaña-$index",
                verdict = when (index % 3) {
                    0 -> ScanVerdict.DANGEROUS
                    1 -> ScanVerdict.SUSPICIOUS
                    else -> ScanVerdict.SAFE
                },
                scannedAt = 1_700_000_000_000L + index * 60_000L,
            )
        }
        val file = File(context.cacheDir, "historial-prueba.pdf")

        val written = writer.write(Uri.fromFile(file), records)

        assertTrue("El PDF no se escribió", written)
        assertTrue("El PDF está vacío", file.length() > 0)
        assertPageCount(file, PdfLayout.paginate(records).size)
    }

    @Test
    fun emptyHistoryStillProducesAReadablePage() = runBlocking {
        val file = File(context.cacheDir, "historial-vacio.pdf")

        val written = writer.write(Uri.fromFile(file), emptyList())

        assertTrue("El PDF vacío no se escribió", written)
        assertPageCount(file, 1)
    }

    private fun assertPageCount(file: File, expected: Int) {
        // El descriptor queda a cargo de PdfRenderer: lo cierra al cerrarse.
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = PdfRenderer(descriptor)
        try {
            assertEquals("Número de páginas distinto del esperado", expected, renderer.pageCount)
            for (index in 0 until renderer.pageCount) {
                renderer.openPage(index).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    assertTrue(
                        "La página ${index + 1} salió en blanco",
                        bitmap.hasVisibleContent(),
                    )
                }
            }
        } finally {
            renderer.close()
        }
    }

    private fun Bitmap.hasVisibleContent(): Boolean {
        var colored = 0
        for (x in 0 until width step 8) {
            for (y in 0 until height step 8) {
                if (getPixel(x, y) != Color.WHITE) colored++
            }
        }
        return colored > 100
    }
}
