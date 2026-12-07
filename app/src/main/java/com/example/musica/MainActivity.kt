package com.example.musica

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.PopupMenu
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.example.musica.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private enum class Tab { SONGS, FAVORITES, TOP, PLAYLISTS }

    private lateinit var b: ActivityMainBinding
    private lateinit var songAdapter: SongAdapter
    private lateinit var playlistAdapter: PlaylistAdapter

    private var allSongs: List<Song> = emptyList()
    private var songById: Map<Long, Song> = emptyMap()
    private var loaded = false
    private var permissionMissing = false

    private var tab = Tab.SONGS
    private var openPlaylistId: Long? = null
    /** Canciones que se ven ahora en pantalla (lo que se reproduce al tocar una). */
    private var visibleSongs: List<Song> = emptyList()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /** A qué canción o lista se le va a poner la imagen que se elija. */
    private var pendingCoverKey: String? = null
    private val pickImage = registerForActivityResult(PickVisualMedia()) { uri ->
        val key = pendingCoverKey ?: return@registerForActivityResult
        pendingCoverKey = null
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val ok = CoverStore.set(this@MainActivity, key, uri)
            toast(getString(if (ok) R.string.image_saved else R.string.image_error))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val progressTick = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    private val backToPlaylists = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closePlaylist()
    }

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasAudioPermission()) loadSongs() else {
                permissionMissing = true
                render()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, backToPlaylists)
        setupToolbar()

        songAdapter = SongAdapter(
            onClick = { position -> playSongs(visibleSongs, position) },
            onFavorite = { Library.toggleFavorite(it.id) },
            onMore = ::showSongMenu,
        )
        playlistAdapter = PlaylistAdapter(
            onClick = { openPlaylist(it.id) },
            onMore = ::showPlaylistMenu,
        )
        b.songList.layoutManager = LinearLayoutManager(this)
        b.songList.adapter = songAdapter

        b.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t: TabLayout.Tab) {
                tab = Tab.entries[t.position]
                openPlaylistId = null
                render()
                b.songList.scrollToPosition(0)
            }
            override fun onTabUnselected(t: TabLayout.Tab) {}
            override fun onTabReselected(t: TabLayout.Tab) {
                if (openPlaylistId != null) closePlaylist() else b.songList.smoothScrollToPosition(0)
            }
        })

        b.search.doAfterTextChanged { render() }
        b.search.setOnEditorActionListener { v, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) { v.clearFocus(); true } else false
        }
        b.newPlaylist.setOnClickListener { askPlaylistName(null) { name -> Library.createPlaylist(name) } }
        setupMiniPlayer()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    Library.state.collect {
                        render()
                        refreshPlayerUi()
                    }
                }
                launch {
                    CoverStore.changes.collect {
                        songAdapter.notifyDataSetChanged()
                        shownArtKey = null
                        render()
                        refreshPlayerUi()
                    }
                }
            }
        }

        requestOrLoad()
    }

    override fun onStart() {
        super.onStart()
        controllerFuture = connectController { c ->
            controller = c
            c.addListener(playerListener)
            refreshPlayerUi()
        }
        handler.post(progressTick)
    }

    override fun onResume() {
        super.onResume()
        if (!loaded && hasAudioPermission()) loadSongs()
    }

    override fun onStop() {
        handler.removeCallbacks(progressTick)
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    // ---------- Barra superior ----------

    private fun setupToolbar() {
        b.toolbar.inflateMenu(R.menu.main)
        b.toolbar.setNavigationOnClickListener { closePlaylist() }
        b.toolbar.setOnMenuItemClickListener { item ->
            val playlist = currentPlaylist()
            when (item.itemId) {
                R.id.action_refresh -> requestOrLoad()
                R.id.action_play_all -> if (visibleSongs.isNotEmpty()) playSongs(visibleSongs, 0)
                R.id.action_rename -> playlist?.let { renamePlaylist(it) }
                R.id.action_delete -> playlist?.let { confirmDelete(it) }
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
    }

    private fun updateToolbar(playlist: Playlist?) {
        val menu = b.toolbar.menu
        if (playlist != null) {
            b.toolbar.title = playlist.name
            b.toolbar.subtitle =
                resources.getQuantityString(R.plurals.song_count, visibleSongs.size, visibleSongs.size)
            b.toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
            b.toolbar.setNavigationContentDescription(R.string.back)
        } else {
            b.toolbar.setTitle(R.string.app_name)
            b.toolbar.subtitle = if (loaded) {
                resources.getQuantityString(R.plurals.song_count, allSongs.size, allSongs.size)
            } else null
            b.toolbar.navigationIcon = null
        }
        menu.findItem(R.id.action_rename).isVisible = playlist != null
        menu.findItem(R.id.action_delete).isVisible = playlist != null
        menu.findItem(R.id.action_play_all).isVisible = tab != Tab.PLAYLISTS || playlist != null
        backToPlaylists.isEnabled = playlist != null
    }

    // ---------- Permisos y carga ----------

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun requestOrLoad() {
        val needNotif = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (hasAudioPermission()) {
            loadSongs()
            if (needNotif) permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        } else {
            val perms = buildList {
                add(audioPermission)
                if (needNotif) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(perms.toTypedArray())
        }
    }

    private fun loadSongs() {
        permissionMissing = false
        b.loading.isVisible = true
        b.emptyState.isVisible = false
        lifecycleScope.launch {
            val songs = withContext(Dispatchers.IO) { MusicScanner.loadSongs(applicationContext) }
            allSongs = songs
            songById = songs.associateBy { it.id }
            loaded = true
            b.loading.isVisible = false
            render()
        }
    }

    // ---------- Contenido de la pantalla ----------

    private fun currentPlaylist(): Playlist? =
        openPlaylistId?.let { id -> Library.state.value.playlists.find { it.id == id } }

    private fun matches(song: Song, q: String) = q.isEmpty() ||
        song.title.contains(q, true) ||
        song.artist?.contains(q, true) == true ||
        song.album?.contains(q, true) == true

    private fun render() {
        if (!::b.isInitialized) return
        val lib = Library.state.value
        val q = b.search.text?.toString()?.trim().orEmpty()

        if (openPlaylistId != null && currentPlaylist() == null) openPlaylistId = null
        val playlist = currentPlaylist()
        val showingPlaylists = tab == Tab.PLAYLISTS && playlist == null

        b.newPlaylist.isVisible = showingPlaylists && !permissionMissing
        val emptyMsg: Int

        if (showingPlaylists) {
            if (b.songList.adapter !== playlistAdapter) b.songList.adapter = playlistAdapter
            val rows = lib.playlists
                .filter { q.isEmpty() || it.name.contains(q, true) }
                .map { p ->
                    val songs = p.songIds.mapNotNull(songById::get)
                    val key = CoverStore.playlistKey(p.id)
                    PlaylistRow(p, songs.size, songs.firstOrNull(), CoverStore.file(key), CoverStore.version(key))
                }
            playlistAdapter.submitList(rows)
            visibleSongs = emptyList()
            emptyMsg = when {
                rows.isNotEmpty() -> 0
                lib.playlists.isEmpty() -> R.string.no_playlists
                else -> R.string.no_results
            }
        } else {
            if (b.songList.adapter !== songAdapter) b.songList.adapter = songAdapter
            val base: List<Song> = when {
                playlist != null -> playlist.songIds.mapNotNull(songById::get)
                tab == Tab.FAVORITES -> allSongs.filter { it.id in lib.favorites }
                tab == Tab.TOP -> allSongs
                    .filter { (lib.playCounts[it.id] ?: 0) > 0 }
                    .sortedByDescending { lib.playCounts[it.id] }
                    .take(100)
                else -> allSongs
            }
            val isTop = tab == Tab.TOP && playlist == null
            val rows = base.withIndex()
                .filter { matches(it.value, q) }
                .map { (i, s) ->
                    SongRow(
                        song = s,
                        favorite = s.id in lib.favorites,
                        rank = if (isTop) i + 1 else null,
                        playCount = if (isTop) lib.playCounts[s.id] else null,
                    )
                }
            visibleSongs = rows.map { it.song }
            songAdapter.submitList(rows)
            emptyMsg = when {
                rows.isNotEmpty() -> 0
                base.isNotEmpty() -> R.string.no_results
                playlist != null -> R.string.empty_playlist
                tab == Tab.FAVORITES -> R.string.no_favorites
                tab == Tab.TOP -> R.string.no_top
                else -> R.string.no_songs
            }
        }

        updateToolbar(playlist)

        when {
            permissionMissing -> showPermissionNeeded()
            loaded && emptyMsg != 0 -> {
                b.emptyState.isVisible = true
                b.emptyText.setText(emptyMsg)
                b.emptyButton.isVisible = false
            }
            else -> b.emptyState.isVisible = false
        }
    }

    private fun showPermissionNeeded() {
        b.loading.isVisible = false
        b.emptyState.isVisible = true
        b.emptyText.setText(R.string.no_permission)
        b.emptyButton.isVisible = true
        if (shouldShowRequestPermissionRationale(audioPermission)) {
            b.emptyButton.setText(R.string.grant_permission)
            b.emptyButton.setOnClickListener { requestOrLoad() }
        } else {
            b.emptyButton.setText(R.string.open_settings)
            b.emptyButton.setOnClickListener {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
                )
            }
        }
    }

    // ---------- Listas e imágenes ----------

    private fun openPlaylist(id: Long) {
        openPlaylistId = id
        render()
        b.songList.scrollToPosition(0)
    }

    private fun closePlaylist() {
        openPlaylistId = null
        render()
    }

    private fun pickCoverFor(key: String) {
        pendingCoverKey = key
        pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    private fun renamePlaylist(p: Playlist) =
        askPlaylistName(p.name) { Library.renamePlaylist(p.id, it) }

    private fun confirmDelete(p: Playlist) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.delete_playlist_q, p.name))
            .setMessage(R.string.delete_playlist_msg)
            .setPositiveButton(R.string.delete) { _, _ ->
                if (openPlaylistId == p.id) openPlaylistId = null
                Library.deletePlaylist(p.id)
                CoverStore.remove(CoverStore.playlistKey(p.id))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showPlaylistMenu(p: Playlist, anchor: View) {
        val key = CoverStore.playlistKey(p.id)
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.play_all)
            menu.add(0, 4, 1, R.string.change_image)
            if (CoverStore.has(key)) menu.add(0, 5, 2, R.string.remove_image)
            menu.add(0, 2, 3, R.string.rename)
            menu.add(0, 3, 4, R.string.delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> p.songIds.mapNotNull(songById::get).takeIf { s -> s.isNotEmpty() }
                        ?.let { s -> playSongs(s, 0) }
                    2 -> renamePlaylist(p)
                    3 -> confirmDelete(p)
                    4 -> pickCoverFor(key)
                    5 -> CoverStore.remove(key)
                }
                true
            }
            show()
        }
    }

    private fun showSongMenu(song: Song, anchor: View) {
        val playlist = currentPlaylist()
        val key = CoverStore.songKey(song.id)
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.play_next)
            menu.add(0, 2, 1, R.string.add_to_playlist)
            menu.add(0, 4, 2, R.string.change_image)
            if (CoverStore.has(key)) menu.add(0, 5, 3, R.string.remove_image)
            if (playlist != null) menu.add(0, 3, 4, R.string.remove_from_playlist)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> playNext(song)
                    2 -> choosePlaylistFor(song.id)
                    3 -> playlist?.let { p -> Library.removeFromPlaylist(p.id, song.id) }
                    4 -> pickCoverFor(key)
                    5 -> CoverStore.remove(key)
                }
                true
            }
            show()
        }
    }

    // ---------- Reproducción ----------

    private fun playSongs(songs: List<Song>, position: Int) {
        val c = controller ?: return
        c.setMediaItems(songs.map(Song::toMediaItem), position, 0L)
        c.prepare()
        c.play()
    }

    private fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playSongs(listOf(song), 0)
        } else {
            val index = c.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: c.mediaItemCount
            c.addMediaItem(index, song.toMediaItem())
            toast(getString(R.string.will_play_next))
        }
    }

    private fun openFullPlayer() {
        if (controller?.currentMediaItem == null) return
        startActivity(Intent(this, PlayerActivity::class.java))
        slideTransition(opening = true)
    }

    private fun setupMiniPlayer() {
        b.player.setOnClickListener { openFullPlayer() }
        b.playPause.setOnClickListener {
            val c = controller ?: return@setOnClickListener
            if (c.mediaItemCount == 0) {
                if (visibleSongs.isNotEmpty()) playSongs(visibleSongs, 0)
            } else {
                c.togglePlayPause()
            }
        }
        b.next.setOnClickListener { controller?.seekToNext() }
        b.playerFavorite.setOnClickListener {
            controller?.currentMediaItem?.mediaId?.toLongOrNull()?.let(Library::toggleFavorite)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refreshPlayerUi()
    }

    private var shownArtKey: String? = "inicial"

    private fun refreshPlayerUi() {
        if (!::b.isInitialized) return
        val c = controller
        val item = c?.currentMediaItem
        val meta = item?.mediaMetadata
        val songId = item?.mediaId?.toLongOrNull()

        b.playerTitle.text = meta?.title ?: getString(R.string.nothing_playing)
        b.playerTitle.isSelected = true
        b.playerArtist.text = meta?.artist ?: ""
        b.playerArtist.isVisible = meta?.artist != null

        if (shownArtKey != item?.mediaId) {
            shownArtKey = item?.mediaId
            b.playerArt.load(songId?.let { SongArt(Song.songUri(it)) }) {
                placeholder(R.drawable.ic_launcher_foreground_art)
                error(R.drawable.ic_launcher_foreground_art)
                fallback(R.drawable.ic_launcher_foreground_art)
            }
        }

        val fav = songId != null && Library.isFavorite(songId)
        b.playerFavorite.isVisible = songId != null
        b.playerFavorite.setImageResource(if (fav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        b.playerFavorite.imageTintList = android.content.res.ColorStateList.valueOf(
            getColor(if (fav) R.color.heart else R.color.white)
        )
        b.playPauseIcon.setImageResource(if (c?.isPlaying == true) R.drawable.ic_pause else R.drawable.ic_play)
        b.next.alpha = if (c?.hasNextMediaItem() == true) 1f else 0.4f

        songAdapter.playingId = item?.mediaId
        updateProgress()
    }

    private fun updateProgress() {
        val c = controller ?: return
        val duration = c.duration
        b.miniProgress.progress =
            if (duration > 0) (c.currentPosition * 1000 / duration).toInt() else 0
    }
}
