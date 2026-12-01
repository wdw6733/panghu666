package com.ww.panghu

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {
    private lateinit var api: Api
    private var lastRaw: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        api = Api.get(this)
        if (api.store.isLoggedIn) { goMain(); return }
        setContentView(R.layout.activity_login)

        val server = findViewById<TextInputEditText>(R.id.server)
        val user = findViewById<TextInputEditText>(R.id.username)
        val pass = findViewById<TextInputEditText>(R.id.password)
        val key = findViewById<TextInputEditText>(R.id.apiKey)
        val userBox = findViewById<View>(R.id.userBox)
        val keyBox = findViewById<TextInputLayout>(R.id.keyLayout)
        val mode = findViewById<MaterialButtonToggleGroup>(R.id.modeGroup)
        val btn = findViewById<MaterialButton>(R.id.loginBtn)
        val err = findViewById<android.widget.TextView>(R.id.error)

        api.store.server?.let { server.setText(it) }
        api.store.username?.let { user.setText(it) }

        mode.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val useKey = id == R.id.modeKey
            userBox.visibility = if (useKey) View.GONE else View.VISIBLE
            keyBox.visibility = if (useKey) View.VISIBLE else View.GONE
        }
        err.setOnLongClickListener { Ui.showRaw(this, "原始返回", lastRaw); true }

        btn.setOnClickListener {
            val s = server.text?.toString().orEmpty()
            if (s.isBlank()) { err.text = "请填写服务器地址"; return@setOnClickListener }
            err.text = ""
            btn.isEnabled = false; btn.text = "登录中…"
            lifecycleScope.launch {
                try {
                    if (mode.checkedButtonId == R.id.modeKey) {
                        api.loginWithKey(s, key.text?.toString().orEmpty())
                        goMain()
                    } else {
                        val u = user.text?.toString().orEmpty()
                        api.store.username = u
                        when (val r = api.login(s, u, pass.text?.toString().orEmpty())) {
                            LoginResult.Ok -> goMain()
                            is LoginResult.NeedOtp -> askOtp(r.otpToken)
                        }
                    }
                } catch (e: ApiException) {
                    lastRaw = e.raw; err.text = e.message + if (e.raw != null) "\n（长按查看原始返回）" else ""
                } catch (e: Exception) {
                    err.text = "连接失败：${e.message}\n请确认手机网络支持 IPv6、地址和端口正确"
                } finally {
                    btn.isEnabled = true; btn.text = "登录"
                }
            }
        }
    }

    private fun askOtp(token: String) {
        val input = EditText(this).apply { hint = "6 位验证码，或恢复码"; setPadding(56, 32, 56, 32) }
        MaterialAlertDialogBuilder(this)
            .setTitle("两步验证")
            .setView(input)
            .setPositiveButton("确定") { _, _ ->
                val c = input.text.toString().trim()
                lifecycleScope.launch {
                    try {
                        when (val r = api.login2fa(token, c, isRecovery = c.length > 8)) {
                            LoginResult.Ok -> goMain()
                            is LoginResult.NeedOtp -> askOtp(r.otpToken)
                        }
                    } catch (e: Exception) { Ui.toast(this@LoginActivity, "验证失败：${e.message}") }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun goMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
