package com.moxin1044.anyssh.ui.hosts

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.data.Host
import com.moxin1044.anyssh.databinding.FragmentHostsBinding
import com.moxin1044.anyssh.ui.forward.ForwardActivity
import com.moxin1044.anyssh.ui.sftp.SftpActivity
import com.moxin1044.anyssh.ui.terminal.TerminalActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class HostsFragment : Fragment() {

    private var _binding: FragmentHostsBinding? = null
    private val binding get() = _binding!!
    private val adapter = HostAdapter(
        onClick = { showActions(it) },
        onMore = { showActions(it) }
    )

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHostsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.rvHosts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHosts.adapter = adapter
        binding.fabAdd.setOnClickListener {
            startActivity(Intent(requireContext(), HostEditActivity::class.java))
        }
        binding.refresh.setOnRefreshListener { load() }
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        GlobalScope.launch {
            val hosts = withContext(Dispatchers.IO) {
                AnySshApp.get().dbHelper.allHosts()
            }
            withContext(Dispatchers.Main) {
                adapter.submitList(hosts)
                binding.refresh.isRefreshing = false
                binding.emptyView.visibility = if (hosts.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun showActions(host: Host) {
        val items = arrayOf(
            getString(R.string.terminal),
            getString(R.string.sftp),
            getString(R.string.forward),
            getString(R.string.edit_host),
            getString(R.string.delete)
        )
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(host.name.ifEmpty { host.host })
            .setItems(items) { _, which ->
                val ctx = requireContext()
                when (which) {
                    0 -> startActivity(Intent(ctx, TerminalActivity::class.java).putExtra("hostId", host.id))
                    1 -> startActivity(Intent(ctx, SftpActivity::class.java).putExtra("hostId", host.id))
                    2 -> startActivity(Intent(ctx, ForwardActivity::class.java).putExtra("hostId", host.id))
                    3 -> startActivity(Intent(ctx, HostEditActivity::class.java).putExtra("hostId", host.id))
                    4 -> confirmDelete(host)
                }
            }
            .show()
    }

    private fun confirmDelete(host: Host) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.delete))
            .setMessage("确定删除「${host.name.ifEmpty { host.host }}」？")
            .setNegativeButton("取消", null)
            .setPositiveButton(getString(R.string.delete)) { _, _ ->
                GlobalScope.launch {
                    withContext(Dispatchers.IO) { AnySshApp.get().dbHelper.deleteHost(host.id) }
                    withContext(Dispatchers.Main) { load() }
                }
            }
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
