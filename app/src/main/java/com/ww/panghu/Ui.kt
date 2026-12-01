package com.ww.panghu

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object Ui {
    fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    /** 显示接口原始返回，方便把内容发给开发者对字段 */
    fun showRaw(ctx: Context, title: String, raw: String?) {
        val text = (raw ?: "（空）").let { if (it.length > 20000) it.take(20000) + "\n…（已截断）" else it }
        val tv = TextView(ctx).apply {
            setTextIsSelectable(true); textSize = 11f; setPadding(48, 24, 48, 24); this.text = text
        }
        MaterialAlertDialogBuilder(ctx)
            .setTitle(title)
            .setView(android.widget.ScrollView(ctx).apply { addView(tv) })
            .setPositiveButton("复制") { _, _ ->
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("raw", text))
                toast(ctx, "已复制")
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
}
