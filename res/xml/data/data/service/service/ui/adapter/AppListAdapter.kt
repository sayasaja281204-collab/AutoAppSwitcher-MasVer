package com.masver.autoappswitcher.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.masver.autoappswitcher.data.AppInfo
import com.masver.autoappswitcher.databinding.ItemAppBinding

class AppListAdapter(
    private val selectedPackages: MutableList<String>,
    private val onToggle: (pkg: String, isSelected: Boolean) -> Boolean
) : RecyclerView.Adapter<AppListAdapter.VH>() {

    private var items: List<AppInfo> = emptyList()

    fun submitList(list: List<AppInfo>) {
        items = list
        notifyDataSetChanged()
    }

    inner class VH(val b: ItemAppBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.b.ivIcon.setImageDrawable(item.icon)
        holder.b.tvName.text = item.appName
        holder.b.tvPkg.text = item.packageName

        val isSelected = selectedPackages.contains(item.packageName)
        holder.b.cbSelect.isChecked = isSelected
        holder.b.root.setBackgroundColor(
            if (isSelected) 0xFF1A2A3A.toInt() else 0xFF0A0E1A.toInt()
        )

        holder.b.root.setOnClickListener {
            val newState = !selectedPackages.contains(item.packageName)
            if (onToggle(item.packageName, newState)) {
                holder.b.cbSelect.isChecked = newState
                holder.b.root.setBackgroundColor(
                    if (newState) 0xFF1A2A3A.toInt() else 0xFF0A0E1A.toInt()
                )
                notifyItemChanged(position)
            }
        }
    }

    override fun getItemCount() = items.size
}
