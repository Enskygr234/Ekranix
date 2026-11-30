package com.ekranix.tv

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.ekranix.tv.databinding.ActivityMainBinding
import com.ekranix.tv.databinding.DialogXtreamBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var repo: PlaylistRepository

    private var all: List<Channel> = emptyList()
    private var selectedGroup = ""

    private val channelAdapter = ChannelAdapter(onClick = ::play, onLongClick = ::toggleFavorite)
    private val groupAdapter = GroupAdapter { g -> selectedGroup = g; applyFilter() }

    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::importFile)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        repo = PlaylistRepository(this)
        selectedGroup = getString(R.string.group_all)

        // Android 15 kenardan kenara çizim: sistem çubukları için boşluk bırak
        val base = b.root.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.updatePadding(left = base + bars.left, top = base + bars.top, right = base + bars.right, bottom = base + bars.bottom)
            insets
        }

        b.groups.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.groups.adapter = groupAdapter

        val widthDp = resources.configuration.screenWidthDp
        b.channels.layoutManager = GridLayoutManager(this, (widthDp / 340).coerceIn(1, 4))
        b.channels.adapter = channelAdapter

        b.search.doAfterTextChanged { applyFilter() }
        b.refresh.setOnClickListener { load(forceRefresh = true) }
        b.settings.setOnClickListener { showSourceDialog() }
        Cast.setUpButton(this, b.castButton)
        b.addSource.setOnClickListener { showSourceDialog() }

        if (repo.hasSource) load(forceRefresh = false) else showEmpty(getString(R.string.empty_no_source), true)
    }

    private fun load(forceRefresh: Boolean) {
        if (!repo.hasSource) { showSourceDialog(); return }
        b.progress.isVisible = true
        b.empty.isVisible = false
        lifecycleScope.launch {
            runCatching { repo.load(forceRefresh) }
                .onSuccess { list ->
                    all = list
                    buildGroups()
                    applyFilter()
                    if (forceRefresh) toast(getString(R.string.loaded, list.size))
                }
                .onFailure { e ->
                    all = emptyList()
                    applyFilter()
                    showEmpty(getString(R.string.error_load, e.message ?: e.javaClass.simpleName), true)
                }
            b.progress.isVisible = false
        }
    }

    private fun buildGroups() {
        val groups = all.map { it.group }.distinct().sorted()
        val list = listOf(getString(R.string.group_all), getString(R.string.group_favorites)) + groups
        if (selectedGroup !in list) selectedGroup = list.first()
        groupAdapter.submit(list, selectedGroup)
    }

    private fun applyFilter() {
        val q = b.search.text?.toString()?.trim().orEmpty()
        val favs = repo.favorites
        val list = all.filter { ch ->
            val groupOk = when (selectedGroup) {
                getString(R.string.group_all) -> true
                getString(R.string.group_favorites) -> ch.url in favs
                else -> ch.group == selectedGroup
            }
            groupOk && (q.isEmpty() || ch.name.contains(q, ignoreCase = true))
        }
        channelAdapter.submit(list, favs)
        when {
            all.isEmpty() -> Unit
            list.isEmpty() -> showEmpty(getString(R.string.empty_no_match), false)
            else -> b.empty.isVisible = false
        }
    }

    private fun showEmpty(message: String, withButton: Boolean) {
        b.emptyText.text = message
        b.addSource.isVisible = withButton
        b.empty.isVisible = true
    }

    private fun play(position: Int) {
        if (position < 0) return
        ChannelStore.channels = channelAdapter.items
        ChannelStore.index = position
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    private fun toggleFavorite(ch: Channel) {
        repo.toggleFavorite(ch.url)
        val added = ch.url in repo.favorites
        toast(getString(if (added) R.string.fav_added else R.string.fav_removed, ch.name))
        applyFilter()
    }

    /** Önce kaynak türü seçilir: M3U / M3U Plus, Xtream Codes ya da dosya. */
    private fun showSourceDialog() {
        val options = arrayOf(
            getString(R.string.src_m3u),
            getString(R.string.src_xtream),
            getString(R.string.src_file),
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showM3uDialog()
                    1 -> showXtreamDialog()
                    2 -> try {
                        pickFile.launch(arrayOf("*/*"))
                    } catch (e: ActivityNotFoundException) {
                        toast(getString(R.string.error_no_picker))
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showM3uDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.hint_url)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
            setText(repo.m3uUrl.orEmpty())
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(input) }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.src_m3u)
            .setMessage(R.string.dialog_message)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                    repo.setUrl(url)
                    if (repo.type == PlaylistRepository.TYPE_XTREAM) toast(getString(R.string.xt_detected))
                    load(forceRefresh = true)
                } else {
                    toast(getString(R.string.error_url))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showXtreamDialog() {
        val d = DialogXtreamBinding.inflate(layoutInflater)
        repo.xtream?.let { x ->
            d.server.setText(x.server)
            d.username.setText(x.user)
            d.password.setText(x.pass)
            d.format.check(if (x.hls) R.id.formatHls else R.id.formatTs)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.src_xtream)
            .setView(d.root)
            .setPositiveButton(R.string.login) { _, _ ->
                val server = d.server.text?.toString().orEmpty().trim()
                val user = d.username.text?.toString().orEmpty().trim()
                val pass = d.password.text?.toString().orEmpty().trim()
                if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    toast(getString(R.string.xt_missing))
                    return@setPositiveButton
                }
                val hls = d.format.checkedRadioButtonId == R.id.formatHls
                repo.setXtream(PlaylistRepository.Xtream(server, user, pass, hls))
                load(forceRefresh = true)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun importFile(uri: Uri) {
        b.progress.isVisible = true
        lifecycleScope.launch {
            runCatching { repo.importFromUri(uri) }
                .onSuccess { load(forceRefresh = false) }
                .onFailure { toast(getString(R.string.error_load, it.message ?: "")); b.progress.isVisible = false }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
