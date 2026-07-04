package com.moxin1044.anyssh.ui.sftp

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.moxin1044.anyssh.R
import com.moxin1044.anyssh.databinding.ItemSftpBinding
import com.moxin1044.anyssh.ui.UiUtils
import net.schmizz.sshj.sftp.RemoteResourceInfo

data class SftpEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val mtime: Long,
    val path: String
) {
    companion object {
        fun from(r: RemoteResourceInfo): SftpEntry = SftpEntry(
            name = r.name,
            isDirectory = r.isDirectory,
            size = if (r.isDirectory) 0L else r.attributes.size,
            mtime = r.attributes.mtime * 1000L,
            path = r.path
        )
    }
}

class SftpAdapter(
    private val onClick: (SftpEntry) -> Unit,
    private val onMore: (SftpEntry) -> Unit
) : ListAdapter<SftpEntry, SftpAdapter.VH>(DIFF) {

    inner class VH(val binding: ItemSftpBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemSftpBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val e = getItem(position)
        with(holder.binding) {
            tvName.text = e.name
            ivIcon.setImageResource(if (e.isDirectory) R.drawable.ic_folder else R.drawable.ic_terminal)
            if (e.isDirectory) {
                tvMeta.text = "目录"
            } else {
                tvMeta.text = "${UiUtils.fileSize(e.size)} · ${UiUtils.timeAgo(e.mtime)}"
            }
            root.setOnClickListener { onClick(e) }
            btnMore.setOnClickListener { onMore(e) }
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<SftpEntry>() {
            override fun areItemsTheSame(a: SftpEntry, b: SftpEntry) = a.path == b.path
            override fun areContentsTheSame(a: SftpEntry, b: SftpEntry) = a == b
        }
    }
}
