package com.nivek.paperwork

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

@Composable fun DetailedPagePreview(image: PageImage,marks: List<Mark>,zoom: DocumentZoom,list: LazyListState) {
    var revision by remember { mutableIntStateOf(0) }
    val detail=remember(image) { PdfDetail { revision++ } }
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var placement by remember { mutableIntStateOf(0) }
    DisposableEffect(detail) { onDispose { detail.clear() } }
    LaunchedEffect(image,zoom.scale,zoom.panX,list.firstVisibleItemIndex,list.firstVisibleItemScrollOffset,placement) {
        coordinates?.takeIf { it.isAttached && it.size.width>0 }?.let { c ->
            val bounds=c.boundsInRoot()
            if(bounds.isEmpty) { detail.clear(); return@let }
            val start=c.localToRoot(Offset.Zero)
            val end=c.localToRoot(Offset(c.size.width.toFloat(),0f))
            val a=c.localPositionOf(c.findRootCoordinates(),bounds.topLeft)
            val b=c.localPositionOf(c.findRootCoordinates(),bounds.bottomRight)
            detail.update(image,RectF(a.x*image.width/c.size.width,a.y*image.height/c.size.height,
                b.x*image.width/c.size.width,b.y*image.height/c.size.height),(end.x-start.x)/image.width)
        }
    }
    val paint=remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    Canvas(Modifier.fillMaxSize().clipToBounds().onGloballyPositioned { coordinates=it; placement++ }) {
        @Suppress("UNUSED_VARIABLE") val redraw=revision
        drawIntoCanvas { canvas ->
            val native=canvas.nativeCanvas
            native.save()
            native.scale(size.width/image.width,size.height/image.height)
            native.drawBitmap(image.bitmap,null,RectF(0f,0f,image.width,image.height),paint)
            detail.patch?.let { native.drawBitmap(it.bitmap,null,it.region.bounds(),paint) }
            marks.forEach { MarkPainter.draw(native,it) }
            native.restore()
        }
    }
}
