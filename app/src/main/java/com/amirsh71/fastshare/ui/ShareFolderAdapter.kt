package com.amirsh71.fastshare.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.amirsh71.fastshare.databinding.ItemShareFolderBinding
import com.amirsh71.fastshare.storage.PreferencesManager

/** Used in ShareActivity bottom-sheet to show tappable destination folder rows. */
class ShareFolderAdapter(
    private val folders: List<PreferencesManager.Folder>,
    private val onClick: (PreferencesManager.Folder) -> Unit
) : RecyclerView.Adapter<ShareFolderAdapter.ViewHolder>() {

    inner class ViewHolder(
        private val binding: ItemShareFolderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(folder: PreferencesManager.Folder) {
            binding.txtShareFolderName.text = folder.name
            binding.rowShareFolder.setOnClickListener { onClick(folder) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemShareFolderBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(folders[position])
    }

    override fun getItemCount(): Int = folders.size
}
