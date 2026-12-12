package com.nivek.paperwork

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/** Stream RGB scanlines into PNG chunks without retaining a whole page bitmap. */
internal class PngWriter(private val output: OutputStream,val width: Int,val height: Int,dpi: Int) {
    private var rows=0
    private val row=ByteArray(1+width*3)
    private fun chunk(type: String,data: ByteArray) {
        val name=type.toByteArray(Charsets.US_ASCII)
        val crc=CRC32().apply { update(name); update(data) }
        DataOutputStream(output).apply { writeInt(data.size); write(name); write(data); writeInt(crc.value.toInt()) }
    }
    private val compressed=object: OutputStream() {
        private val buffer=ByteArrayOutputStream(65536)
        override fun write(value: Int) { buffer.write(value); if(buffer.size()>=65536) flush() }
        override fun write(bytes: ByteArray,offset: Int,length: Int) {
            var position=offset; var remaining=length
            while(remaining>0) {
                val amount=minOf(remaining,65536-buffer.size()); buffer.write(bytes,position,amount)
                position+=amount; remaining-=amount; if(buffer.size()==65536) flush()
            }
        }
        override fun flush() { if(buffer.size()>0) { chunk("IDAT",buffer.toByteArray()); buffer.reset() } }
    }
    private val deflater=Deflater()
    private val stream=DeflaterOutputStream(compressed,deflater,32768)
    init {
        output.write(byteArrayOf(137.toByte(),80,78,71,13,10,26,10))
        fun bytes(block: DataOutputStream.()->Unit)=ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()
        chunk("IHDR",bytes { writeInt(width); writeInt(height); writeByte(8); writeByte(2); writeByte(0); writeByte(0); writeByte(0) })
        val pixelsPerMeter=kotlin.math.round(dpi/0.0254).toInt()
        chunk("pHYs",bytes { writeInt(pixelsPerMeter); writeInt(pixelsPerMeter); writeByte(1) })
    }
    fun row(pixels: IntArray) {
        require(rows<height && pixels.size>=width)
        for(x in 0 until width) {
            val c=pixels[x]; val i=1+x*3
            row[i]=(c ushr 16).toByte(); row[i+1]=(c ushr 8).toByte(); row[i+2]=c.toByte()
        }
        stream.write(row); rows++
    }
    fun finish() { require(rows==height); stream.finish(); compressed.flush(); chunk("IEND",byteArrayOf()) }
    fun dispose() { deflater.end() }
}
