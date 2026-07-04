package com.moxin1044.anyssh.ui.hosts

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.data.Host
import com.moxin1044.anyssh.databinding.ActivityHostEditBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HostEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHostEditBinding
    private var hostId: Long = 0L
    private var host: Host? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHostEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
            insets
        }

        hostId = intent.getLongExtra("hostId", 0L)

        binding.toolbar.setNavigationOnClickListener { finish() }

        // 认证方式切换
        binding.chipPassword.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                binding.tilPassword.visibility = View.VISIBLE
                binding.tilKey.visibility = View.GONE
                binding.tilPassphrase.visibility = View.GONE
            }
        }
        binding.chipKey.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                binding.tilPassword.visibility = View.GONE
                binding.tilKey.visibility = View.VISIBLE
                binding.tilPassphrase.visibility = View.VISIBLE
            }
        }

        if (hostId != 0L) {
            binding.toolbar.title = getString(R.string.edit_host)
            loadHost()
        } else {
            binding.toolbar.title = getString(R.string.add_host)
        }

        binding.btnSave.setOnClickListener { save() }
    }

    private fun loadHost() {
        GlobalScope.launch {
            val h = withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.getHost(hostId) }
            withContext(Dispatchers.Main) {
                h?.let { fillForm(it) }
            }
        }
    }

    private fun fillForm(h: Host) {
        host = h
        binding.etName.setText(h.name)
        binding.etHost.setText(h.host)
        binding.etPort.setText(h.port.toString())
        binding.etUsername.setText(h.username)
        if (h.authType == 0) {
            binding.chipPassword.isChecked = true
            binding.etPassword.setText(h.password ?: "")
        } else {
            binding.chipKey.isChecked = true
            binding.etKey.setText(h.privateKey ?: "")
            binding.etPassphrase.setText(h.passphrase ?: "")
        }
    }

    private fun save() {
        val name = binding.etName.text?.toString()?.trim().orEmpty()
        val hostStr = binding.etHost.text?.toString()?.trim().orEmpty()
        val port = binding.etPort.text?.toString()?.trim()?.toIntOrNull() ?: 22
        val user = binding.etUsername.text?.toString()?.trim().orEmpty()

        if (hostStr.isEmpty() || user.isEmpty()) {
            android.widget.Toast.makeText(this, "请填写地址和用户名", android.widget.Toast.LENGTH_SHORT).show()
            return
        }

        val authType = if (binding.chipKey.isChecked) 1 else 0
        val pwd = binding.etPassword.text?.toString()
        val key = binding.etKey.text?.toString()
        val pass = binding.etPassphrase.text?.toString()

        val h = host?.copy() ?: Host(
            name = name, host = hostStr, port = port, username = user,
            colorIndex = (hostStr.hashCode() and 0x7fffffff)
        )
        h.name = name
        h.host = hostStr
        h.port = port
        h.username = user
        h.authType = authType
        h.password = if (authType == 0) pwd else null
        h.privateKey = if (authType == 1) key else null
        h.passphrase = if (authType == 1) pass else null

        GlobalScope.launch {
            withContext(Dispatchers.IO) {
                if (h.id == 0L) AnySshApp.get().dbHelper.insertHost(h)
                else AnySshApp.get().dbHelper.updateHost(h)
            }
            withContext(Dispatchers.Main) { finish() }
        }
    }
}
