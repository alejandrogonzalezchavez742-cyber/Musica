package com.example.musica

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.musica.databinding.DialogNameBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.common.util.concurrent.ListenableFuture

// ---------- Conexión con el servicio de reproducción ----------

fun Activity.connectController(onReady: (MediaController) -> Unit): ListenableFuture<MediaController> {
    val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
    val future = MediaController.Builder(this, token).buildAsync()
    future.addListener({
        if (!future.isCancelled) runCatching { future.get() }.getOrNull()?.let(onReady)
    }, ContextCompat.getMainExecutor(this))
    return future
}

fun Player.togglePlayPause() {
    if (isPlaying) { pause(); return }
    if (playbackState == Player.STATE_ENDED) seekTo(currentMediaItemIndex, 0)
    if (playbackState == Player.STATE_IDLE) prepare()
    play()
}

fun Player.cycleRepeat() {
    repeatMode = when (repeatMode) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }
}

// ---------- Diálogos de listas ----------

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun AppCompatActivity.askPlaylistName(current: String?, onOk: (String) -> Unit) {
    val d = DialogNameBinding.inflate(layoutInflater)
    d.nameInput.setText(current)
    d.nameInput.setSelection(d.nameInput.text?.length ?: 0)
    val dialog = MaterialAlertDialogBuilder(this)
        .setTitle(if (current == null) R.string.new_playlist else R.string.rename)
        .setView(d.root)
        .setPositiveButton(if (current == null) R.string.create else R.string.save, null)
        .setNegativeButton(R.string.cancel, null)
        .create()
    dialog.setOnShowListener {
        d.nameInput.requestFocus()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = d.nameInput.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                d.nameLayout.error = getString(R.string.playlist_name)
            } else {
                onOk(name)
                dialog.dismiss()
            }
        }
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    dialog.show()
}

fun AppCompatActivity.choosePlaylistFor(songId: Long) {
    val lists = Library.state.value.playlists
    val names = (listOf(getString(R.string.new_playlist_ellipsis)) + lists.map { it.name }).toTypedArray()
    MaterialAlertDialogBuilder(this)
        .setTitle(R.string.add_to_playlist)
        .setItems(names) { _, which ->
            if (which == 0) {
                askPlaylistName(null) { name ->
                    val p = Library.createPlaylist(name)
                    Library.addToPlaylist(p.id, songId)
                    toast(getString(R.string.added_to, name))
                }
            } else {
                val p = lists[which - 1]
                val added = Library.addToPlaylist(p.id, songId)
                toast(getString(if (added) R.string.added_to else R.string.already_in, p.name))
            }
        }
        .show()
}

// ---------- Animación al abrir/cerrar el reproductor ----------

@Suppress("DEPRECATION")
fun Activity.slideTransition(opening: Boolean) {
    val enter = if (opening) R.anim.slide_up else R.anim.stay
    val exit = if (opening) R.anim.stay else R.anim.slide_down
    if (Build.VERSION.SDK_INT >= 34) {
        overrideActivityTransition(
            if (opening) Activity.OVERRIDE_TRANSITION_OPEN else Activity.OVERRIDE_TRANSITION_CLOSE,
            enter, exit,
        )
    } else {
        overridePendingTransition(enter, exit)
    }
}
