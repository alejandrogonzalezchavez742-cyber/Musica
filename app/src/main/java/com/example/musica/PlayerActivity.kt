package com.example.musica

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.PopupMenu
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import coil.load
import com.example.musica.databinding.ActivityPlayerBinding
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

/** Pantalla completa de reproducción, con la portada grande y el fondo difuminado. */
class PlayerActivity : AppCompatActivity() {

    private lateinit var b: ActivityPlayerBinding
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var userSeeking = false
    private var shownArt: String? = null

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    private val currentSongId get() = controller?.currentMediaItem?.mediaId?.toLongOrNull()

    private val pickImage = registerForActivityResult(PickVisualMedia()) { uri ->
        val id = currentSongId ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val ok = CoverStore.set(this@PlayerActivity, CoverStore.songKey(id), uri)
            toast(getString(if (ok) R.string.image_saved else R.string.image_error))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(b.root)

        ViewCompat.setOnApplyWindowInsetsListener(b.content) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        // Fondo difuminado (Android 12+). En versiones anteriores se usa una imagen muy pequeña ampliada.
        if (Build.VERSION.SDK_INT >= 31) {
            b.bgArt.setRenderEffect(RenderEffect.createBlurEffect(80f, 80f, Shader.TileMode.CLAMP))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = close()
        })
        b.close.setOnClickListener { close() }
        b.more.setOnClickListener { showMenu() }
        b.art.setOnLongClickListener { pickCover(); true }

        b.playPause.setOnClickListener { controller?.togglePlayPause() }
        b.next.setOnClickListener { controller?.seekToNext() }
        b.previous.setOnClickListener { controller?.seekToPrevious() }
        b.rewind.setOnClickListener {
            controller?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) }
        }
        b.forward.setOnClickListener {
            controller?.let {
                val target = it.currentPosition + 30_000
                if (it.duration > 0 && target >= it.duration) it.seekToNext() else it.seekTo(target)
            }
        }
        b.shuffle.setOnClickListener { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
        b.repeat.setOnClickListener { controller?.cycleRepeat() }
        b.favorite.setOnClickListener { currentSongId?.let(Library::toggleFavorite) }

        b.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) b.position.text = formatTime(progress.toLong())
            }
            override fun onStartTrackingTouch(sb: SeekBar) { userSeeking = true }
            override fun onStopTrackingTouch(sb: SeekBar) {
                userSeeking = false
                controller?.seekTo(sb.progress.toLong())
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { Library.state.collect { refresh() } }
                launch { CoverStore.changes.collect { shownArt = null; refresh() } }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        controllerFuture = connectController { c ->
            controller = c
            c.addListener(listener)
            refresh()
        }
        handler.post(tick)
    }

    override fun onStop() {
        handler.removeCallbacks(tick)
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    private fun close() {
        finish()
        slideTransition(opening = false)
    }

    private fun pickCover() {
        if (currentSongId == null) return
        pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
    }

    private fun showMenu() {
        val id = currentSongId ?: return
        val key = CoverStore.songKey(id)
        PopupMenu(this, b.more).apply {
            menu.add(0, 1, 0, R.string.change_image)
            if (CoverStore.has(key)) menu.add(0, 2, 1, R.string.remove_image)
            menu.add(0, 3, 2, R.string.add_to_playlist)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> pickCover()
                    2 -> CoverStore.remove(key)
                    3 -> choosePlaylistFor(id)
                }
                true
            }
            show()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    private fun refresh() {
        val c = controller ?: return
        val item = c.currentMediaItem
        if (item == null) { close(); return } // no hay nada sonando
        val meta = item.mediaMetadata
        val id = item.mediaId.toLongOrNull()

        b.title.text = meta.title
        b.title.isSelected = true
        b.artist.text = listOfNotNull(meta.artist ?: getString(R.string.unknown_artist), meta.albumTitle)
            .joinToString(" • ")
        b.header.text = meta.albumTitle ?: getString(R.string.now_playing)

        val artKey = "${item.mediaId}:${CoverStore.changes.value}"
        if (shownArt != artKey && id != null) {
            shownArt = artKey
            val art = SongArt(Song.songUri(id))
            b.art.load(art) {
                placeholder(R.drawable.ic_launcher_foreground_art)
                error(R.drawable.ic_launcher_foreground_art)
            }
            b.bgArt.load(art) {
                // Imagen pequeña: al ampliarla se ve difuminada también en Android < 12.
                size(if (Build.VERSION.SDK_INT >= 31) 256 else 24)
                error(null as android.graphics.drawable.Drawable?)
                listener(onError = { _, _ -> b.bgArt.setImageDrawable(null) })
            }
        }

        val fav = id != null && Library.isFavorite(id)
        b.favorite.setImageResource(if (fav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
        b.favorite.imageTintList = android.content.res.ColorStateList.valueOf(
            getColor(if (fav) R.color.heart else R.color.white)
        )

        b.playPauseIcon.setImageResource(if (c.isPlaying) R.drawable.ic_pause else R.drawable.ic_play)

        val on = getColor(R.color.accent)
        val off = 0xB3FFFFFF.toInt()
        b.shuffle.setColorFilter(if (c.shuffleModeEnabled) on else off)
        b.repeat.setImageResource(if (c.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat)
        b.repeat.setColorFilter(if (c.repeatMode != Player.REPEAT_MODE_OFF) on else off)
        b.previous.isEnabled = true
        b.next.alpha = if (c.hasNextMediaItem()) 1f else 0.4f
        b.favorite.isVisible = id != null

        updateProgress()
    }

    private fun updateProgress() {
        val c = controller ?: return
        val duration = c.duration.takeIf { it > 0 } ?: 0L
        b.seekBar.max = duration.toInt()
        b.duration.text = formatTime(duration)
        if (!userSeeking) {
            b.seekBar.progress = c.currentPosition.toInt()
            b.position.text = formatTime(c.currentPosition)
        }
        b.seekBar.isEnabled = duration > 0
    }
}
