package com.teknorasoft.studylite.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.teknorasoft.studylite.R
import com.teknorasoft.studylite.core.Fmt
import com.teknorasoft.studylite.databinding.RowDueBinding
import com.teknorasoft.studylite.databinding.RowHeaderBinding
import com.teknorasoft.studylite.databinding.RowHelloBinding
import com.teknorasoft.studylite.databinding.RowItemBinding
import com.teknorasoft.studylite.databinding.RowItemNoteBinding
import com.teknorasoft.studylite.databinding.RowNoteBinding
import com.teknorasoft.studylite.databinding.RowSectionBinding

/**
 * One line of any list screen. Every screen is a list of Rows, so all screens share one look.
 * ITEM: icon square + title + subtitle + meta, in a white card; consecutive ITEMs share one card.
 * HELLO: big page title. HEADER: group title. NOTE: plain text.
 * DUE: orange card with a button (meta = small tag, action = button text). SECTION: course section, tap to open/close.
 * ITEM_NOTE: the teacher's text under the ITEM above it, in the same card: two lines until open (onClick toggles).
 */
data class Row(
    val title: CharSequence,
    val subtitle: CharSequence? = null,
    val meta: CharSequence? = null,
    val badge: String? = null,
    val badgeColor: Int = 0,
    val icon: Int = 0,
    val logo: Int = 0, // full-color image (a school's logo), shown untinted on white
    val kind: Int = ITEM,
    val progress: Int = -1,
    val alert: Boolean = false,
    val done: Boolean = false,
    val open: Boolean = false,
    val action: CharSequence? = null,
    val onClick: (() -> Unit)? = null,
) {
    companion object {
        const val ITEM = 0
        const val HEADER = 1
        const val NOTE = 3
        const val HELLO = 4
        const val DUE = 5
        const val SECTION = 6
        const val ITEM_NOTE = 7
    }
}

class RowAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    var rows: List<Row> = emptyList()
        set(v) { field = v; edges = edgesOf(v); notifyDataSetChanged() }
    private var edges = IntArray(0)

    override fun getItemCount() = rows.size
    override fun getItemViewType(position: Int) = rows[position].kind

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        val v = when (viewType) {
            Row.HEADER -> RowHeaderBinding.inflate(inf, parent, false).root
            Row.NOTE -> RowNoteBinding.inflate(inf, parent, false).root
            Row.HELLO -> RowHelloBinding.inflate(inf, parent, false).root
            Row.DUE -> RowDueBinding.inflate(inf, parent, false).root
            Row.SECTION -> RowSectionBinding.inflate(inf, parent, false).root
            Row.ITEM_NOTE -> RowItemNoteBinding.inflate(inf, parent, false).root
            else -> RowItemBinding.inflate(inf, parent, false).root
        }
        return object : RecyclerView.ViewHolder(v) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val r = rows[position]
        val v = holder.itemView
        val ctx = v.context
        val click = r.onClick?.let { f -> View.OnClickListener { f() } }
        when (r.kind) {
            Row.HEADER -> RowHeaderBinding.bind(v).title.text = r.title
            Row.NOTE -> RowNoteBinding.bind(v).text.apply {
                // set first: it makes the links in the text tappable
                movementMethod = if ((r.title as? Spanned)?.getSpans(0, r.title.length, ClickableSpan::class.java).isNullOrEmpty()) null else LinkMovementMethod.getInstance()
                text = r.title
            }
            Row.HELLO -> RowHelloBinding.bind(v).apply {
                title.text = r.title
                subtitle.text = r.subtitle
                subtitle.visibility = if (r.subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
            Row.DUE -> RowDueBinding.bind(v).apply {
                tag.text = r.meta
                tag.visibility = if (r.meta.isNullOrEmpty()) View.GONE else View.VISIBLE
                title.text = r.title
                subtitle.text = r.subtitle
                button.text = r.action
                button.setOnClickListener(click)
                button.visibility = if (click == null) View.GONE else View.VISIBLE
            }
            Row.ITEM_NOTE -> RowItemNoteBinding.bind(v).apply {
                text.text = r.title
                text.maxLines = if (r.open) Int.MAX_VALUE else 2
                // links work only when open: a movement method stops the two-line cut, and a closed note is one tap target
                val links = !(r.title as? Spanned)?.getSpans(0, r.title.length, ClickableSpan::class.java).isNullOrEmpty()
                text.movementMethod = if (r.open && links) LinkMovementMethod.getInstance() else null
                if (!r.open) { text.isClickable = false; text.isLongClickable = false; text.isFocusable = false }
                more.setText(if (r.open) R.string.note_less else R.string.note_more)
                more.setOnClickListener(click)
                more.visibility = if (r.open) View.VISIBLE else View.GONE
                text.tag = r
                // a closed note shows "Read more" only when the two lines cut it
                if (!r.open) text.post { if (text.tag === r && text.layout?.let { it.lineCount > 2 || it.getEllipsisCount(it.lineCount - 1) > 0 } == true) more.visibility = View.VISIBLE }
                root.setBackgroundResource(piece(edges[position]))
            }
            Row.SECTION -> RowSectionBinding.bind(v).apply {
                title.text = r.title
                count.text = r.meta
                arrow.setImageResource(if (r.open) R.drawable.ic_expand else R.drawable.ic_chevron)
                root.setBackgroundResource(piece(edges[position]))
                ViewCompat.setStateDescription(root, ctx.getString(if (r.open) R.string.close_section else R.string.open_section))
            }
            else -> RowItemBinding.bind(v).apply {
                title.text = r.title
                subtitle.text = r.subtitle
                subtitle.visibility = if (r.subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE
                meta.text = r.meta
                meta.visibility = if (r.meta.isNullOrEmpty()) View.GONE else View.VISIBLE
                meta.setTextColor(ContextCompat.getColor(ctx, if (r.alert) R.color.alert else R.color.text_secondary))
                badgeBox.visibility = if (r.badge == null && r.icon == 0 && r.logo == 0) View.GONE else View.VISIBLE
                val c = if (r.logo != 0) Color.WHITE else if (r.badgeColor != 0) r.badgeColor else ContextCompat.getColor(ctx, R.color.action_soft)
                ViewCompat.setBackgroundTintList(badgeBox, ColorStateList.valueOf(c))
                logo.visibility = if (r.logo != 0) View.VISIBLE else View.GONE
                if (r.logo != 0) logo.setImageResource(r.logo)
                badge.text = if (r.icon == 0 && r.logo == 0) r.badge else null
                badge.setTextColor(Brand.on(c, 3.0))
                icon.visibility = if (r.icon != 0) View.VISIBLE else View.GONE
                if (r.icon != 0) {
                    icon.setImageResource(r.icon)
                    ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(if (r.badgeColor != 0) Brand.on(c, 3.0) else ContextCompat.getColor(ctx, R.color.action)))
                }
                done.visibility = if (r.done) View.VISIBLE else View.GONE
                ringBox.visibility = if (r.progress >= 0) View.VISIBLE else View.GONE
                if (r.progress >= 0) { ring.progress = r.progress; ringText.text = Fmt.percent(r.progress) }
                chevron.visibility = if (click != null && !r.done && r.progress < 0) View.VISIBLE else View.GONE
                root.setBackgroundResource(piece(edges[position]))
            }
        }
        // grouped card pieces overlap by 1dp so the shared border reads as one divider line
        (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val e = edges[position]
            if (r.kind == Row.ITEM || r.kind == Row.ITEM_NOTE) lp.topMargin = if (e == MID || e == BOTTOM) -(ctx.resources.displayMetrics.density.toInt().coerceAtLeast(1)) else 0
            if (r.kind == Row.ITEM || r.kind == Row.ITEM_NOTE || r.kind == Row.SECTION) lp.bottomMargin = 0
            v.layoutParams = lp
        }
        if (r.kind != Row.DUE) {
            v.setOnClickListener(click)
            v.isClickable = click != null
            v.isFocusable = click != null
        }
    }

    companion object {
        const val SINGLE = 0
        const val TOP = 1
        const val MID = 2
        const val BOTTOM = 3

        fun piece(edge: Int) = when (edge) {
            TOP -> R.drawable.card_top
            MID -> R.drawable.card_mid
            BOTTOM -> R.drawable.card_bottom
            else -> R.drawable.card_single
        }

        /** Consecutive ITEMs form one card; an open SECTION starts a card that its ITEMs continue. */
        fun edgesOf(rows: List<Row>): IntArray {
            val out = IntArray(rows.size)
            var start = -1
            fun close(end: Int) {
                if (start < 0) return
                if (end == start) out[start] = SINGLE else {
                    out[start] = TOP
                    for (i in start + 1 until end) out[i] = MID
                    out[end] = BOTTOM
                }
                start = -1
            }
            rows.forEachIndexed { i, r ->
                when {
                    r.kind == Row.SECTION -> { close(i - 1); start = i }
                    r.kind == Row.ITEM || r.kind == Row.ITEM_NOTE -> if (start < 0) start = i
                    else -> close(i - 1)
                }
            }
            close(rows.size - 1)
            return out
        }
    }
}
