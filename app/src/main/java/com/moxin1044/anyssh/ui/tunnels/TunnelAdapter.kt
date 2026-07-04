package com.moxin1044.anyssh.ui.tunnels

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.moxin1044.anyssh.databinding.ItemTunnelBinding

data class TunnelItem(
    val name: String, val type: String,
    val listenAddr: String, val listenPort: Int,
    val remote: String, val viaHost: String, val active: Boolean
)

class TunnelAdapter :
    ListAdapter<TunnelItem, TunnelAdapter.VH>(object : DiffUtil.ItemCallback<TunnelItem>() {
        override fun areItemsTheSame(a: TunnelItem, b: TunnelItem) =
            a.listenPort == b.listenPort && a.type == b.type && a.viaHost == b.viaHost
        override fun areContentsTheSame(a: TunnelItem, b: TunnelItem) = a == b
    }) {

    data class Item(
        val name: String, val type: String,
        val listenAddr: String, val listenPort: Int,
        val remote: String, val viaHost: String, val active: Boolean
    )

    inner class VH(val binding: ItemTunnelBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemTunnelBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val it = getItem(position)
        with(holder.binding) {
            tvName.text = it.name
            tvType.text = it.type.uppercase()
            tvAddr.text = if (it.type == "Dynamic")
                "${it.listenAddr}:${it.listenPort} (SOCKS5)"
            else
                "${it.listenAddr}:${it.listenPort} → ${it.remote}"
            tvHost.text = "via ${it.viaHost}"
            switchActive.isChecked = it.active
            switchActive.isEnabled = false
        }
    }

    fun submit(items: List<Item>) {
        submitList(items.map { TunnelItem(it.name, it.type, it.listenAddr, it.listenPort, it.remote, it.viaHost, it.active) })
    }
}
