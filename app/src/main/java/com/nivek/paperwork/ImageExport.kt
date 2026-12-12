package com.nivek.paperwork

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

internal data class ImageDimensions(val width: Int,val height: Int)
internal fun imageDimensions(width: Float,height: Float,dpi: Int): ImageDimensions {
    require(dpi in listOf(150,300,600))
    val w=(width.toDouble()*dpi/72).roundToInt(); val h=(height.toDouble()*dpi/72).roundToInt()
    if(w !in 1..100000 || h !in 1..100000 || w.toLong()*h>400_000_000L)
        throw UserInputException(R.string.image_too_large)
    return ImageDimensions(w,h)
}

/** Render directly from the original PDF; annotations are painted at the requested DPI. */
internal fun exportPageImages(source: File,draft: Draft,pages: List<Int>,dpi: Int,directory: File): File {
    require(pages.isNotEmpty() && pages.distinct().size==pages.size && pages.all { it in 0 until draft.pageCount })
    require(dpi in listOf(150,300,600))
    directory.mkdirs()
    val output=File(directory,"Paperwork-${UUID.randomUUID()}.${if(pages.size==1) "png" else "zip"}")
    try {
        ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                // Validate every page before creating the output archive.
                pages.forEach { index -> renderer.openPage(index).use { imageDimensions(it.width.toFloat(),it.height.toFloat(),dpi) } }
                output.outputStream().buffered().use { stream ->
                    if(pages.size==1) renderer.openPage(pages.single()).use { page -> writePageImage(page,draft.marks.filter { it.page==pages.single() },dpi,stream) }
                    else ZipOutputStream(stream).use { zip ->
                        // PNG data is already compressed; avoid compressing it a second time.
                        zip.setLevel(0)
                        pages.forEachIndexed { order,index ->
                            zip.putNextEntry(ZipEntry("%03d-page-%03d.png".format(java.util.Locale.ROOT,order+1,index+1)))
                            renderer.openPage(index).use { page -> writePageImage(page,draft.marks.filter { it.page==index },dpi,zip) }
                            zip.closeEntry()
                        }
                    }
                }
            }
        }
        return output
    } catch(e: OutOfMemoryError) { output.delete(); throw UserInputException(R.string.image_memory_failed) }
      catch(e: Exception) { output.delete(); throw e }
}

private fun writePageImage(page: PdfRenderer.Page,marks: List<Mark>,dpi: Int,out: OutputStream) {
    val dimensions=imageDimensions(page.width.toFloat(),page.height.toFloat(),dpi)
    val width=dimensions.width; val height=dimensions.height
    val sx=width.toFloat()/page.width; val sy=height.toFloat()/page.height
    val bandHeight=minOf(128,maxOf(1,1_000_000/width))
    val bitmap=Bitmap.createBitmap(width,bandHeight,Bitmap.Config.ARGB_8888)
    val pixels=IntArray(width)
    var png: PngWriter?=null
    try {
        val writer=PngWriter(out,width,height,dpi); png=writer
        var y=0
        while(y<height) {
            val rows=minOf(bandHeight,height-y)
            bitmap.eraseColor(Color.WHITE)
            val matrix=Matrix().apply { setValues(floatArrayOf(sx,0f,0f,0f,sy,-y.toFloat(),0f,0f,1f)) }
            page.render(bitmap,Rect(0,0,width,rows),matrix,PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            val canvas=Canvas(bitmap)
            canvas.save(); canvas.clipRect(0,0,width,rows); canvas.concat(matrix)
            marks.forEach { MarkPainter.draw(canvas,it) }
            canvas.restore()
            for(row in 0 until rows) { bitmap.getPixels(pixels,0,width,0,row,width,1); writer.row(pixels) }
            y+=rows
        }
        writer.finish()
    } finally { png?.dispose(); bitmap.recycle() }
}
