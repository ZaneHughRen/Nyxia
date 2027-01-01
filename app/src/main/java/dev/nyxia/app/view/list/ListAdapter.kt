package dev.nyxia.app.view.list

import android.os.Build
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import dev.nyxia.app.R
import dev.nyxia.app.bean.InstalledAppBean
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.view.base.SquircleIconDrawable
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nativeRowBackground
import dev.nyxia.app.view.base.nxTick

/**
 * Adapter of the "add app" list. The list is rendered as steps: the APK entry
 * first, then the device's installed apps grouped in a rounded nx_group card
 * when the search box is empty, or as plain rows while filtering.
 */
class ListAdapter(
    private val onChooseApk: () -> Unit,
    private val onAppClick: (InstalledAppBean) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed class Item {
        object Apk : Item()
        object Section : Item()
        data class Empty(val search: Boolean) : Item()
        data class Divider(val wasIndented: Boolean) : Item()
        data class App(val bean: InstalledAppBean) : Item()
    }

    private val items = mutableListOf<Item>()

    fun submit(installed: List<InstalledAppBean>, query: String) {
        val q = query.trim()
        val visible = if (q.isEmpty()) installed else installed.filter {
            it.name.contains(q, true) || it.packageName.contains(q, true)
        }
        items.clear()
        items.add(Item.Apk)
        if (q.isEmpty()) {
            if (visible.isEmpty()) {
                items.add(Item.Empty(search = false))
            } else {
                items.add(Item.Section)
                visible.forEachIndexed { index, bean ->
                    if (index > 0) items.add(Item.Divider(true))
                    items.add(Item.App(bean))
                }
            }
        } else if (visible.isEmpty()) {
            items.add(Item.Empty(search = true))
        } else {
            visible.forEachIndexed { index, bean ->
                if (index > 0) items.add(Item.Divider(false))
                items.add(Item.App(bean))
            }
        }
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        Item.Apk -> TYPE_APK
        Item.Section -> TYPE_SECTION
        is Item.Empty -> TYPE_EMPTY
        is Item.Divider -> TYPE_DIVIDER
        is Item.App -> TYPE_APP
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_APK -> BoxHolder(inflate(inflater, R.layout.list_item_apk, parent))
            TYPE_SECTION -> SectionHolder(inflate(inflater, R.layout.list_item_group, parent))
            TYPE_EMPTY -> EmptyHolder(inflate(inflater, R.layout.list_state_empty, parent))
            TYPE_DIVIDER -> DividerHolder(inflate(inflater, R.layout.list_item_divider, parent))
            else -> AppHolder(inflate(inflater, R.layout.list_item_package, parent))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is BoxHolder -> holder.bind()
            is SectionHolder -> holder.bind()
            is EmptyHolder -> holder.bind((items[position] as Item.Empty).search)
            is DividerHolder -> (items[position] as Item.Divider).let { holder.bind(it.wasIndented) }
            is AppHolder -> {
                val row = holder.itemView
                if (row.context.nativeStyle) {
                    val first = items.getOrNull(position - 1) !is Item.Divider
                    row.background = row.nativeRowBackground(first, position == items.lastIndex)
                    val side = row.resources.getDimensionPixelSize(R.dimen.native_inset)
                    val vertical = (8 * row.resources.displayMetrics.density).toInt()
                    row.setPaddingRelative(side, vertical, side, vertical)
                }
                holder.bind((items[position] as Item.App).bean)
            }
        }
    }

    private fun inflate(inflater: LayoutInflater, layout: Int, parent: ViewGroup): View {
        val row = inflater.inflate(layout, parent, false)
        if (!row.context.nativeStyle) return row
        val res = row.resources
        when (layout) {
            R.layout.list_item_group -> row.background = null
            R.layout.list_item_apk -> {
                row.background = row.nativeRowBackground(first = true, last = true)
                (row.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin = res.getDimensionPixelSize(R.dimen.native_gap)
            }
            R.layout.list_item_package -> {
                // Native rows draw their own ripple as the background.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) row.foreground = null
                row.minimumHeight = res.getDimensionPixelSize(R.dimen.native_two_line)
                val column = res.getDimensionPixelSize(R.dimen.native_icon_column)
                val picture = row.findViewById<ImageView>(R.id.icon).parent as View
                picture.layoutParams = picture.layoutParams.apply { width = column; height = column }
                val text = row.findViewById<TextView>(R.id.name).parent as View
                (text.layoutParams as LinearLayout.LayoutParams).marginStart = res.getDimensionPixelSize(R.dimen.native_label_inset) -
                    res.getDimensionPixelSize(R.dimen.native_inset) - column
                row.findViewById<TextView>(R.id.pkg).textSize = 15f
            }
        }
        return row
    }

    private fun press(view: View) {
        if (!view.context.nativeStyle || !view.context.animationsEnabled()) return
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
                }
            }
            false
        }
    }

    private inner class BoxHolder(view: View) : RecyclerView.ViewHolder(view) {
        init {
            press(view)
            view.setOnClickListener {
                if (view.context.nativeStyle) view.nxTick()
                onChooseApk()
            }
        }

        fun bind() {}
    }

    private inner class SectionHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title = view.findViewById<TextView>(R.id.sectionTitle)

        fun bind() {
            title.setText(R.string.list_section_installed)
            title.visibility = View.VISIBLE
        }
    }

    private inner class EmptyHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val title = view.findViewById<TextView>(R.id.stateEmptyTitle)
        private val hint = view.findViewById<TextView>(R.id.stateEmptyHint)

        fun bind(search: Boolean) {
            title.setText(if (search) R.string.list_search_empty_title else R.string.list_empty_title)
            hint.setText(if (search) R.string.list_search_empty_hint else R.string.list_empty_hint)
        }
    }

    private inner class DividerHolder(view: View) : RecyclerView.ViewHolder(view) {
        fun bind(indented: Boolean) {
            val lp = itemView.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            val d = itemView.resources.displayMetrics.density
            if (itemView.context.nativeStyle) {
                lp.marginStart = itemView.resources.getDimensionPixelSize(R.dimen.native_label_inset)
                lp.marginEnd = 0
            } else lp.marginStart = ((if (indented) 60 else 18) * d).toInt()
            itemView.layoutParams = lp
        }
    }

    private inner class AppHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val icon = view.findViewById<ImageView>(R.id.icon)
        private val name = view.findViewById<TextView>(R.id.name)
        private val packageName = view.findViewById<TextView>(R.id.pkg)

        init {
            press(view)
        }

        fun bind(bean: InstalledAppBean) {
            icon.setImageDrawable(bean.icon?.let { SquircleIconDrawable(it) })
            name.text = bean.name
            packageName.text = bean.packageName
            packageName.visibility = if (packageName.text.isEmpty()) View.GONE else View.VISIBLE
            itemView.setOnClickListener {
                if (itemView.context.nativeStyle) itemView.nxTick()
                onAppClick(bean)
            }
        }
    }

    companion object {
        private const val TYPE_APK = 0
        private const val TYPE_SECTION = 1
        private const val TYPE_EMPTY = 2
        private const val TYPE_DIVIDER = 3
        private const val TYPE_APP = 4
    }
}
