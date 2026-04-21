package com.amirsh71.fastshare.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.amirsh71.fastshare.databinding.ItemFolderBinding
import com.amirsh71.fastshare.storage.PreferencesManager

/** Used in MainActivity settings screen to display saved destination folders. */
class FolderAdapter(
    private val onDelete: (PreferencesManager.Folder) -> Unit
) : ListAdapter<PreferencesManager.Folder, FolderAdapter.ViewHolder>(DIFF) {

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<PreferencesManager.Folder>() {
            override fun areItemsTheSame(
                a: PreferencesManager.Folder,
                b: PreferencesManager.Folder
            ) = a.id == b.id

            override fun areContentsTheSame(
                a: PreferencesManager.Folder,
                b: PreferencesManager.Folder
            ) = a == b
        }
    }

    inner class ViewHolder(
        private val binding: ItemFolderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(folder: PreferencesManager.Folder) {
            binding.textFolderName.text = folder.name
            binding.textFolderId.text   = folder.id
            binding.btnDeleteFolder.setOnClickListener { onDelete(folder) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemFolderBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }
}
