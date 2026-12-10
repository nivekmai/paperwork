package com.nivek.paperwork

import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.*

const val MAX_DOCUMENT_ZOOM=32f

data class PdfPageSource(val file: File,val index: Int)
/** A bounded viewport patch, in PDF page coordinates. Never allocate a full zoomed sheet. */
data class DetailRegion(val left: Float,val top: Float,val right: Float,val bottom: Float,val pixelsWide: Int,val pixelsHigh: Int) {
    fun bounds()=RectF(left,top,right,bottom)
    fun matrix()=Matrix().apply {
        val sx=pixelsWide/(right-left); val sy=pixelsHigh/(bottom-top)
        setValues(floatArrayOf(sx,0f,-left*sx,0f,sy,-top*sy,0f,0f,1f))
    }
    companion object {
        const val MAX_PIXELS=4_000_000
        fun forViewport(width: Float,height: Float,visible: RectF,scale: Float): DetailRegion? {
            if(!scale.isFinite() || scale<=0 || width<=0 || height<=0 || visible.isEmpty) return null
            // A small margin avoids exposing blurry strips on small finger movements.
            val margin=48f/scale
            val l=max(0f,visible.left-margin); val t=max(0f,visible.top-margin)
            val r=min(width,visible.right+margin); val b=min(height,visible.bottom+margin)
            if(r<=l || b<=t) return null
            val bounded=min(scale,sqrt(MAX_PIXELS.toDouble()/((r-l).toDouble()*(b-t))).toFloat())
            return DetailRegion(l,t,r,b,max(1,floor((r-l)*bounded).toInt()),max(1,floor((b-t)*bounded).toInt()))
        }
    }
}
data class DetailPatch(val region: DetailRegion,val bitmap: Bitmap)

fun renderDetail(source: PdfPageSource,region: DetailRegion): DetailPatch {
    ParcelFileDescriptor.open(source.file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer -> renderer.openPage(source.index).use { page ->
            val bitmap=Bitmap.createBitmap(region.pixelsWide,region.pixelsHigh,Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap,null,region.matrix(),PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return DetailPatch(region,bitmap)
            } catch(e: Throwable) { bitmap.recycle(); throw e }
        } }
    }
}

/** Main-thread owner. Coalesce gestures; render off-thread and reject results from old viewports. */
class PdfDetail(private val changed: ()->Unit) {
    private val handler=Handler(Looper.getMainLooper())
    private var pending: Runnable?=null
    private var work: Future<*>?=null
    private var generation=0
    private var request: Pair<PdfPageSource,DetailRegion>?=null
    var patch: DetailPatch?=null; private set
    fun update(image: PageImage,visible: RectF,scale: Float) {
        val source=image.source
        val region=if(source!=null && scale>image.bitmap.width/image.width*1.05f)
            DetailRegion.forViewport(image.width,image.height,visible,scale) else null
        val next=if(source!=null && region!=null) source to region else null
        if(next==request) return
        val previous=request
        cancel(); request=next
        if(next==null || previous?.first!=source) { val hadPatch=patch!=null; patch=null; if(hadPatch) changed() }
        if(next==null) return
        val token=generation
        pending=Runnable {
            pending=null
            work=worker.submit {
                val result=try { renderDetail(next.first,next.second) } catch(_: Exception) { null } catch(_: OutOfMemoryError) { null }
                handler.post {
                    if(token==generation) { if(result!=null) { patch=result; changed() } }
                    else result?.bitmap?.recycle()
                }
            }
        }.also { handler.postDelayed(it,90) }
    }
    private fun cancel() { generation++; pending?.let(handler::removeCallbacks); pending=null; work?.cancel(false); work=null }
    fun clear() { cancel(); request=null; val hadPatch=patch!=null; patch=null; if(hadPatch) changed() }
    companion object {
        // Bound concurrent native PDF renders; canceled queued work never allocates a bitmap.
        private val worker=Executors.newSingleThreadExecutor { r -> Thread(r,"pdf-detail").apply { isDaemon=true } }
    }
}
