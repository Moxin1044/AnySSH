package com.moxin1044.anyssh.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.databinding.FragmentSettingsBinding
import com.moxin1044.anyssh.ssh.SshManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.cardAbout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("AnySSH")
                .setMessage("版本 1.0\n\n纯 Kotlin 实现\nSSH 内核：sshj + BouncyCastle\n终端：自研 ANSI 模拟器\n\n安全连接每一台服务器")
                .setPositiveButton("好的", null)
                .show()
        }
        binding.cardClear.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("清除所有主机")
                .setMessage("将删除全部主机配置与转发规则，且不可恢复。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确定清除") { _, _ ->
                    GlobalScope.launch {
                        withContext(Dispatchers.IO) {
                            val hosts = AnySshApp.get().dbHelper.allHosts()
                            hosts.forEach { AnySshApp.get().dbHelper.deleteHost(it.id) }
                            SshManager.closeAll()
                        }
                    }
                }
                .show()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
