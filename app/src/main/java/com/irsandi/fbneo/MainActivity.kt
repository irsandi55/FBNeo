package com.irsandi.fbneo

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import java.io.File
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var homeScreen: LinearLayout
    private lateinit var gameScreen: LinearLayout
    private lateinit var gameContainer: FrameLayout
    private lateinit var romListContainer: LinearLayout
    private lateinit var homeStatus: TextView
    private lateinit var gameTitleText: TextView

    private var retroView: GLRetroView? = null
    private var currentRom: File? = null
    private var stateOperationInProgress = false

    private val romDirectory: File
        get() = File(filesDir, "roms").apply { mkdirs() }

    private val stateDirectory: File
        get() = File(filesDir, "states").apply { mkdirs() }

    private val romPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importRom(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        romDirectory
        stateDirectory
        buildScreen()
        refreshRomList()
    }

    private fun buildScreen() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(14, 19, 25))
        }
        homeScreen = buildHomeScreen()
        gameScreen = buildGameScreen().apply { visibility = View.GONE }

        root.addView(homeScreen, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        root.addView(gameScreen, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun buildHomeScreen(): LinearLayout {
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
            setBackgroundColor(Color.rgb(14, 19, 25))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_fbneo_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))

        val brandColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        brandColumn.addView(makeText("FBNeo", 22f, Color.WHITE, true))
        brandColumn.addView(makeText("ARCADE EMULATOR", 10f, Color.rgb(128, 190, 185), true))
        header.addView(brandColumn, LinearLayout.LayoutParams(0, dp(56), 1f))
        header.addView(makeIconButton(
            android.R.drawable.ic_menu_info_details,
            "Tentang dan lisensi"
        ) { showInfoMenu(it) }, LinearLayout.LayoutParams(dp(46), dp(46)))
        screen.addView(header)

        val introCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.rgb(26, 36, 45), 18)
            setPadding(dp(17), dp(16), dp(17), dp(16))
        }
        introCard.addView(makeText("Koleksi game arcade", 18f, Color.WHITE, true))
        val introText = makeText(
            "Tambahkan ROM dari perangkat, lalu pilih game untuk mulai bermain.",
            13f,
            Color.rgb(177, 190, 199)
        )
        introText.setPadding(0, dp(6), 0, dp(13))
        introCard.addView(introText)
        introCard.addView(makeActionButton(
            "Tambah ROM",
            android.R.drawable.ic_menu_add,
            true
        ) { romPicker.launch(arrayOf("*/*")) })
        screen.addView(introCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(18) })

        val section = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(19), dp(2), dp(9))
        }
        section.addView(makeText("PERPUSTAKAAN", 11f, Color.rgb(139, 157, 171), true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        section.addView(makeText("ROM TERSIMPAN", 10f, Color.rgb(93, 166, 158), true))
        screen.addView(section)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }
        romListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(romListContainer)
        screen.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        homeStatus = makeText(
            "ROM disimpan di penyimpanan aplikasi dan tetap ada setelah aplikasi ditutup.",
            10f,
            Color.rgb(112, 128, 141)
        )
        homeStatus.setPadding(dp(2), dp(9), dp(2), 0)
        screen.addView(homeStatus)
        return screen
    }

    private fun buildGameScreen(): LinearLayout {
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(10, 13, 17))
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toolbar.addView(makeIconButton(
            android.R.drawable.ic_menu_revert,
            "Kembali ke daftar game"
        ) { stopEmulator() }, LinearLayout.LayoutParams(dp(42), dp(42)))

        gameTitleText = makeText("FBNeo", 14f, Color.WHITE, true)
        gameTitleText.maxLines = 1
        gameTitleText.ellipsize = android.text.TextUtils.TruncateAt.END
        gameTitleText.setPadding(dp(8), 0, dp(4), 0)
        toolbar.addView(gameTitleText, LinearLayout.LayoutParams(0, dp(44), 1f))
        toolbar.addView(makeCompactButton("Simpan", android.R.drawable.ic_menu_save) {
            chooseStateSlot(true)
        }, LinearLayout.LayoutParams(dp(78), dp(40)).apply {
            setMargins(dp(2), 0, dp(2), 0)
        })
        toolbar.addView(makeCompactButton("Muat", android.R.drawable.ic_menu_upload) {
            chooseStateSlot(false)
        }, LinearLayout.LayoutParams(dp(70), dp(40)).apply {
            setMargins(dp(2), 0, dp(1), 0)
        })
        screen.addView(toolbar)

        gameContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        screen.addView(gameContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { topMargin = dp(5) })

        screen.addView(buildControls(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        return screen
    }

    private fun refreshRomList() {
        if (!::romListContainer.isInitialized) return
        romListContainer.removeAllViews()
        val games = romDirectory.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".importing") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

        if (games.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(Color.rgb(22, 29, 37), 16)
                setPadding(dp(18), dp(25), dp(18), dp(25))
            }
            val emptyIcon = ImageView(this).apply {
                setImageResource(android.R.drawable.ic_menu_gallery)
                setColorFilter(Color.rgb(93, 166, 158))
            }
            emptyCard.addView(emptyIcon, LinearLayout.LayoutParams(dp(42), dp(42)))
            val emptyTitle = makeText("Belum ada game", 15f, Color.WHITE, true)
            emptyTitle.setPadding(0, dp(8), 0, dp(4))
            emptyCard.addView(emptyTitle)
            emptyCard.addView(makeText(
                "Tekan Tambah ROM untuk memasukkan game pertama.",
                12f,
                Color.rgb(151, 164, 175)
            ))
            romListContainer.addView(emptyCard)
            return
        }

        games.forEach { file ->
            romListContainer.addView(buildRomRow(file), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
    }

    private fun buildRomRow(file: File): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.rgb(24, 32, 41), 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isClickable = true
            isFocusable = true
        }

        val iconHolder = FrameLayout(this).apply {
            background = rounded(Color.rgb(37, 65, 69), 12)
        }
        val gameIcon = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.rgb(151, 224, 211))
            scaleType = ImageView.ScaleType.CENTER
        }
        iconHolder.addView(gameIcon, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        row.addView(iconHolder, LinearLayout.LayoutParams(dp(48), dp(48)))

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(6), 0)
        }
        val title = makeText(file.nameWithoutExtension, 14f, Color.WHITE, true)
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        details.addView(title)
        val extension = file.extension.uppercase(Locale.ROOT).ifBlank { "ROM" }
        details.addView(makeText("$extension  ·  ${formatFileSize(file.length())}", 10f,
            Color.rgb(139, 158, 171)))
        row.addView(details, LinearLayout.LayoutParams(0, dp(48), 1f))

        val arrow = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_media_play)
            setColorFilter(Color.rgb(93, 166, 158))
        }
        row.addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)))
        row.setOnClickListener { startEmulator(file) }
        return row
    }

    private fun importRom(uri: Uri) {
        try {
            val displayName = contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else null
            } ?: "game.rom"

            val safeName = displayName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('.', '_')
                .ifBlank { "game.rom" }
            val target = uniqueRomFile(safeName)
            val temporary = File(romDirectory, "${target.name}.importing")

            contentResolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("File ROM tidak dapat dibuka")

            if (!temporary.renameTo(target)) {
                temporary.copyTo(target, overwrite = true)
                temporary.delete()
            }

            refreshRomList()
            Toast.makeText(
                this,
                "ROM ditambahkan. Ketuk nama game di daftar untuk mulai bermain.",
                Toast.LENGTH_LONG
            ).show()
        } catch (error: Exception) {
            Toast.makeText(
                this,
                "Gagal menambahkan ROM: ${error.message ?: "kesalahan tidak diketahui"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun uniqueRomFile(fileName: String): File {
        val direct = File(romDirectory, fileName)
        if (!direct.exists()) return direct
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var index = 2
        while (true) {
            val candidate = File(romDirectory, "$base ($index)$extension")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private fun startEmulator(romFile: File) {
        if (retroView != null) stopEmulator(showHome = false)
        val coreFile = File(applicationInfo.nativeLibraryDir, "libfbneo_libretro_android.so")
        if (!coreFile.isFile) {
            Toast.makeText(this, "Core FBNeo tidak ditemukan di APK.", Toast.LENGTH_LONG).show()
            return
        }

        val systemDir = File(filesDir, "system").apply { mkdirs() }
        val savesDir = File(filesDir, "saves").apply { mkdirs() }
        val data = GLRetroViewData(this).apply {
            coreFilePath = coreFile.absolutePath
            gameFilePath = romFile.absolutePath
            systemDirectory = systemDir.absolutePath
            savesDirectory = savesDir.absolutePath
            shader = ShaderConfig.Default
            preferLowLatencyAudio = true
        }

        val view = GLRetroView(this, data).apply {
            isFocusable = true
            isFocusableInTouchMode = true
        }
        currentRom = romFile
        retroView = view
        gameTitleText.text = romFile.nameWithoutExtension
        gameContainer.removeAllViews()
        gameContainer.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        homeScreen.visibility = View.GONE
        gameScreen.visibility = View.VISIBLE
        lifecycle.addObserver(view)
        view.requestFocus()
    }

    private fun stopEmulator(showHome: Boolean = true) {
        val view = retroView
        retroView = null
        if (view != null) {
            gameContainer.removeView(view)
            lifecycle.removeObserver(view)
            try {
                view.onDestroy()
            } catch (_: Exception) {
                // The activity lifecycle may already have released the native core.
            }
        }
        gameContainer.removeAllViews()
        currentRom = null
        if (showHome) {
            gameScreen.visibility = View.GONE
            homeScreen.visibility = View.VISIBLE
            refreshRomList()
        }
    }

    private fun chooseStateSlot(save: Boolean) {
        if (retroView == null || currentRom == null) {
            Toast.makeText(this, "Belum ada game yang berjalan.", Toast.LENGTH_SHORT).show()
            return
        }
        val slots = arrayOf("Slot 1", "Slot 2", "Slot 3")
        AlertDialog.Builder(this)
            .setTitle(if (save) "Simpan state" else "Muat state")
            .setItems(slots) { _, index ->
                if (save) saveState(index + 1) else loadState(index + 1)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun stateFile(slot: Int): File {
        val name = currentRom?.nameWithoutExtension
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.ifBlank { "game" } ?: "game"
        return File(stateDirectory, "$name.slot$slot.state")
    }

    private fun saveState(slot: Int) {
        val view = retroView ?: return
        if (stateOperationInProgress) return
        val destination = stateFile(slot)
        stateOperationInProgress = true
        Toast.makeText(this, "Menyimpan state...", Toast.LENGTH_SHORT).show()

        Thread {
            val message = try {
                val bytes = view.serializeState()
                if (bytes.isEmpty()) {
                    throw IllegalStateException("Core belum siap atau tidak mendukung save state.")
                }
                if (bytes.size > 128 * 1024 * 1024) {
                    throw IllegalStateException("Ukuran state melewati batas aman 128 MB.")
                }

                val temporary = File(stateDirectory, "${destination.name}.tmp")
                temporary.writeBytes(bytes)
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
                "State berhasil disimpan ke Slot $slot."
            } catch (error: Throwable) {
                File(stateDirectory, "${destination.name}.tmp").delete()
                "Gagal menyimpan state: ${error.message ?: error.javaClass.simpleName}"
            }

            runOnUiThread {
                stateOperationInProgress = false
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun loadState(slot: Int) {
        val view = retroView ?: return
        if (stateOperationInProgress) return
        val file = stateFile(slot)
        if (!file.isFile || file.length() == 0L) {
            Toast.makeText(this, "Slot $slot belum memiliki state.", Toast.LENGTH_SHORT).show()
            return
        }
        if (file.length() > 128L * 1024L * 1024L) {
            Toast.makeText(this, "File state terlalu besar dan ditolak.", Toast.LENGTH_LONG).show()
            return
        }

        stateOperationInProgress = true
        Toast.makeText(this, "Memuat state...", Toast.LENGTH_SHORT).show()
        Thread {
            val message = try {
                val loaded = view.unserializeState(file.readBytes())
                if (loaded) {
                    "State Slot $slot berhasil dimuat."
                } else {
                    "Core menolak state ini. Game tetap berjalan."
                }
            } catch (error: Throwable) {
                "Gagal memuat state: ${error.message ?: error.javaClass.simpleName}"
            }

            runOnUiThread {
                stateOperationInProgress = false
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun buildControls(): View {
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(1))
        }
        val dpad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        addControlRow(dpad, null, "↑" to KeyEvent.KEYCODE_DPAD_UP, null)
        addControlRow(
            dpad,
            "←" to KeyEvent.KEYCODE_DPAD_LEFT,
            null,
            "→" to KeyEvent.KEYCODE_DPAD_RIGHT
        )
        addControlRow(dpad, null, "↓" to KeyEvent.KEYCODE_DPAD_DOWN, null)
        controls.addView(dpad, LinearLayout.LayoutParams(0, dp(150), 1f))

        val faceButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        addControlRow(
            faceButtons,
            "Y" to KeyEvent.KEYCODE_BUTTON_Y,
            "X" to KeyEvent.KEYCODE_BUTTON_X
        )
        addControlRow(
            faceButtons,
            "B" to KeyEvent.KEYCODE_BUTTON_B,
            "A" to KeyEvent.KEYCODE_BUTTON_A
        )
        controls.addView(faceButtons, LinearLayout.LayoutParams(0, dp(100), 1f))

        val systemButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        addControlRow(
            systemButtons,
            "SELECT" to KeyEvent.KEYCODE_BUTTON_SELECT,
            "START" to KeyEvent.KEYCODE_BUTTON_START
        )
        controls.addView(systemButtons, LinearLayout.LayoutParams(0, dp(100), 1f))
        return controls
    }

    private fun addControlRow(parent: LinearLayout, vararg cells: Pair<String, Int>?) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        cells.forEach { cell ->
            if (cell == null) {
                row.addView(View(this), LinearLayout.LayoutParams(dp(48), dp(46)))
            } else {
                val button = makeGameButton(cell.first, cell.second)
                row.addView(button, LinearLayout.LayoutParams(dp(48), dp(46)).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
        }
        parent.addView(row)
    }

    private fun makeGameButton(label: String, keyCode: Int): Button {
        return Button(this).apply {
            text = label
            textSize = if (label.length > 1) 9f else 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.rgb(43, 53, 64), 12)
            setPadding(dp(2), 0, dp(2), 0)
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        retroView?.sendKeyEvent(KeyEvent.ACTION_DOWN, keyCode)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        retroView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode)
                        true
                    }
                    else -> true
                }
            }
        }
    }

    private fun makeActionButton(
        label: String,
        iconRes: Int,
        primary: Boolean,
        onClick: () -> Unit
    ): View {
        val button = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(
                if (primary) Color.rgb(55, 139, 129) else Color.rgb(42, 54, 65),
                12
            )
            setPadding(dp(15), dp(11), dp(15), dp(11))
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.WHITE)
        }
        button.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)))
        val text = makeText(label, 13f, Color.WHITE, true)
        text.setPadding(dp(8), 0, 0, 0)
        button.addView(text)
        button.setOnClickListener { onClick() }
        return button
    }

    private fun makeCompactButton(label: String, iconRes: Int, onClick: () -> Unit): View {
        val button = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(39, 57, 66), 10)
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.rgb(164, 224, 211))
        }
        button.addView(icon, LinearLayout.LayoutParams(dp(17), dp(17)))
        val text = makeText(label, 10f, Color.WHITE, true)
        text.setPadding(dp(4), 0, 0, 0)
        button.addView(text)
        button.setOnClickListener { onClick() }
        return button
    }

    private fun makeIconButton(
        iconRes: Int,
        description: String,
        onClick: (View) -> Unit
    ): ImageButton {
        return ImageButton(this).apply {
            contentDescription = description
            setImageResource(iconRes)
            setColorFilter(Color.rgb(194, 211, 220))
            scaleType = ImageView.ScaleType.CENTER
            background = rounded(Color.rgb(29, 39, 49), 13)
            setOnClickListener { onClick(this) }
        }
    }

    private fun showInfoMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add("Tentang FBNeo").setOnMenuItemClickListener {
            AlertDialog.Builder(this)
                .setTitle("FBNeo Android")
                .setMessage(
                    "Emulator arcade berbasis FBNeo dan LibretroDroid. " +
                        "Tambahkan ROM milik Anda sendiri dari penyimpanan perangkat. " +
                        "Save state tersedia dalam tiga slot untuk setiap game."
                )
                .setPositiveButton("Tutup", null)
                .show()
            true
        }
        popup.menu.add("Lisensi FBNeo").setOnMenuItemClickListener {
            showLicenseText("Lisensi FBNeo", "licenses/FBNeo-license.txt")
            true
        }
        popup.menu.add("Lisensi LibretroDroid").setOnMenuItemClickListener {
            showLicenseText("GNU GPL v3 - LibretroDroid", "licenses/GPL-3.0.txt")
            true
        }
        popup.show()
    }

    private fun showLicenseText(title: String, assetPath: String) {
        val licenseText = assets.open(assetPath).bufferedReader().use { it.readText() }
        val message = TextView(this).apply {
            text = licenseText
            textSize = 12f
            setTextColor(Color.WHITE)
            setTextIsSelectable(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val scroll = ScrollView(this).apply { addView(message) }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
            bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024f)
            else -> "$bytes B"
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (retroView != null) stopEmulator() else super.onBackPressed()
    }
}
