package com.ekranix.tv

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.ekranix.tv.databinding.ItemChannelBinding
import com.ekranix.tv.databinding.ItemGroupBinding

class ChannelAdapter(
    private val onClick: (Int) -> Unit,
    private val onLongClick: (Channel) -> Unit,
) : RecyclerView.Adapter<ChannelAdapter.Holder>() {

    var items: List<Channel> = emptyList()
        private set
    private var favorites: Set<String> = emptySet()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Channel>, favs: Set<String>) {
        items = list
        favorites = favs
        notifyDataSetChanged()
    }

    inner class Holder(val b: ItemChannelBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemChannelBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: Holder, position: Int) {
        val ch = items[position]
        h.b.name.text = ch.name
        h.b.group.text = ch.group
        h.b.fav.isVisible = ch.url in favorites
        h.b.logo.load(ch.logo.ifBlank { null }) {
            crossfade(true)
            placeholder(R.drawable.ic_tv)
            error(R.drawable.ic_tv)
            fallback(R.drawable.ic_tv)
        }
        h.b.root.setOnClickListener { onClick(h.bindingAdapterPosition) }
        h.b.root.setOnLongClickListener { onLongClick(ch); true }
    }
}

class GroupAdapter(private val onSelect: (String) -> Unit) :
    RecyclerView.Adapter<GroupAdapter.Holder>() {

    private var items: List<String> = emptyList()
    private var selected: String = ""

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<String>, selectedGroup: String) {
        items = list
        selected = selectedGroup
        notifyDataSetChanged()
    }

    inner class Holder(val b: ItemGroupBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = items.size

    @SuppressLint("NotifyDataSetChanged")
    override fun onBindViewHolder(h: Holder, position: Int) {
        val g = items[position]
        h.b.root.text = g
        h.b.root.isSelected = g == selected
        h.b.root.setOnClickListener {
            selected = g
            notifyDataSetChanged()
            onSelect(g)
        }
    }
}
