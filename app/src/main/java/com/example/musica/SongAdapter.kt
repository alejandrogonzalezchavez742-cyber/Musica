package com.example.musica

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.musica.databinding.ItemSongBinding
import com.google.android.material.color.MaterialColors

data class SongRow(
    val song: Song,
    val favorite: Boolean,
    val rank: Int? = null,      // posición en "Más escuchadas"
    val playCount: Int? = null, // veces escuchada
)

class SongAdapter(
    private val onClick: (position: Int) -> Unit,
    private val onFavorite: (Song) -> Unit,
    private val onMore: (Song, View) -> Unit,
) : ListAdapter<SongRow, SongAdapter.Holder>(Diff) {

    var playingId: String? = null
        set(value) {
            if (field == value) return
            val old = field
            field = value
            currentList.forEachIndexed { i, r ->
                val id = r.song.id.toString()
                if (id == old || id == value) notifyItemChanged(i)
            }
        }

    inner class Holder(val b: ItemSongBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemSongBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        val song = row.song
        val b = holder.b
        val ctx = b.root.context

        b.rank.isVisible = row.rank != null
        b.rank.text = row.rank?.toString()

        b.title.text = song.title
        b.subtitle.text = listOfNotNull(
            song.artist ?: ctx.getString(R.string.unknown_artist),
            row.playCount?.let { ctx.resources.getQuantityString(R.plurals.play_count, it, it) } ?: song.album,
        ).joinToString(" · ")
        b.length.text = formatTime(song.durationMs)

        val playing = song.id.toString() == playingId
        b.title.setTextColor(
            MaterialColors.getColor(
                b.title,
                if (playing) androidx.appcompat.R.attr.colorPrimary
                else com.google.android.material.R.attr.colorOnSurface,
            )
        )

        b.art.load(song.art) {
            placeholder(R.drawable.ic_launcher_foreground_art)
            error(R.drawable.ic_launcher_foreground_art)
        }

        b.favorite.setImageResource(if (row.favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        if (row.favorite) b.favorite.setColorFilter(ctx.getColor(R.color.heart)) else b.favorite.clearColorFilter()

        b.root.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onClick(pos)
        }
        b.favorite.setOnClickListener { onFavorite(song) }
        b.more.setOnClickListener { onMore(song, it) }
    }

    private object Diff : DiffUtil.ItemCallback<SongRow>() {
        override fun areItemsTheSame(a: SongRow, b: SongRow) = a.song.id == b.song.id
        override fun areContentsTheSame(a: SongRow, b: SongRow) = a == b
    }
}
