package com.ww.panghu

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

class MediaAdapter(
    private val api: Api,
    private val onOpen: (MediaItem) -> Unit,
    private val onPlay: (MediaItem) -> Unit,
) : RecyclerView.Adapter<MediaAdapter.VH>() {

    val items = mutableListOf<MediaItem>()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val cover: ImageView = v.findViewById(R.id.cover)
        val play: View = v.findViewById(R.id.play)
        val code: TextView = v.findViewById(R.id.code)
        val rating: TextView = v.findViewById(R.id.rating)
        val title: TextView = v.findViewById(R.id.title)
        val meta: TextView = v.findViewById(R.id.meta)
        val actors: TextView = v.findViewById(R.id.actors)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int) =
        VH(LayoutInflater.from(p.context).inflate(R.layout.item_media, p, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val it = items[pos]
        h.cover.load(api.coverFor(it)) {
            placeholder(R.drawable.bg_cover_placeholder)
            error(R.drawable.bg_cover_placeholder)
        }
        h.code.text = it.code ?: ""
        h.code.visibility = if (it.code.isNullOrBlank()) View.GONE else View.VISIBLE
        h.rating.text = it.rating?.let { r -> "★ " + (r.toDoubleOrNull()?.let { d -> String.format("%.1f", d) } ?: r) } ?: ""
        h.rating.visibility = if (it.rating.isNullOrBlank()) View.GONE else View.VISIBLE
        h.title.text = it.title
        h.meta.text = listOfNotNull(it.year, it.resolution, it.format?.uppercase()).joinToString(" · ")
        h.meta.visibility = if (h.meta.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        h.actors.text = it.actors.take(4).joinToString("  ")
        h.actors.visibility = if (it.actors.isEmpty()) View.GONE else View.VISIBLE
        h.itemView.setOnClickListener { _ -> onOpen(it) }
        h.play.setOnClickListener { _ -> onPlay(it) }
    }
}
