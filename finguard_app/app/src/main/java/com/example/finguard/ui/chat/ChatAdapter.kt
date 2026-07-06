package com.example.finguard.ui.chat

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.R
import com.google.android.material.button.MaterialButton

class ChatAdapter : ListAdapter<ChatMessage, RecyclerView.ViewHolder>(ChatDiffCallback()) {

    companion object {
        private const val VIEW_TYPE_USER = 1
        private const val VIEW_TYPE_BOT = 2
    }

    override fun getItemViewType(position: Int): Int {
        return if (getItem(position).sender == SenderType.USER) {
            VIEW_TYPE_USER
        } else {
            VIEW_TYPE_BOT
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_USER) {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_message_user, parent, false)
            UserViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_message_bot, parent, false)
            BotViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = getItem(position)
        if (holder is UserViewHolder) {
            holder.bind(message)
        } else if (holder is BotViewHolder) {
            holder.bind(message)
        }
    }

    class UserViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvUserMessage: TextView = itemView.findViewById(R.id.tvUserMessage)

        fun bind(message: ChatMessage) {
            tvUserMessage.text = message.text
        }
    }

    class BotViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvBotMessage: TextView = itemView.findViewById(R.id.tvBotMessage)
        private val llOptionsContainer: LinearLayout = itemView.findViewById(R.id.llOptionsContainer)
        private val llFillInBlankContainer: LinearLayout = itemView.findViewById(R.id.llFillInBlankContainer)
        private val etFillInBlank: EditText = itemView.findViewById(R.id.etFillInBlank)
        private val btnSubmitFillInBlank: Button = itemView.findViewById(R.id.btnSubmitFillInBlank)

        fun bind(message: ChatMessage) {
            tvBotMessage.text = message.text

            // Reset visibility
            llOptionsContainer.visibility = View.GONE
            llFillInBlankContainer.visibility = View.GONE
            llOptionsContainer.removeAllViews()
            etFillInBlank.text.clear()

            when (message.type) {
                MessageType.TEXT -> {
                    // Just show text, containers remain gone
                }
                MessageType.MCQ -> {
                    if (!message.options.isNullOrEmpty()) {
                        llOptionsContainer.visibility = View.VISIBLE
                        for (option in message.options) {
                            val button = MaterialButton(itemView.context).apply {
                                text = option
                                isAllCaps = false
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    setMargins(0, 8, 0, 0)
                                }
                                setOnClickListener {
                                    message.onOptionSelected?.invoke(option)
                                }
                            }
                            llOptionsContainer.addView(button)
                        }
                    }
                }
                MessageType.FILL_IN_BLANK -> {
                    llFillInBlankContainer.visibility = View.VISIBLE
                    btnSubmitFillInBlank.setOnClickListener {
                        val input = etFillInBlank.text.toString().trim()
                        if (input.isNotEmpty()) {
                            message.onFillInBlankSubmit?.invoke(input)
                        }
                    }
                }
            }
        }
    }

    class ChatDiffCallback : DiffUtil.ItemCallback<ChatMessage>() {
        override fun areItemsTheSame(oldItem: ChatMessage, newItem: ChatMessage): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: ChatMessage, newItem: ChatMessage): Boolean {
            return oldItem == newItem
        }
    }
}
