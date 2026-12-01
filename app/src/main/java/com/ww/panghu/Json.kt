package com.ww.panghu

import org.json.JSONArray
import org.json.JSONObject

/**
 * Avdb 的返回体没有固定 schema，这里做宽松解析：
 * 兼容 {code,data,msg} 包装、Emby 原生 PascalCase 字段和 snake_case 字段。
 */
object Json {
    fun unwrap(any: Any?): Any? {
        var cur = any
        repeat(3) {
            val o = cur as? JSONObject ?: return cur
            if (o.has("data") && !o.isNull("data") && (o.has("code") || o.has("msg") || o.has("message") || o.length() <= 3)) {
                cur = o.get("data")
            } else return cur
        }
        return cur
    }

    fun findList(any: Any?): JSONArray? {
        val v = unwrap(any)
        if (v is JSONArray) return v
        val o = v as? JSONObject ?: return null
        for (k in listOf("items", "Items", "list", "results", "records", "data", "rows")) {
            val a = o.optJSONArray(k); if (a != null) return a
            val inner = o.optJSONObject(k)
            if (inner != null) findList(inner)?.let { return it }
        }
        // 兜底：第一个对象数组
        val it = o.keys()
        while (it.hasNext()) {
            val a = o.optJSONArray(it.next())
            if (a != null && a.length() > 0 && a.opt(0) is JSONObject) return a
        }
        return null
    }

    fun findInt(any: Any?, vararg keys: String): Int? {
        val o = unwrap(any) as? JSONObject ?: return null
        for (k in keys) if (o.has(k) && !o.isNull(k)) {
            val v = o.opt(k)
            if (v is Number) return v.toInt()
            (v as? String)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    fun str(o: JSONObject, vararg keys: String): String? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.opt(k)
            val s = when (v) {
                is String -> v
                is Number, is Boolean -> v.toString()
                else -> null
            }
            if (!s.isNullOrBlank()) return s.trim()
        }
        return null
    }

    /** 从字符串数组 / 对象数组里取名字 */
    fun names(o: JSONObject, vararg keys: String): List<String> {
        for (k in keys) {
            val a = o.optJSONArray(k) ?: continue
            val out = mutableListOf<String>()
            for (i in 0 until a.length()) {
                when (val e = a.opt(i)) {
                    is String -> if (e.isNotBlank()) out += e
                    is JSONObject -> str(e, "Name", "name", "title", "label", "value")?.let { out += it }
                }
            }
            if (out.isNotEmpty()) return out.distinct()
        }
        return emptyList()
    }

    /** 递归找第一个看起来是图片地址的字段 */
    fun findImage(o: JSONObject, depth: Int = 0): String? {
        val pri = listOf(
            "thumb", "thumb_url", "thumbUrl", "Thumb", "backdrop", "backdrop_url", "image", "image_url", "imageUrl",
            "cover", "cover_url", "coverUrl", "poster", "poster_url", "posterUrl", "primary", "primary_url", "img", "pic"
        )
        for (k in pri) {
            val s = o.optString(k, "")
            if (looksLikeImage(s)) return s
            val inner = o.optJSONObject(k)
            if (inner != null) str(inner, "url", "src", "href")?.let { if (looksLikeImage(it)) return it }
        }
        if (depth > 1) return null
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = o.opt(k)
            if (v is String && (k.contains("image", true) || k.contains("thumb", true) || k.contains("cover", true) || k.contains("poster", true)) && looksLikeImage(v)) return v
            if (v is JSONObject) findImage(v, depth + 1)?.let { return it }
        }
        return null
    }

    private fun looksLikeImage(s: String?): Boolean {
        if (s.isNullOrBlank()) return false
        return s.startsWith("http") || s.startsWith("/")
    }
}
