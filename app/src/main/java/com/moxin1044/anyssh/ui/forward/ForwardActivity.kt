package com.moxin1044.anyssh.ui.forward

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.data.Forward
import com.moxin1044.anyssh.databinding.ActivityForwardBinding
import com.moxin1044.anyssh.ssh.ForwardHandle
import com.moxin1044.anyssh.ssh.SshConnection
import com.moxin1044.anyssh.ssh.SshManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ForwardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityForwardBinding
    private var hostId: Long = 0L
    private val adapter = ForwardAdapter(
        onToggle = { u, on -> if (on) startForward(u) else stopForward(u) },
        onEdit = { editForward(it) },
        onDelete = { deleteForward(it) }
    )

    /** 已保存的转发规则 → 运行时句柄 */
    private val handles = mutableMapOf<Long, ForwardHandle>()
    private var connection: SshConnection? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityForwardBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.rvForwards.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        binding.rvForwards.adapter = adapter
        binding.fabAdd.setOnClickListener { showAddDialog(null) }

        hostId = intent.getLongExtra("hostId", 0L)
        if (hostId == 0L) { finish(); return }
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.forwardsForHost(hostId) }
            val host = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.getHost(hostId) }
            binding.toolbar.title = "端口转发 · ${host?.name?.ifEmpty { host?.host ?: "" } ?: ""}"
            val ui = list.map { f ->
                val typeLabel = when (f.type) { 0 -> "LOCAL"; 1 -> "REMOTE"; else -> "SOCKS" }
                val addr = when (f.type) {
                    0 -> "L ${f.localHost}:${f.localPort} → ${f.remoteHost}:${f.remotePort}"
                    1 -> "R ${f.localHost}:${f.localPort} → ${f.remoteHost}:${f.remotePort}"
                    else -> "D ${f.localHost}:${f.localPort}"
                }
                ForwardUi(f, typeLabel, addr, handles.containsKey(f.id))
            }
            adapter.submitList(ui)
            binding.emptyView.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun showAddDialog(existing: Forward?) {
        val ctx = this
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 16)
        }

        val nameEt = TextInputEditText(ctx).apply { hint = "名称"; setText(existing?.name ?: "") }
        val typeEt = MaterialAutoCompleteTextView(ctx).apply {
            hint = "类型"
            val opts = arrayOf("本地 (-L)", "远程 (-R)", "动态 SOCKS (-D)")
            setAdapter(ArrayAdapter(ctx, android.R.layout.simple_list_item_1, opts))
            setText(if (existing != null) opts.getOrNull(existing.type) else opts[0], false)
        }
        val lhostEt = TextInputEditText(ctx).apply { hint = "本地地址"; setText(existing?.localHost ?: "127.0.0.1") }
        val lportEt = TextInputEditText(ctx).apply { hint = "本地端口"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText((existing?.localPort ?: 8080).toString()) }
        val rhostEt = TextInputEditText(ctx).apply { hint = "远端地址"; setText(existing?.remoteHost ?: "127.0.0.1") }
        val rportEt = TextInputEditText(ctx).apply { hint = "远端端口"; inputType = android.text.InputType.TYPE_CLASS_NUMBER; setText((existing?.remotePort ?: 80).toString()) }

        fun wrap(et: TextInputEditText, hint: String): TextInputLayout =
            TextInputLayout(ctx).apply {
                this.hint = hint
                addView(et)
                setBoxBackgroundMode(TextInputLayout.BOX_BACKGROUND_OUTLINE)
                container.addView(this)
                val lp = layoutParams as LinearLayout.LayoutParams
                lp.topMargin = 12; layoutParams = lp
            }

        container.addView(typeEt)
        wrap(nameEt, "名称"); wrap(lhostEt, "本地地址"); wrap(lportEt, "本地端口")
        wrap(rhostEt, "远端地址"); wrap(rportEt, "远端端口")

        MaterialAlertDialogBuilder(ctx)
            .setTitle(if (existing == null) "新建端口转发" else "编辑端口转发")
            .setView(container)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val type = when (typeEt.text.toString()) { "本地 (-L)" -> 0; "远程 (-R)" -> 1; else -> 2 }
                val f = existing?.copy() ?: Forward(hostId = hostId, name = "", type = 0, localPort = 8080)
                f.name = nameEt.text.toString().ifEmpty { "转发 ${lportEt.text}" }
                f.type = type
                f.localHost = lhostEt.text.toString().ifEmpty { "127.0.0.1" }
                f.localPort = lportEt.text.toString().toIntOrNull() ?: 8080
                f.remoteHost = rhostEt.text.toString().ifEmpty { "127.0.0.1" }
                f.remotePort = rportEt.text.toString().toIntOrNull() ?: 80
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        if (f.id == 0L) AnySshApp.get().dbHelper.insertForward(f)
                        else AnySshApp.get().dbHelper.updateForward(f)
                    }
                    load()
                }
            }
            .show()
    }

    private suspend fun ensureConnection(): SshConnection? {
        connection?.let { if (it.connected) return it }
        val host = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.getHost(hostId) } ?: return null
        return try {
            val c = withContext(Dispatchers.IO) { SshManager.open(host) }
            connection = c
            c
        } catch (e: Throwable) {
            runOnUiThread {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.conn_failed)
                    .setMessage(e.message ?: "无法连接")
                    .setPositiveButton("好的", null)
                    .show()
            }
            null
        }
    }

    private fun startForward(u: ForwardUi) {
        val f = u.forward
        lifecycleScope.launch {
            val conn = ensureConnection() ?: run { load(); return@launch }
            try {
                val h = withContext(Dispatchers.IO) {
                    when (f.type) {
                        0 -> conn.startLocalForward(f.name, f.localHost, f.localPort, f.remoteHost, f.remotePort)
                        2 -> conn.startDynamicForward(f.name, f.localHost, f.localPort)
                        else -> { // 远程转发暂未实现完整，提示
                            runOnUiThread {
                                android.widget.Toast.makeText(this@ForwardActivity, "远程转发暂未支持，请使用本地/动态", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            null
                        }
                    }
                }
                if (h != null) handles[f.id] = h
                load()
            } catch (e: Throwable) {
                runOnUiThread {
                    android.widget.Toast.makeText(this@ForwardActivity, "启动失败: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                }
                load()
            }
        }
    }

    private fun stopForward(u: ForwardUi) {
        val f = u.forward
        val h = handles.remove(f.id) ?: return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { connection?.stopForward(h) }
            load()
        }
    }

    private fun editForward(u: ForwardUi) {
        showAddDialog(u.forward)
    }

    private fun deleteForward(u: ForwardUi) {
        val f = u.forward
        MaterialAlertDialogBuilder(this)
            .setTitle("删除")
            .setMessage("删除转发规则「${f.name}」？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                if (handles.remove(f.id) != null) {
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { handles[f.id]?.let { connection?.stopForward(it) } }
                        AnySshApp.get().dbHelper.deleteForward(f.id)
                        load()
                    }
                } else {
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.deleteForward(f.id) }
                        load()
                    }
                }
            }
            .show()
    }
}
