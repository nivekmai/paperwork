package com.nivek.paperwork

import android.graphics.*
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],shadows=[PreviewRendererShadow::class,PreviewPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PdfDetailTest {
    @Test fun enlargedPlanRendersOnlyTheVisibleAreaAtScreenResolution() {
        val region=DetailRegion.forViewport(2592f,1728f,RectF(1200f,800f,1400f,1000f),6f)!!
        assertEquals(1296,region.pixelsWide); assertEquals(1296,region.pixelsHigh)
        val points=floatArrayOf(region.left,region.top,region.right,region.bottom)
        region.matrix().mapPoints(points)
        assertArrayEquals(floatArrayOf(0f,0f,1296f,1296f),points,.01f)
        assertTrue(region.pixelsWide.toLong()*region.pixelsHigh<DetailRegion.MAX_PIXELS)
    }
    @Test fun viewportAllocationIsBoundedAndClippedToThePage() {
        val region=DetailRegion.forViewport(2592f,1728f,RectF(-20f,-20f,3000f,2000f),100f)!!
        assertEquals(0f,region.left,0f); assertEquals(2592f,region.right,0f)
        assertTrue(region.pixelsWide.toLong()*region.pixelsHigh<=DetailRegion.MAX_PIXELS)
        assertNull(DetailRegion.forViewport(2592f,1728f,RectF(3000f,2000f,4000f,3000f),2f))
        assertNull(DetailRegion.forViewport(2592f,1728f,RectF(0f,0f,1f,1f),Float.NaN))
    }
    @Test fun detailRendererPassesItsCropTransformToPdfRenderer() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val file=File(context.cacheDir,"detail-source.pdf").apply { writeText("test renderer") }
        val region=DetailRegion.forViewport(612f,792f,RectF(100f,200f,200f,300f),3f)!!
        PreviewPageShadow.lastTransform=null
        val patch=renderDetail(PdfPageSource(file,0),region)
        assertEquals(region.pixelsWide,patch.bitmap.width)
        val actual=FloatArray(9); PreviewPageShadow.lastTransform!!.getValues(actual)
        val expected=FloatArray(9); region.matrix().getValues(expected)
        assertArrayEquals(expected,actual,.001f)
        patch.bitmap.recycle()
    }
    @Test fun clearingOrChangingPagesCannotDisplayAnOldPatch() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val file=File(context.cacheDir,"detail-lifecycle.pdf").apply { writeText("test renderer") }
        val image=PageImage(Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888),612f,792f,PdfPageSource(file,0))
        var updates=0
        val detail=PdfDetail { updates++ }
        detail.update(image,RectF(0f,0f,200f,200f),2f)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        val deadline=System.nanoTime()+5_000_000_000L
        while(detail.patch==null && System.nanoTime()<deadline) {
            Thread.sleep(10); Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        assertNotNull(detail.patch); assertEquals(1,updates)
        detail.update(image.copy(source=PdfPageSource(file,1)),RectF(0f,0f,200f,200f),2f)
        assertNull(detail.patch)
        detail.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertNull(detail.patch); assertEquals(2,updates)
    }
    @Test fun focusedEditorCanRestoreDeepZoomAndKeepPlacementCentered() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val canvas=PageCanvas(context).apply {
            page=PageImage(Bitmap.createBitmap(1800,1200,Bitmap.Config.ARGB_8888),2592f,1728f)
            layout(0,0,1080,1600)
        }
        canvas.restoreViewport(PageViewport(32f,1300f,900f))
        assertEquals(32f,canvas.viewport()!!.zoom,.001f)
        val mark=canvas.centerInViewport(Mark(kind="Square",width=20f,height=20f))
        assertEquals(1300f,mark.x+10,.01f); assertEquals(900f,mark.y+10,.01f)
    }
}
