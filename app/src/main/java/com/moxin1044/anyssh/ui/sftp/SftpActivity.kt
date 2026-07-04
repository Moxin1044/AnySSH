package com.moxin1044.anyssh.ui.sftp

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.databinding.ActivitySftpBinding
import com.moxin1044.anyssh.ssh.SftpClient
import com.moxin1044.anyssh.ssh.SshManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SftpActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySftpBinding
    private var sftp: SftpClient? = null
    private var currentPath: String = "/"
    private val adapter = SftpAdapter(
        onClick = { e ->
            if (e.isDirectory) navigate(e.path)
            else fileMenu(e)
        },
        onMore = { fileMenu(it) }
    )

    private val pickFile = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) upload(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySftpBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.rvFiles.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        binding.rvFiles.adapter = adapter
        binding.refresh.setOnRefreshListener { list(currentPath) }
        binding.fabUpload.setOnClickListener { pickFile.launch("*/*") }

        val hostId = intent.getLongExtra("hostId", 0L)
        if (hostId == 0L) { finish(); return }
        connect(hostId)
    }

    private fun connect(hostId: Long) {
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val host = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.getHost(hostId) }
            if (host == null) { finish(); return@launch }
            binding.tvTitle.text = host.name.ifEmpty { host.host }
            try {
                val conn = withContext(Dispatchers.IO) { SshManager.open(host) }
                val client = withContext(Dispatchers.IO) { conn.startSftp() }
                sftp = client
                currentPath = withContext(Dispatchers.IO) { client.home }
                list(currentPath)
            } catch (e: Throwable) {
                binding.progress.visibility = View.GONE
                MaterialAlertDialogBuilder(this@SftpActivity)
                    .setTitle(R.string.conn_failed)
                    .setMessage(e.message ?: "连接失败")
                    .setPositiveButton("关闭") { _, _ -> finish() }
                    .show()
            }
        }
    }

    private fun navigate(path: String) {
        list(path)
    }

    private fun list(path: String) {
        val client = sftp ?: return
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { client.list(path) }
            val entries = items.map { SftpEntry.from(it) }
            withContext(Dispatchers.Main) {
                currentPath = path
                binding.tvPath.text = path
                // 顶部插入 ".."
                val list = ArrayList<SftpEntry>()
                if (path != "/" ) {
                    val parent = path.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }
                    list.add(SftpEntry("..", true, 0, 0, parent))
                }
                list.addAll(entries)
                adapter.submitList(list)
                binding.progress.visibility = View.GONE
                binding.refresh.isRefreshing = false
            }
        }
    }

    private fun fileMenu(e: SftpEntry) {
        val items = if (e.isDirectory) arrayOf("打开", "删除") else arrayOf("下载", "删除")
        MaterialAlertDialogBuilder(this)
            .setTitle(e.name)
            .setItems(items) { _, which ->
                if (e.isDirectory) {
                    when (which) { 0 -> navigate(e.path); 1 -> delete(e) }
                } else {
                    when (which) { 0 -> download(e); 1 -> delete(e) }
                }
            }
            .show()
    }

    private fun download(e: SftpEntry) {
        val client = sftp ?: return
        val dir = File(getExternalFilesDir(null), "downloads")
        if (!dir.exists()) dir.mkdirs()
        val local = File(dir, e.name)
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { client.download(e.path, local) }
            withContext(Dispatchers.Main) {
                binding.progress.visibility = View.GONE
                android.widget.Toast.makeText(
                    this@SftpActivity,
                    if (ok) "已下载到 ${local.absolutePath}" else "下载失败",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun delete(e: SftpEntry) {
        val client = sftp ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("删除")
            .setMessage("确定删除「${e.name}」？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        if (e.isDirectory) client.rmdir(e.path) else client.rm(e.path)
                    }
                    list(currentPath)
                }
            }
            .show()
    }

    private fun upload(uri: Uri) {
        val client = sftp ?: return
        binding.progress.visibility = View.VISIBLE
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val tmp = File(cacheDir, "upload_${System.currentTimeMillis()}")
                contentResolver.openInputStream(uri)?.use { ins ->
                    tmp.outputStream().use { out -> ins.copyTo(out) }
                } ?: return@withContext false
                val r = client.upload(tmp, currentPath)
                tmp.delete()
                r
            }
            withContext(Dispatchers.Main) {
                binding.progress.visibility = View.GONE
                android.widget.Toast.makeText(
                    this@SftpActivity,
                    if (ok) "上传完成" else "上传失败",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                if (ok) list(currentPath)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // 保留连接（供其它会话复用），仅关闭 SFTP 客户端
        try { sftp?.close() } catch (_: Throwable) {}
    }
}
