package com.swerai.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView

class ChatAdapter(private val items: List<ChatMessage>) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    override fun getItemViewType(position: Int): Int =
        if (items[position].role == ChatStore.ROLE_USER) TYPE_USER else TYPE_AI

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_USER) {
            UserViewHolder(inflater.inflate(R.layout.item_message_user, parent, false))
        } else {
            AiViewHolder(inflater.inflate(R.layout.item_message_ai, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = items[position]
        when (holder) {
            is UserViewHolder -> holder.text.text = message.text
            is AiViewHolder -> holder.bind(message)
        }
    }

    override fun getItemCount(): Int = items.size

    class UserViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(R.id.userText)
    }

    class AiViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val label: TextView = view.findViewById(R.id.aiLabel)
        private val bubble: LinearLayout = view.findViewById(R.id.aiBubble)
        private val text: TextView = view.findViewById(R.id.aiText)

        fun bind(message: ChatMessage) {
            val context = itemView.context
            text.text = message.text
            if (message.isError) {
                label.text = "⚠️ Xatolik"
                label.setTextColor(ContextCompat.getColor(context, R.color.error))
                bubble.setBackgroundResource(R.drawable.bg_bubble_error)
                text.setTextColor(ContextCompat.getColor(context, R.color.error))
            } else {
                label.text = "⚡ SWER-AI"
                label.setTextColor(ContextCompat.getColor(context, R.color.accent_2))
                bubble.setBackgroundResource(R.drawable.bg_bubble_ai)
                text.setTextColor(ContextCompat.getColor(context, R.color.text))
            }
        }
    }

    companion object {
        private const val TYPE_USER = 0
        private const val TYPE_AI = 1
    }
}
