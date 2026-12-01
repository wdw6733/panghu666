package com.ww.panghu

import org.json.JSONObject

data class MediaItem(
    val id: String,
    val title: String,
    val code: String?,
    val year: String?,
    val resolution: String?,
    val format: String?,
    val rating: String?,
    val actors: List<String>,
    val image: String?,
)

data class MediaDetail(
    val item: MediaItem,
    val overview: String?,
    val genres: List<String>,
    val tags: List<String>,
    val studios: List<String>,
    val premiere: String?,
    val runtimeMin: Int?,
    val stills: List<String>,
    val favorite: Boolean?,
    val raw: String,
)

object Parse {
    private val CODE_RE = Regex("""\b([A-Za-z]{2,6}-?\d{2,5}[A-Za-z]?)\b""")

    fun item(o: JSONObject): MediaItem? {
        val id = Json.str(o, "Id", "id", "emby_item_id", "embyItemId", "item_id", "itemId") ?: return null
        val title = Json.str(o, "Name", "name", "title", "Title", "OriginalTitle", "file_name") ?: id
        val code = Json.str(o, "number", "code", "num", "ProductionCode", "product_code", "av_number")
            ?: CODE_RE.find(title)?.value?.uppercase()
        val year = Json.str(o, "ProductionYear", "year", "production_year")
            ?: Json.str(o, "PremiereDate", "release_date", "premiere_date")?.take(4)
        val res = Json.str(o, "resolution", "Resolution", "resolution_label")
        val fmt = Json.str(o, "Container", "container", "media_format", "format")
        val rating = Json.str(o, "javdb_rating", "rating", "CommunityRating", "community_rating")
        val actors = Json.names(o, "People", "people", "actors", "Actors", "actor_names", "performers")
        return MediaItem(id, title, code, year, res, fmt, rating, actors, Json.findImage(o))
    }

    fun detail(root: Any?, raw: String, fallbackId: String): MediaDetail {
        val un = Json.unwrap(root)
        val o = (un as? JSONObject)?.let { it.optJSONObject("item") ?: it.optJSONObject("Item") ?: it } ?: JSONObject()
        val base = item(o) ?: MediaItem(fallbackId, Json.str(o, "Name", "title") ?: fallbackId, null, null, null, null, null, emptyList(), Json.findImage(o))
        val runtimeTicks = o.optLong("RunTimeTicks", 0L)
        val runtime = if (runtimeTicks > 0) (runtimeTicks / 600_000_000L).toInt() else Json.findInt(o, "runtime", "duration_min")
        val stills = mutableListOf<String>()
        for (k in listOf("stills", "images", "backdrops", "BackdropUrls", "preview_images", "gallery")) {
            val a = o.optJSONArray(k) ?: continue
            for (i in 0 until a.length()) {
                val e = a.opt(i)
                val s = if (e is String) e else (e as? JSONObject)?.let { Json.str(it, "url", "src", "thumb", "image") }
                if (!s.isNullOrBlank()) stills += s
            }
        }
        val fav = when {
            o.optJSONObject("UserData")?.has("IsFavorite") == true -> o.optJSONObject("UserData")!!.optBoolean("IsFavorite")
            o.has("is_favorite") -> o.optBoolean("is_favorite")
            o.has("favorite") -> o.optBoolean("favorite")
            else -> null
        }
        return MediaDetail(
            item = base,
            overview = Json.str(o, "Overview", "overview", "plot", "description", "summary"),
            genres = Json.names(o, "Genres", "genres", "GenreItems"),
            tags = Json.names(o, "Tags", "tags", "TagItems"),
            studios = Json.names(o, "Studios", "studios", "makers"),
            premiere = Json.str(o, "PremiereDate", "release_date", "premiere_date")?.take(10),
            runtimeMin = runtime,
            stills = stills.distinct(),
            favorite = fav,
            raw = raw,
        )
    }
}
