package com.moxin1044.anyssh.ui.tunnels

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.moxin1044.anyssh.AnySshApp
import com.moxin1044.anyssh.databinding.FragmentTunnelsBinding
import com.moxin1044.anyssh.ssh.ForwardHandle
import com.moxin1044.anyssh.ssh.SshManager

class TunnelsFragment : Fragment() {

    private var _binding: FragmentTunnelsBinding? = null
    private val binding get() = _binding!!
    private val adapter = TunnelAdapter()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTunnelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.rvTunnels.layoutManager = LinearLayoutManager(requireContext())
        binding.rvTunnels.adapter = adapter
        binding.refresh.setOnRefreshListener { load() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val items = SshManager.activeForwards().map { (conn, h) ->
            TunnelAdapter.Item(
                name = h.name,
                type = h.type,
                listenAddr = h.listenAddr,
                listenPort = h.listenPort,
                remote = h.remote,
                viaHost = conn.host.name.ifEmpty { conn.host.host },
                active = h.active
            )
        }
        adapter.submit(items)
        binding.refresh.isRefreshing = false
        binding.emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
