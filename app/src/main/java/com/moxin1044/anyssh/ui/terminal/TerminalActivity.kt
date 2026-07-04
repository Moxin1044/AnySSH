package com.moxin1044.anyssh.ui.terminal

import android.graphics.PorterDuff
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.databinding.ActivityTerminalBinding
import com.moxin1044.anyssh.ssh.SshManager
import com.moxin1044.anyssh.terminal.AnsiParser
import com.moxin1044.anyssh.terminal.TerminalBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 交互式终端会话：连接主机 → 启动 Shell → 渲染到 TerminalView。
 */
class TerminalActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTerminalBinding
    private var shell: com.moxin1044.anyssh.ssh.ShellSession? = null
    private lateinit var parser: AnsiParser

    /** 特殊按键栏（Ctrl 修饰键状态） */
    private var ctrlOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTerminalBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.statusBarColor = ContextCompat.getColor(this, R.color.terminal_bg)

        val hostId = intent.getLongExtra("hostId", 0L)
        if (hostId == 0L) { finish(); return }

        // 初始化终端模拟器
        val buffer = TerminalBuffer(24, 80)
        parser = AnsiParser(buffer)
        binding.terminal.terminal = parser
        binding.terminal.onTextInput = { bytes -> shell?.send(bytes) }
        binding.terminal.onSizeChanged = { r, c -> shell?.resize(r, c) }

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnKeyboard.setOnClickListener {
            binding.terminal.requestFocus()
            val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(binding.terminal, 0)
        }

        buildKeyBar()

        setStatus(false, getString(R.string.connecting))
        connect(hostId)
    }

    private fun connect(hostId: Long) {
        lifecycleScope.launch {
            val host = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.getHost(hostId) }
            if (host == null) {
                setStatus(false, getString(R.string.conn_failed))
                showError("主机不存在"); return@launch
            }
            binding.toolbar.title = host.name.ifEmpty { host.host }
            try {
                val conn = withContext(Dispatchers.IO) { SshManager.open(host) }
                val s = withContext(Dispatchers.IO) { conn.startShell() }
                shell = s
                s.terminal = parser
                s.onData = { binding.terminal.notifyChanged() }
                s.onClose = {
                    if (!isFinishing && !isDestroyed) {
                        setStatus(false, getString(R.string.disconnected))
                    }
                }
                withContext(Dispatchers.IO) {
                    s.start(binding.terminal.rows, binding.terminal.cols)
                    // 等待 250ms 确认 reader 没立即退出（PTY 协商失败 / shell 启动失败会导致 reader 瞬间结束）
                    Thread.sleep(250)
                }
                if (!s.isRunning()) {
                    setStatus(false, getString(R.string.disconnected))
                    val err = s.lastError ?: "Shell 启动后立即断开，请检查服务器 shell 配置"
                    showError(err)
                    shell = null
                    return@launch
                }
                setStatus(true, getString(R.string.connected))
                binding.terminal.requestFocus()
                val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(binding.terminal, 0)
            } catch (e: Throwable) {
                setStatus(false, getString(R.string.conn_failed))
                showError(e.message ?: "连接失败")
            }
        }
    }

    /** 构建底部特殊按键栏 */
    private fun buildKeyBar() {
        val keys = listOf(
            "ESC" to byteArrayOf(0x1b),
            "TAB" to byteArrayOf(0x09),
            "CTRL" to null, // 修饰键
            "↑" to byteArrayOf(0x1b, '['.code.toByte(), 'A'.code.toByte()),
            "↓" to byteArrayOf(0x1b, '['.code.toByte(), 'B'.code.toByte()),
            "→" to byteArrayOf(0x1b, '['.code.toByte(), 'C'.code.toByte()),
            "←" to byteArrayOf(0x1b, '['.code.toByte(), 'D'.code.toByte()),
            "HOME" to byteArrayOf(0x1b, '['.code.toByte(), 'H'.code.toByte()),
            "END" to byteArrayOf(0x1b, '['.code.toByte(), 'F'.code.toByte()),
            "/" to "/".toByteArray(),
            "-" to "-".toByteArray(),
            "|" to "|".toByteArray(),
            "~" to "~".toByteArray(),
            "CTRL-C" to byteArrayOf(0x03),
            "CTRL-D" to byteArrayOf(0x04),
            "CTRL-Z" to byteArrayOf(0x1a)
        )
        val padding = (8 * resources.displayMetrics.density).toInt()
        for ((label, bytes) in keys) {
            val tv = TextView(this).apply {
                text = label
                setTextColor(0xFFE6E8EE.toInt())
                setPadding(padding, 0, padding, 0)
                gravity = android.view.Gravity.CENTER
                setBackgroundResource(android.R.color.transparent)
                isClickable = true
                setOnClickListener {
                    if (label == "CTRL") {
                        ctrlOn = !ctrlOn
                        setTextColor(if (ctrlOn) 0xFF22D3EE.toInt() else 0xFFE6E8EE.toInt())
                        return@setOnClickListener
                    }
                    bytes?.let { shell?.send(it) }
                }
            }
            binding.keyBar.addView(tv)
        }
    }

    private fun setStatus(online: Boolean, text: String) {
        runOnUiThread {
            binding.tvStatus.text = text
            binding.statusDot.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, if (online) R.color.status_online else R.color.status_offline)
            )
        }
    }

    private fun showError(msg: String) {
        runOnUiThread {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.conn_failed)
                .setMessage(msg)
                .setPositiveButton("关闭") { _, _ -> finish() }
                .setCancelable(false)
                .show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { shell?.close() } catch (_: Throwable) {}
        shell = null
        // 终端会话退出即关闭整条连接，避免下次复用到死连接
        val hostId = intent.getLongExtra("hostId", 0L)
        if (hostId != 0L) {
            kotlinx.coroutines.GlobalScope.launch(Dispatchers.IO) {
                try { com.moxin1044.anyssh.ssh.SshManager.close(hostId) } catch (_: Throwable) {}
            }
        }
    }
}
