package com.ww.panghu

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var api: Api
    private lateinit var adapter: MediaAdapter
    private lateinit var swipe: SwipeRefreshLayout
    private lateinit var empty: TextView
    private lateinit var footer: TextView

    private var page = 1
    private var hasMore = true
    private var loading: Job? = null
    private var keyword: String? = null
    private var sortBy = "date_created"
    private var sortOrder = "desc"
    private var lastRaw: String? = null
    private var total: Int? = null

    // 来自详情页的筛选
    private var fTag: String? = null
    private var fActor: String? = null
    private var fYear: String? = null
    private var fGenre: String? = null

    private val sorts = listOf(
        "date_created" to "最新入库", "premiere_date" to "发行日期", "play_count" to "播放次数",
        "file_name" to "文件名", "size" to "大小", "bitrate" to "码率",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = Api.get(this)
        if (!api.store.isLoggedIn) { startActivity(Intent(this, LoginActivity::class.java)); finish(); return }
        setContentView(R.layout.activity_main)

        fTag = intent.getStringExtra(EXTRA_TAG)
        fActor = intent.getStringExtra(EXTRA_ACTOR)
        fYear = intent.getStringExtra(EXTRA_YEAR)
        fGenre = intent.getStringExtra(EXTRA_GENRE)
        val filtered = listOf(fTag, fActor, fYear, fGenre).any { !it.isNullOrBlank() }

        val bar = findViewById<MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(bar)
        if (filtered) {
            supportActionBar?.title = listOfNotNull(fActor, fTag, fGenre, fYear).joinToString(" · ")
            supportActionBar?.setDisplayHomeAsUpEnabled(true)
        }

        swipe = findViewById(R.id.swipe)
        empty = findViewById(R.id.empty)
        footer = findViewById(R.id.footer)
        empty.setOnClickListener { if (lastRaw != null) Ui.showRaw(this, "片库接口原始返回", lastRaw) else reload() }

        val chips = findViewById<ChipGroup>(R.id.sortChips)
        sorts.forEachIndexed { i, (key, label) ->
            val c = layoutInflater.inflate(R.layout.chip_sort, chips, false) as Chip
            c.id = View.generateViewId()
            c.text = label
            c.tag = key
            c.isChecked = i == 0
            c.setOnClickListener {
                if (sortBy == key) sortOrder = if (sortOrder == "desc") "asc" else "desc" else { sortBy = key; sortOrder = if (key == "file_name") "asc" else "desc" }
                updateChipLabels(chips)
                reload()
            }
            chips.addView(c)
        }
        updateChipLabels(chips)

        adapter = MediaAdapter(api,
            onOpen = { startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, it.id).putExtra(DetailActivity.EXTRA_TITLE, it.title)) },
            onPlay = { PlayerActivity.start(this, it.id, it.title) })
        val rv = findViewById<RecyclerView>(R.id.list)
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val span = maxOf(2, (widthDp / 190).toInt())
        val lm = GridLayoutManager(this, span)
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && hasMore && loading?.isActive != true && lm.findLastVisibleItemPosition() >= adapter.itemCount - span * 3) load(false)
            }
        })
        swipe.setOnRefreshListener { reload() }
        reload()
    }

    private fun updateChipLabels(group: ChipGroup) {
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i) as Chip
            val label = sorts.first { it.first == c.tag }.second
            val on = c.tag == sortBy
            c.isChecked = on
            c.text = if (on) label + if (sortOrder == "desc") " ↓" else " ↑" else label
        }
    }

    private fun reload() {
        loading?.cancel()
        page = 1; hasMore = true
        adapter.items.clear(); adapter.notifyDataSetChanged()
        load(true)
    }

    private fun load(first: Boolean) {
        loading = lifecycleScope.launch {
            if (first) swipe.isRefreshing = true
            footer.visibility = if (first) View.GONE else View.VISIBLE
            footer.text = "加载中…"
            try {
                val r = api.library(page, 30, sortBy, sortOrder, keyword, fTag, fActor, fYear, fGenre)
                lastRaw = r.raw
                total = r.total ?: total
                val start = adapter.items.size
                val newOnes = r.items.filter { n -> adapter.items.none { it.id == n.id } }
                adapter.items.addAll(newOnes)
                adapter.notifyItemRangeInserted(start, newOnes.size)
                hasMore = newOnes.isNotEmpty() && (total == null || adapter.items.size < total!!)
                page++
                if (adapter.items.isEmpty()) {
                    empty.visibility = View.VISIBLE
                    empty.text = if (!r.listFound || (r.items.isEmpty() && (r.total ?: 0) > 0))
                        "没解析出影片，点这里查看接口原始返回\n（复制发给 Hark 我来适配）" else "这里还没有影片"
                } else empty.visibility = View.GONE
                footer.text = if (hasMore) "" else "共 ${adapter.items.size} 部"
                footer.visibility = if (!hasMore && adapter.items.isNotEmpty()) View.VISIBLE else View.GONE
                if (page == 2 && total != null && keyword == null) supportActionBar?.subtitle = "$total 部"
            } catch (e: ApiException) {
                if (e.code == 401) { logout(); return@launch }
                lastRaw = e.raw
                showError("加载失败：${e.message}")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                showError("连接失败：${e.message}\n手机需在 IPv6 网络下才能访问你的服务器，下拉重试")
            } finally {
                swipe.isRefreshing = false
            }
        }
    }

    private fun showError(msg: String) {
        if (adapter.items.isEmpty()) { empty.visibility = View.VISIBLE; empty.text = msg }
        else { footer.visibility = View.VISIBLE; footer.text = msg }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        val sv = menu.findItem(R.id.action_search).actionView as SearchView
        sv.queryHint = "标题、番号、演员"
        sv.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(q: String?): Boolean { keyword = q?.trim()?.ifEmpty { null }; reload(); sv.clearFocus(); return true }
            override fun onQueryTextChange(q: String?): Boolean { if (q.isNullOrEmpty() && keyword != null) { keyword = null; reload() }; return true }
        })
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.action_mode -> pickPlayMode()
            R.id.action_raw -> Ui.showRaw(this, "片库接口原始返回", lastRaw)
            R.id.action_logout -> MaterialAlertDialogBuilder(this).setMessage("退出登录？本机保存的令牌会被清除。")
                .setPositiveButton("退出") { _, _ -> logout() }.setNegativeButton("取消", null).show()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun pickPlayMode() {
        val keys = arrayOf("auto", "direct", "hls")
        val labels = arrayOf("自动（先原画，失败转兼容）", "原画（直连原始码流）", "兼容（服务端转码 HLS）")
        MaterialAlertDialogBuilder(this).setTitle("播放模式")
            .setSingleChoiceItems(labels, keys.indexOf(api.store.playMode).coerceAtLeast(0)) { d, i -> api.store.playMode = keys[i]; d.dismiss() }
            .show()
    }

    private fun logout() {
        api.store.logout()
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_TAG = "tag"; const val EXTRA_ACTOR = "actor"; const val EXTRA_YEAR = "year"; const val EXTRA_GENRE = "genre"
    }
}
