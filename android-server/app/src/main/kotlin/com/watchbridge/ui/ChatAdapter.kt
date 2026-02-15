package com.watchbridge.ui

import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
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

        // Pattern to find report file paths in assistant messages
        private val reportPathPattern = Regex("""📁 Plik lokalny: (.+\.md)""")

        fun bind(item: InteractionHistoryEntity) {
            userMessageView.text = item.userMessage

            // Check for report paths and make them clickable
            val response = item.assistantResponse
            val match = reportPathPattern.find(response)
            if (match != null) {
                val filePath = match.groupValues[1].trim()
                val spannable = SpannableString(response)
                val pathStart = match.range.first + "📁 Plik lokalny: ".length
                val pathEnd = match.range.last + 1

                spannable.setSpan(
                    object : ClickableSpan() {
                        override fun onClick(widget: View) {
                            val context = widget.context
                            val intent = Intent(context, MarkdownViewerActivity::class.java)
                            intent.putExtra(MarkdownViewerActivity.EXTRA_FILE_PATH, filePath)
                            context.startActivity(intent)
                        }
                    },
                    pathStart,
                    pathEnd,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                assistantMessageView.text = spannable
                assistantMessageView.movementMethod = LinkMovementMethod.getInstance()
            } else {
                assistantMessageView.text = response
            }

            if (!item.toolsUsed.isNullOrEmpty()) {
                toolInfoView.visibility = View.VISIBLE
                toolInfoView.text = "🔧 Użyto: ${item.toolsUsed}"
            } else {
                toolInfoView.visibility = View.GONE
            }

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
