package com.watchbridge.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.watchbridge.R
import com.watchbridge.data.memory.InteractionHistoryEntity

class ChatAdapter : ListAdapter<InteractionHistoryEntity, ChatAdapter.ChatViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChatViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chat_interaction, parent, false)
        return ChatViewHolder(view)
    }

    override fun onBindViewHolder(holder: ChatViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ChatViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val userMessageView: TextView = itemView.findViewById(R.id.userMessage)
        private val assistantMessageView: TextView = itemView.findViewById(R.id.assistantMessage)
        private val toolInfoView: TextView = itemView.findViewById(R.id.toolInfo)

        fun bind(item: InteractionHistoryEntity) {
            userMessageView.text = item.userMessage
            assistantMessageView.text = item.assistantResponse

            if (!item.toolsUsed.isNullOrEmpty()) {
                toolInfoView.visibility = View.VISIBLE
                toolInfoView.text = "🔧 Użyto: ${item.toolsUsed}"
            } else {
                toolInfoView.visibility = View.GONE
            }

            // Optional: highlight sentiment or success/failure
            if (!item.success) {
                assistantMessageView.text = "❌ BŁĄD: ${item.assistantResponse}"
            }
        }
    }

    companion object DiffCallback : DiffUtil.ItemCallback<InteractionHistoryEntity>() {
        override fun areItemsTheSame(oldItem: InteractionHistoryEntity, newItem: InteractionHistoryEntity): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: InteractionHistoryEntity, newItem: InteractionHistoryEntity): Boolean {
            return oldItem == newItem
        }
    }
}
