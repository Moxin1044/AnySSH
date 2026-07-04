package com.moxin1044.anyssh.ui.hosts

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.moxin1044.anyssh.data.Host
import com.moxin1044.anyssh.databinding.ItemHostBinding
import com.moxin1044.anyssh.ui.UiUtils

class HostAdapter(
    private val onClick: (Host) -> Unit,
    private val onMore: (Host) -> Unit
) : ListAdapter<Host, HostAdapter.VH>(DIFF) {

    inner class VH(val binding: ItemHostBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemHostBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val h = getItem(position)
        with(holder.binding) {
            tvName.text = h.name.ifEmpty { h.host }
            tvAddress.text = "${h.username}@${h.host}:${h.port}"
            tvInitial.text = UiUtils.initial(if (h.name.isNotEmpty()) h.name else h.host)
            UiUtils.setCircleBg(avatarBg, UiUtils.colorFor(h.colorIndex))
            root.setOnClickListener { onClick(h) }
            btnMore.setOnClickListener { onMore(h) }
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<Host>() {
            override fun areItemsTheSame(a: Host, b: Host) = a.id == b.id
            override fun areContentsTheSame(a: Host, b: Host) = a == b
        }
    }
}
