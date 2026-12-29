package com.manish.bhattahisaab

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object Fmt {
    private val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun today(): String = df.format(Calendar.getInstance().time)
    fun monthOf(date: String): String = if (date.length >= 7) date.substring(0, 7) else date
    fun thisMonth(): String = monthOf(today())
    fun daysAgo(n: Int): String {
        val c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, -n); return df.format(c.time)
    }
    fun pretty(date: String): String {
        return try {
            val d = df.parse(date) ?: return date
            SimpleDateFormat("d MMM yyyy", Locale("hi", "IN")).format(d)
        } catch (e: Exception) { date }
    }
    fun money(v: Double): String {
        val neg = v < 0; val a = kotlin.math.abs(v)
        val s = if (a == a.toLong().toDouble()) String.format(Locale("en", "IN"), "%,d", a.toLong())
        else String.format(Locale("en", "IN"), "%,.2f", a)
        return (if (neg) "-₹" else "₹") + s
    }
    fun num(v: Double): String =
        if (v == v.toLong().toDouble()) String.format(Locale("en", "IN"), "%,d", v.toLong())
        else String.format(Locale("en", "IN"), "%,.1f", v)
}

class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("bhatta", Context.MODE_PRIVATE)

    fun arr(key: String): JSONArray {
        return try { JSONArray(prefs.getString(key, "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
    }
    fun saveArr(key: String, a: JSONArray) { prefs.edit().putString(key, a.toString()).apply() }
    fun list(key: String): MutableList<JSONObject> {
        val a = arr(key); val out = mutableListOf<JSONObject>()
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { out.add(it) }
        return out
    }
    fun saveList(key: String, l: List<JSONObject>) {
        val a = JSONArray(); l.forEach { a.put(it) }; saveArr(key, a)
    }
    fun add(key: String, o: JSONObject) {
        if (!o.has("id")) o.put("id", System.currentTimeMillis().toString() + (0..999).random())
        val l = list(key); l.add(o); saveList(key, l)
    }
    fun update(key: String, o: JSONObject) {
        val l = list(key); val id = o.optString("id")
        val i = l.indexOfFirst { it.optString("id") == id }
        if (i >= 0) l[i] = o else l.add(o)
        saveList(key, l)
    }
    fun delete(key: String, id: String) { saveList(key, list(key).filter { it.optString("id") != id }) }

    fun getStr(k: String, d: String = ""): String = prefs.getString(k, d) ?: d
    fun putStr(k: String, v: String) { prefs.edit().putString(k, v).apply() }
    fun getBool(k: String, d: Boolean): Boolean = prefs.getBoolean(k, d)
    fun putBool(k: String, v: Boolean) { prefs.edit().putBoolean(k, v).apply() }
    fun getNum(k: String, d: Double): Double = prefs.getString(k, null)?.toDoubleOrNull() ?: d
    fun putNum(k: String, v: Double) { putStr(k, v.toString()) }

    fun exportJson(): String {
        val o = JSONObject()
        for (k in KEYS) o.put(k, arr(k))
        val s = JSONObject()
        for (k in SETTINGS) prefs.getString(k, null)?.let { s.put(k, it) }
        o.put("_settings", s)
        return o.toString(2)
    }
    fun isEmptyData(): Boolean = KEYS.all { arr(it).length() == 0 }
    fun entryCount(): Int = KEYS.sumOf { arr(it).length() }
    fun importJson(text: String): Boolean {
        return try {
            val o = JSONObject(text)
            if (KEYS.none { o.optJSONArray(it) != null }) return false
            for (k in KEYS) if (o.has(k)) saveArr(k, o.optJSONArray(k) ?: JSONArray())
            o.optJSONObject("_settings")?.let { s ->
                val it = s.keys(); while (it.hasNext()) { val k = it.next(); putStr(k, s.optString(k)) }
            }
            true
        } catch (e: Exception) { false }
    }
    companion object {
        val KEYS = listOf("workers", "pathai", "attendance", "workerPay", "production", "kilnExp", "personal", "money")
        val SETTINGS = listOf("kilnName", "wageRate", "pin", "ownerName")
    }
}

fun JSONObject.d(k: String): Double = optDouble(k, 0.0)
fun JSONObject.s(k: String): String = optString(k, "")
