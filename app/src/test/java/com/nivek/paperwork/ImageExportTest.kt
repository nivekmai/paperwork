package com.nivek.paperwork

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.*
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34],shadows=[PreviewRendererShadow::class,PreviewPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageExportTest {
    @Test fun pngScanlinesDecodeWithExactColorsAndResolutionMetadata() {
        val out=ByteArrayOutputStream()
        val png=PngWriter(out,3,2,300)
        try { png.row(intArrayOf(Color.RED,Color.GREEN,Color.BLUE)); png.row(intArrayOf(Color.WHITE,Color.BLACK,Color.YELLOW)); png.finish() }
        finally { png.dispose() }
        val bytes=out.toByteArray()
        val image=BitmapFactory.decodeByteArray(bytes,0,bytes.size)!!
        assertEquals(3,image.width); assertEquals(2,image.height)
        assertEquals(Color.BLUE,image.getPixel(2,0)); assertEquals(Color.YELLOW,image.getPixel(2,1))
        val input=DataInputStream(ByteArrayInputStream(bytes)); input.skipBytes(8)
        var metadata=false
        while(input.available()>0) {
            val length=input.readInt(); val type=ByteArray(4).also(input::readFully).toString(Charsets.US_ASCII)
            val data=ByteArray(length).also(input::readFully); val crc=input.readInt()
            val expected=java.util.zip.CRC32().apply { update(type.toByteArray(Charsets.US_ASCII)); update(data) }
            assertEquals(expected.value.toInt(),crc)
            if(type=="pHYs") { val values=DataInputStream(ByteArrayInputStream(data)); assertEquals(11811,values.readInt()); assertEquals(11811,values.readInt()); assertEquals(1,values.readByte().toInt()); metadata=true }
        }
        assertTrue(metadata); image.recycle()
    }
    @Test fun imageSizeUsesPagePointsWithoutPreviewResolutionCaps() {
        assertEquals(ImageDimensions(10800,7200),imageDimensions(2592f,1728f,300))
        assertEquals(ImageDimensions(21600,14400),imageDimensions(2592f,1728f,600))
        assertThrows(UserInputException::class.java) { imageDimensions(14400f,14400f,600) }
        assertThrows(IllegalArgumentException::class.java) { imageDimensions(612f,792f,0) }
    }
    @Test fun singlePagePngIncludesMarksAcrossStripBoundaries() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val source=File(context.cacheDir,"image-source.pdf").apply { writeText("stand-in PDF renderer") }
        val original=source.readBytes()
        val mark=Mark(page=0,kind="Square",x=20f,y=20f,width=100f,height=200f,color=Color.TRANSPARENT,fill=Color.RED)
        val file=exportPageImages(source,Draft("images","plan.pdf",1,marks=listOf(mark)),listOf(0),150,File(context.cacheDir,"image-test"))
        assertEquals("png",file.extension)
        val image=BitmapFactory.decodeFile(file.path)!!
        assertEquals(1275,image.width); assertEquals(1650,image.height)
        listOf(127,128,255,256,400).forEach { y -> assertEquals("Row $y",Color.RED,image.getPixel(100,y)) }
        assertEquals(Color.WHITE,image.getPixel(800,800)); image.recycle()
        assertArrayEquals(original,source.readBytes())
    }
    @Test fun multiplePagesBecomeOrderedPngEntriesInZip() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val source=File(context.cacheDir,"image-zip-source.pdf").apply { writeText("stand-in PDF renderer") }
        val marks=listOf(0 to Color.RED,2 to Color.BLUE).map { (page,color) -> Mark(page=page,kind="Square",x=20f,y=20f,width=100f,height=100f,color=Color.TRANSPARENT,fill=color) }
        val file=exportPageImages(source,Draft("images","plan.pdf",3,marks=marks),listOf(2,0),150,File(context.cacheDir,"image-test"))
        ZipFile(file).use { zip ->
            val entries=zip.entries().toList()
            assertEquals(listOf("001-page-003.png","002-page-001.png"),entries.map { it.name })
            entries.forEachIndexed { index,entry ->
                val image=zip.getInputStream(entry).use { BitmapFactory.decodeStream(it) }!!
                assertEquals(if(index==0) Color.BLUE else Color.RED,image.getPixel(100,100)); image.recycle()
            }
        }
    }
}
