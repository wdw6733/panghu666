package com.ww.panghu

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import coil.load
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch

class DetailActivity : AppCompatActivity() {
    private lateinit var api: Api
    private lateinit var id: String
    private var detail: MediaDetail? = null
    private var fav: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        api = Api.get(this)
        id = intent.getStringExtra(EXTRA_ID) ?: run { finish(); return }
        val bar = findViewById<MaterialToolbar>(R.id.toolbar)
        bar.setNavigationOnClickListener { finish() }
        bar.inflateMenu(R.menu.detail)
        bar.setOnMenuItemClickListener {
            if (it.itemId == R.id.action_raw) Ui.showRaw(this, "详情接口原始返回", detail?.raw); true
        }
        findViewById<TextView>(R.id.title).text = intent.getStringExtra(EXTRA_TITLE) ?: ""

        findViewById<MaterialButton>(R.id.playBtn).setOnClickListener { PlayerActivity.start(this, id, currentTitle(), null) }
        findViewById<MaterialButton>(R.id.playHlsBtn).setOnClickListener { PlayerActivity.start(this, id, currentTitle(), "hls") }
        findViewById<MaterialButton>(R.id.favBtn).setOnClickListener { toggleFav() }
        findViewById<View>(R.id.backdrop).setOnClickListener { PlayerActivity.start(this, id, currentTitle(), null) }
        load()
    }

    private fun currentTitle() = detail?.item?.title ?: intent.getStringExtra(EXTRA_TITLE) ?: ""

    private fun load() = lifecycleScope.launch {
        val status = findViewById<TextView>(R.id.status)
        status.visibility = View.VISIBLE; status.text = "加载中…"
        try {
            val d = api.detail(id)
            detail = d
            bind(d)
            status.visibility = View.GONE
            fav = d.favorite ?: api.isFavorite(id)
            renderFav()
        } catch (e: Exception) {
            status.text = "详情加载失败：${e.message}\n仍可直接点播放"
        }
    }

    private fun bind(d: MediaDetail) {
        val it = d.item
        findViewById<ImageView>(R.id.backdrop).load(api.coverFor(it)) { placeholder(R.drawable.bg_cover_placeholder); error(R.drawable.bg_cover_placeholder) }
        findViewById<TextView>(R.id.title).text = it.title
        val meta = listOfNotNull(
            it.code, d.premiere ?: it.year, d.runtimeMin?.let { m -> "$m 分钟" }, it.resolution, it.format?.uppercase(),
            it.rating?.let { r -> "★ $r" },
        ).joinToString("  ·  ")
        findViewById<TextView>(R.id.meta).text = meta
        findViewById<TextView>(R.id.overview).apply {
            text = d.overview ?: ""; visibility = if (d.overview.isNullOrBlank()) View.GONE else View.VISIBLE
            setOnClickListener { maxLines = if (maxLines == 4) Int.MAX_VALUE else 4 }
        }
        fill(R.id.actorsLabel, R.id.actors, it.actors) { v -> MainActivity.EXTRA_ACTOR to v }
        fill(R.id.genresLabel, R.id.genres, d.genres) { v -> MainActivity.EXTRA_GENRE to v }
        fill(R.id.tagsLabel, R.id.tags, d.tags) { v -> MainActivity.EXTRA_TAG to v }
        fill(R.id.studiosLabel, R.id.studios, d.studios, null)

        val box = findViewById<LinearLayout>(R.id.stills)
        box.removeAllViews()
        val urls = d.stills.mapNotNull { s -> api.abs(s) }
        findViewById<View>(R.id.stillsLabel).visibility = if (urls.isEmpty()) View.GONE else View.VISIBLE
        findViewById<View>(R.id.stillsScroll).visibility = if (urls.isEmpty()) View.GONE else View.VISIBLE
        urls.take(30).forEach { u ->
            val iv = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@DetailActivity, 200), Ui.dp(this@DetailActivity, 120)).apply { marginEnd = Ui.dp(this@DetailActivity, 8) }
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                setBackgroundResource(R.drawable.bg_cover_placeholder)
            }
            iv.load(u)
            box.addView(iv)
        }
    }

    private fun fill(labelId: Int, groupId: Int, values: List<String>, filter: ((String) -> Pair<String, String>)?) {
        val group = findViewById<ChipGroup>(groupId)
        group.removeAllViews()
        findViewById<View>(labelId).visibility = if (values.isEmpty()) View.GONE else View.VISIBLE
        group.visibility = if (values.isEmpty()) View.GONE else View.VISIBLE
        values.forEach { v ->
            val c = layoutInflater.inflate(R.layout.chip_tag, group, false) as Chip
            c.text = v
            if (filter != null) c.setOnClickListener {
                val (k, value) = filter(v)
                startActivity(Intent(this, MainActivity::class.java).putExtra(k, value))
            }
            group.addView(c)
        }
    }

    private fun renderFav() {
        val b = findViewById<MaterialButton>(R.id.favBtn)
        when (fav) {
            true -> { b.text = "已收藏"; b.setIconResource(R.drawable.ic_heart_filled) }
            else -> { b.text = "收藏"; b.setIconResource(R.drawable.ic_heart) }
        }
    }

    private fun toggleFav() = lifecycleScope.launch {
        val target = fav != true
        try {
            api.setFavorite(id, target)
            fav = api.isFavorite(id) ?: target
            renderFav()
            Ui.toast(this@DetailActivity, if (fav == true) "已收藏" else "已取消收藏")
        } catch (e: Exception) { Ui.toast(this@DetailActivity, "操作失败：${e.message}") }
    }

    companion object { const val EXTRA_ID = "id"; const val EXTRA_TITLE = "title" }
}
