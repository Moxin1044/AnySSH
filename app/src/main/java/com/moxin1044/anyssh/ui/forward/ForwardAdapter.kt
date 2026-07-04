package com.moxin1044.anyssh.ui.forward

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.moxin1044.anyssh.data.Forward
import com.moxin1044.anyssh.databinding.ItemForwardBinding

data class ForwardUi(
    val forward: Forward,
    val typeLabel: String,
    val addr: String,
    val active: Boolean
)

class ForwardAdapter(
    private val onToggle: (ForwardUi, Boolean) -> Unit,
    private val onEdit: (ForwardUi) -> Unit,
    private val onDelete: (ForwardUi) -> Unit
) : ListAdapter<ForwardUi, ForwardAdapter.VH>(DIFF) {

    inner class VH(val binding: ItemForwardBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemForwardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val u = getItem(position)
        with(holder.binding) {
            tvName.text = u.forward.name
            tvType.text = u.typeLabel
            tvAddr.text = u.addr
            switchActive.isChecked = u.active
            switchActive.setOnCheckedChangeListener { _, v ->
                if (u.active != v) onToggle(u, v)
            }
            btnEdit.setOnClickListener { onEdit(u) }
            btnDelete.setOnClickListener { onDelete(u) }
        }
    }

    companion object {
        val DIFF = object : DiffUtil.ItemCallback<ForwardUi>() {
            override fun areItemsTheSame(a: ForwardUi, b: ForwardUi) = a.forward.id == b.forward.id
            override fun areContentsTheSame(a: ForwardUi, b: ForwardUi) = a == b
        }
    }
}
