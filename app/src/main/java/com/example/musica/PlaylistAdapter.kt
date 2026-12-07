package com.example.musica

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.musica.databinding.ItemPlaylistBinding

data class PlaylistRow(
    val playlist: Playlist,
    val songCount: Int,
    val cover: Song?,
    val customCover: java.io.File?,
    val coverVersion: Long,
)

class PlaylistAdapter(
    private val onClick: (Playlist) -> Unit,
    private val onMore: (Playlist, View) -> Unit,
) : ListAdapter<PlaylistRow, PlaylistAdapter.Holder>(Diff) {

    inner class Holder(val b: ItemPlaylistBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemPlaylistBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = getItem(position)
        val b = holder.b
        b.name.text = row.playlist.name
        b.count.text = b.root.context.resources.getQuantityString(R.plurals.song_count, row.songCount, row.songCount)
        b.cover.load(row.customCover ?: row.cover?.art) {
            placeholder(R.drawable.ic_queue_music)
            error(R.drawable.ic_queue_music)
            fallback(R.drawable.ic_queue_music)
        }
        b.root.setOnClickListener { onClick(row.playlist) }
        b.more.setOnClickListener { onMore(row.playlist, it) }
    }

    private object Diff : DiffUtil.ItemCallback<PlaylistRow>() {
        override fun areItemsTheSame(a: PlaylistRow, b: PlaylistRow) = a.playlist.id == b.playlist.id
        override fun areContentsTheSame(a: PlaylistRow, b: PlaylistRow) = a == b
    }
}
