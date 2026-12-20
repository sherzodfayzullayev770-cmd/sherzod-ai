package com.swerai.app

import android.animation.ObjectAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatAdapter(private val items: List<ChatMessage>) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val expandedKeys = mutableSetOf<String>()

    override fun getItemViewType(position: Int): Int {
        val message = items[position]
        return when {
            message.isTyping -> TYPE_TYPING
            message.role == ChatStore.ROLE_USER -> TYPE_USER
            else -> TYPE_AI
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_USER -> UserViewHolder(inflater.inflate(R.layout.item_message_user, parent, false))
            TYPE_TYPING -> TypingViewHolder(inflater.inflate(R.layout.item_message_typing, parent, false))
            else -> AiViewHolder(inflater.inflate(R.layout.item_message_ai, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = items[position]
        when (holder) {
            is UserViewHolder -> holder.bind(message)
            is TypingViewHolder -> holder.start()
            is AiViewHolder -> {
                val key = expandKey(message)
                holder.bind(message, position, key, key in expandedKeys) { k, pos ->
                    if (!expandedKeys.add(k)) expandedKeys.remove(k)
                    if (pos in items.indices) notifyItemChanged(pos)
                }
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is TypingViewHolder) holder.stop()
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = items.size

    private fun expandKey(message: ChatMessage): String =
        "${message.timestamp}-${message.role}-${message.text.length}"

    class UserViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val text: TextView = view.findViewById(R.id.userText)
        private val time: TextView = view.findViewById(R.id.userTime)

        fun bind(message: ChatMessage) {
            text.text = message.text
            time.text = formatTime(message.timestamp)
        }
    }

    class TypingViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val dots: TextView = view.findViewById(R.id.typingDots)
        private var animator: ObjectAnimator? = null

        fun start() {
            stop()
            animator = ObjectAnimator.ofFloat(dots, View.ALPHA, 0.25f, 1f).apply {
                duration = 650
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                start()
            }
        }

        fun stop() {
            animator?.cancel()
            animator = null
            dots.alpha = 1f
        }
    }

    class AiViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val label: TextView = view.findViewById(R.id.aiLabel)
        private val time: TextView = view.findViewById(R.id.aiTime)
        private val bubble: LinearLayout = view.findViewById(R.id.aiBubble)
        private val content: LinearLayout = view.findViewById(R.id.aiContent)

        fun bind(
            message: ChatMessage,
            position: Int,
            key: String,
            expanded: Boolean,
            onToggle: (String, Int) -> Unit
        ) {
            val context = itemView.context
            time.text = formatTime(message.timestamp)
            content.removeAllViews()
            if (message.isError) {
                label.text = "⚠️ Xatolik"
                label.setTextColor(ContextCompat.getColor(context, R.color.error))
                bubble.setBackgroundResource(R.drawable.bg_bubble_error)
                content.addView(
                    makePlainText(
                        context,
                        formatInline(message.text),
                        ContextCompat.getColor(context, R.color.error)
                    )
                )
                return
            }
            label.text = "⚡ SWER-AI"
            label.setTextColor(ContextCompat.getColor(context, R.color.accent_2))
            bubble.setBackgroundResource(R.drawable.bg_bubble_ai)

            val fullText = message.text
            val isLong = fullText.length > COLLAPSE_CHARS ||
                fullText.count { it == '\n' } > COLLAPSE_LINES
            val shown = if (isLong && !expanded) collapseText(fullText) else fullText
            renderContent(context, shown)

            if (isLong) {
                val toggle = TextView(context).apply {
                    text = if (expanded) "Yig'ish ▴" else "Batafsil ko'rsatish ▾"
                    setTextColor(ContextCompat.getColor(context, R.color.accent_2))
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dp(context, 8), 0, dp(context, 2))
                    isClickable = true
                    setOnClickListener { onToggle(key, position) }
                }
                content.addView(toggle)
            }
        }

        private fun renderContent(context: Context, text: String) {
            val textColor = ContextCompat.getColor(context, R.color.text)
            for (segment in splitSegments(text)) {
                if (segment.isCode) {
                    content.addView(makeCodeBlock(context, segment.language, segment.text))
                } else if (segment.text.isNotBlank()) {
                    content.addView(makePlainText(context, formatInline(segment.text.trim()), textColor))
                }
            }
            if (content.childCount == 0) {
                content.addView(makePlainText(context, text, textColor))
            }
        }

        private fun makePlainText(context: Context, text: CharSequence, color: Int): TextView =
            TextView(context).apply {
                this.text = text
                setTextColor(color)
                textSize = 15f
                setLineSpacing(dp(context, 3).toFloat(), 1f)
                setTextIsSelectable(true)
                setPadding(0, 0, 0, dp(context, 2))
            }

        private fun makeCodeBlock(context: Context, language: String, code: String): View {
            val wrapper = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(context, 6), 0, dp(context, 6))
            }
            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(context).apply {
                text = "💻 " + language.ifBlank { "Kod" }
                setTextColor(ContextCompat.getColor(context, R.color.accent_2))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
            }
            val copy = TextView(context).apply {
                text = "📋 Nusxalash"
                setTextColor(ContextCompat.getColor(context, R.color.soft))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setBackgroundResource(R.drawable.bg_chip)
                setPadding(dp(context, 10), dp(context, 5), dp(context, 10), dp(context, 5))
                isClickable = true
                setOnClickListener {
                    try {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("SWER-AI kod", code))
                        Toast.makeText(context, "Kod nusxalandi", Toast.LENGTH_SHORT).show()
                    } catch (_: Exception) {
                        Toast.makeText(context, "Nusxalab bo'lmadi", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            header.addView(copy)

            val codeView = TextView(context).apply {
                text = code
                typeface = Typeface.MONOSPACE
                setTextColor(0xFFE2E8FF.toInt())
                textSize = 13f
                setLineSpacing(0f, 1.15f)
                setTextIsSelectable(true)
                setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
                setBackgroundResource(R.drawable.bg_code_block)
                setHorizontallyScrolling(true)
            }
            val hScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                addView(codeView)
            }
            wrapper.addView(header)
            wrapper.addView(
                hScroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 4) }
            )
            return wrapper
        }
    }

    data class Segment(val text: String, val isCode: Boolean, val language: String = "")

    companion object {
        private const val TYPE_USER = 0
        private const val TYPE_AI = 1
        private const val TYPE_TYPING = 2
        private const val COLLAPSE_CHARS = 900
        private const val COLLAPSE_LINES = 16

        fun formatTime(timestamp: Long): String =
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))

        private fun dp(context: Context, value: Int): Int =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                context.resources.displayMetrics
            ).toInt()

        private fun collapseText(text: String): String {
            if (text.length <= COLLAPSE_CHARS) return text
            var cut = text.take(COLLAPSE_CHARS)
            val fenceCount = Regex("```").findAll(cut).count()
            if (fenceCount % 2 == 1) {
                val lastFence = cut.lastIndexOf("```")
                if (lastFence > 0) cut = cut.substring(0, lastFence)
            }
            val lastBreak = cut.lastIndexOf('\n')
            if (lastBreak > 0) cut = cut.substring(0, lastBreak)
            return cut.trimEnd() + "\n…"
        }

        /** Splits markdown text into plain text and ``` code blocks. */
        fun splitSegments(text: String): List<Segment> {
            val result = mutableListOf<Segment>()
            val lines = text.split("\n")
            val plain = StringBuilder()
            val code = StringBuilder()
            var inCode = false
            var language = ""
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("```")) {
                    if (!inCode) {
                        if (plain.isNotBlank()) {
                            result.add(Segment(plain.toString().trim('\n'), false))
                        }
                        plain.setLength(0)
                        inCode = true
                        language = trimmed.removePrefix("```").trim()
                        code.setLength(0)
                    } else {
                        result.add(Segment(code.toString().trimEnd('\n'), true, language))
                        inCode = false
                        language = ""
                        code.setLength(0)
                    }
                } else if (inCode) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(line)
                } else {
                    if (plain.isNotEmpty()) plain.append('\n')
                    plain.append(line)
                }
            }
            if (inCode) {
                if (code.isNotEmpty()) {
                    result.add(Segment(code.toString().trimEnd('\n'), true, language))
                } else if (plain.isNotBlank()) {
                    result.add(Segment(plain.toString().trim('\n'), false))
                }
            } else if (plain.isNotBlank()) {
                result.add(Segment(plain.toString().trim('\n'), false))
            }
            return result
        }

        /** Light markdown: removes link syntax, heading marks, turns **bold** and `code` into spans. */
        fun formatInline(text: String): CharSequence {
            val cleaned = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
                .replace(text) { it.groupValues[1] }
                .let { Regex("(?m)^#{1,6}\\s+").replace(it, "") }
            val sb = SpannableStringBuilder()
            val pattern = Regex("\\*\\*(.+?)\\*\\*|`([^`\\n]+)`")
            var last = 0
            for (match in pattern.findAll(cleaned)) {
                if (match.range.first > last) {
                    sb.append(cleaned, last, match.range.first)
                }
                val bold = match.groups[1]
                val code = match.groups[2]
                if (bold != null) {
                    val start = sb.length
                    sb.append(bold.value)
                    sb.setSpan(
                        StyleSpan(Typeface.BOLD), start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                } else if (code != null) {
                    val start = sb.length
                    sb.append(code.value)
                    sb.setSpan(
                        TypefaceSpan("monospace"), start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    sb.setSpan(
                        BackgroundColorSpan(0x3322D3EE), start, sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                last = match.range.last + 1
            }
            if (last < cleaned.length) sb.append(cleaned, last, cleaned.length)
            return sb
        }
    }
}
