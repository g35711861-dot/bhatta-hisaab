package com.manish.bhattahisaab

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.text.SimpleDateFormat
import java.util.Locale

data class ParsedEntry(
    var amount: Double = 0.0,
    var name: String = "",
    var date: String = "",
    var rawText: String = "",
    var guessType: String = "भट्ठा खर्च" // भट्ठा खर्च | रोज़ खर्च | पैसा आया | पैसा गया
)

/** Photo से हिसाब पढ़ना (ML Kit on-device, Hindi + English) और रकम/नाम/तारीख निकालना। */
object Ocr {
    fun recognize(ctx: Context, uri: Uri, done: (ParsedEntry?, String?) -> Unit) {
        val image = try { InputImage.fromFilePath(ctx, uri) }
        catch (e: Exception) { done(null, "Photo नहीं खुली"); return }
        val deva = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        deva.process(image)
            .addOnSuccessListener { result ->
                val text = result.text.trim()
                if (text.length >= 3) done(parse(text), null)
                else latin(ctx, image, done)
            }
            .addOnFailureListener { latin(ctx, image, done) }
    }

    private fun latin(ctx: Context, image: InputImage, done: (ParsedEntry?, String?) -> Unit) {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        client.process(image)
            .addOnSuccessListener { r ->
                val t = r.text.trim()
                if (t.isEmpty()) done(null, "Photo में लिखा कुछ नहीं पढ़ा गया — साफ़ photo लो")
                else done(parse(t), null)
            }
            .addOnFailureListener { e -> done(null, "Photo नहीं पढ़ी गई: ${e.message}") }
    }

    fun normalizeDigits(s: String): String {
        val deva = "०१२३४५६७८९"
        return s.map { c -> val i = deva.indexOf(c); if (i >= 0) ('0' + i) else c }.joinToString("")
    }

    fun parse(raw: String): ParsedEntry {
        val text = normalizeDigits(raw)
        val p = ParsedEntry(rawText = raw.trim())

        // तारीख: 12/03/2026, 12-03-26, 2026-03-12
        val datePatterns = listOf(
            Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})"""),
            Regex("""(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})"""),
            Regex("""(\d{1,2})[-/.](\d{1,2})[-/.](\d{2})(?!\d)""")
        )
        for ((idx, rx) in datePatterns.withIndex()) {
            val m = rx.find(text) ?: continue
            val (a, b, c) = m.destructured
            val (y, mo, d) = when (idx) {
                0 -> Triple(a.toInt(), b.toInt(), c.toInt())
                1 -> Triple(c.toInt(), b.toInt(), a.toInt())
                else -> Triple(2000 + c.toInt(), b.toInt(), a.toInt())
            }
            if (mo in 1..12 && d in 1..31 && y in 2020..2035) {
                p.date = String.format(Locale.US, "%04d-%02d-%02d", y, mo, d); break
            }
        }
        if (p.date.isEmpty()) p.date = Fmt.today()

        // रकम: ₹ / Rs / रुपये के पास वाली सबसे बड़ी, वरना सबसे बड़ी संख्या (तारीख/मोबाइल छोड़कर)
        val amounts = mutableListOf<Double>()
        val moneyRx = Regex("""(?:₹|Rs\.?|रुपये|रुपया|रु\.?)\s*([\d,]+(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
        moneyRx.findAll(text).forEach { it.groupValues[1].replace(",", "").toDoubleOrNull()?.let { v -> amounts.add(v) } }
        if (amounts.isEmpty()) {
            Regex("""(?<!\d)([\d,]{2,}(?:\.\d{1,2})?)(?!\d)""").findAll(text).forEach { m ->
                val v = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return@forEach
                if (v in 1.0..9999999.0 && m.groupValues[1].replace(",", "").length < 10) amounts.add(v)
            }
        }
        // "कुल/total" वाली line की रकम को प्राथमिकता
        val totalLine = text.lines().firstOrNull { it.contains("कुल") || it.lowercase().contains("total") }
        val totalAmt = totalLine?.let { Regex("""([\d,]+(?:\.\d{1,2})?)""").findAll(it)
            .mapNotNull { m -> m.groupValues[1].replace(",", "").toDoubleOrNull() }.maxOrNull() }
        p.amount = totalAmt ?: amounts.maxOrNull() ?: 0.0

        // नाम: पहली ऐसी line जिसमें अक्षर हों, रकम/तारीख न हो
        p.name = text.lines().map { it.trim() }.firstOrNull { line ->
            line.length in 3..40 && line.any { it.isLetter() } &&
                !line.contains("कुल") && !line.lowercase().contains("total") &&
                !line.contains("₹") && line.count { it.isDigit() } <= 2
        } ?: ""

        // प्रकार का अंदाज़ा
        val low = text.lowercase()
        p.guessType = when {
            listOf("कोयला", "मिट्टी", "बालू", "राख", "छाई", "लकड़ी", "डीज़ल", "diesel", "tractor", "ट्रैक्टर", "भट्ठा", "ईंट").any { low.contains(it) } -> "भट्ठा खर्च"
            listOf("मिला", "आया", "received", "जमा").any { low.contains(it) } -> "पैसा आया"
            listOf("भेजा", "दिया", "paid", "payment").any { low.contains(it) } -> "पैसा गया"
            else -> "भट्ठा खर्च"
        }
        return p
    }

    /** आवाज़ से बोली रकम: "पाँच सौ रुपये कोयला" / "500 रुपये" */
    fun parseSpoken(raw: String): ParsedEntry {
        val p = parse(raw)
        if (p.amount == 0.0) {
            val words = mapOf(
                "एक" to 1.0, "दो" to 2.0, "तीन" to 3.0, "चार" to 4.0, "पाँच" to 5.0, "पांच" to 5.0,
                "छह" to 6.0, "सात" to 7.0, "आठ" to 8.0, "नौ" to 9.0, "दस" to 10.0,
                "बीस" to 20.0, "पचास" to 50.0, "सौ" to 100.0, "हज़ार" to 1000.0, "हजार" to 1000.0,
                "लाख" to 100000.0
            )
            var total = 0.0; var current = 0.0
            for (w in raw.split(Regex("\\s+"))) {
                val v = words[w.trim()] ?: continue
                if (v >= 100) { current = (if (current == 0.0) 1.0 else current) * v; total += current; current = 0.0 }
                else current += v
            }
            p.amount = total + current
        }
        if (p.name.isEmpty()) p.name = raw.take(40)
        return p
    }
}
