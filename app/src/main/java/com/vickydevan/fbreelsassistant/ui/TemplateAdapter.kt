package com.vickydevan.fbreelsassistant.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.vickydevan.fbreelsassistant.data.CommentTemplate
import com.vickydevan.fbreelsassistant.databinding.ItemCommentTemplateBinding

class TemplateAdapter(
    private val onEdit: (CommentTemplate) -> Unit,
    private val onDelete: (CommentTemplate) -> Unit,
) : ListAdapter<CommentTemplate, TemplateAdapter.ViewHolder>(DIFF) {

    class ViewHolder(val binding: ItemCommentTemplateBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCommentTemplateBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        holder.binding.tvTemplateText.text = item.text
        holder.binding.btnEditTemplate.setOnClickListener { onEdit(item) }
        holder.binding.btnDeleteTemplate.setOnClickListener { onDelete(item) }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CommentTemplate>() {
            override fun areItemsTheSame(oldItem: CommentTemplate, newItem: CommentTemplate) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: CommentTemplate, newItem: CommentTemplate) =
                oldItem == newItem
        }
    }
}
