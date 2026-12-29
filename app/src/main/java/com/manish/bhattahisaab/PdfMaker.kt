package com.manish.bhattahisaab

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/** सुंदर Hindi PDF बनाना, share करना और phone (Downloads) में save करना। */
object PdfMaker {
    data class Section(val heading: String, val lines: List<String>)

    fun build(ctx: Context, title: String, subtitle: String, sections: List<Section>): File {
        val pageW = 595; val pageH = 842; val margin = 42
        val doc = PdfDocument()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
        var canvas = page.canvas
        var y = 0f

        val orange = Color.parseColor("#E8641B")
        val dark = Color.parseColor("#1C1005")
        val grey = Color.parseColor("#6B543E")

        fun paint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        fun newPage() {
            // footer
            val fp = paint(9f, grey)
            canvas.drawText("भट्ठा हिसाब • पेज $pageNo", margin.toFloat(), (pageH - 24).toFloat(), fp)
            doc.finishPage(page); pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            canvas = page.canvas; y = margin.toFloat()
        }
        fun drawWrapped(text: String, p: TextPaint, indent: Float = 0f, gap: Float = 4f) {
            val width = (pageW - margin * 2 - indent).toInt()
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1.05f).build()
            if (y + layout.height > pageH - 48) newPage()
            canvas.save(); canvas.translate(margin + indent, y); layout.draw(canvas); canvas.restore()
            y += layout.height + gap
        }

        // Header band
        val band = Paint().apply { color = orange }
        canvas.drawRect(0f, 0f, pageW.toFloat(), 92f, band)
        val tp = paint(24f, Color.WHITE, true)
        canvas.drawText(title.take(42), margin.toFloat(), 44f, tp)
        canvas.drawText(subtitle.take(70), margin.toFloat(), 70f, paint(12.5f, Color.parseColor("#FFE4C7")))
        y = 118f

        for (sec in sections) {
            if (y > pageH - 110) newPage()
            drawWrapped(sec.heading, paint(16f, orange, true), gap = 6f)
            // divider
            val dp = Paint().apply { color = Color.parseColor("#F3C79B"); strokeWidth = 1.6f }
            canvas.drawLine(margin.toFloat(), y, (pageW - margin).toFloat(), y, dp); y += 8f
            if (sec.lines.isEmpty()) drawWrapped("— कोई entry नहीं —", paint(12.5f, grey))
            for (line in sec.lines) {
                val bold = line.startsWith("**")
                drawWrapped(line.removePrefix("**"), paint(12.5f, dark, bold), gap = 3f)
            }
            y += 14f
        }
        val fp = paint(9f, grey)
        canvas.drawText("भट्ठा हिसाब • पेज $pageNo", margin.toFloat(), (pageH - 24).toFloat(), fp)
        doc.finishPage(page)

        val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
        val safe = title.replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').ifEmpty { "hisaab" }
        val file = File(dir, "$safe-${System.currentTimeMillis() / 1000}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun share(ctx: Context, file: File, mime: String = "application/pdf") {
        val uri: Uri = FileProvider.getUriForFile(ctx, "com.manish.bhattahisaab.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "हिसाब share करो"))
    }

    /** Downloads/BhattaHisaab में save. लौटाता है दिखाने वाला path, या null. */
    fun saveToDownloads(ctx: Context, file: File, displayName: String, mime: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BhattaHisaab")
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                ctx.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: return null
                "Downloads/BhattaHisaab/$displayName"
            } else {
                val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "BhattaHisaab").apply { mkdirs() }
                val out = File(dir, displayName); file.copyTo(out, overwrite = true); out.absolutePath
            }
        } catch (e: Exception) { null }
    }

    fun saveTextToDownloads(ctx: Context, text: String, displayName: String, mime: String): String? {
        val tmp = File(File(ctx.cacheDir, "shared").apply { mkdirs() }, displayName)
        tmp.writeText(text, Charsets.UTF_8)
        return saveToDownloads(ctx, tmp, displayName, mime)
    }
}
