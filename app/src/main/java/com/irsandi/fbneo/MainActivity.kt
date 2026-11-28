package com.irsandi.fbneo

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.Spinner
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.ViewportAlignment
import com.swordfish.libretrodroid.Variable
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs

private const val MAX_SCAN_DEPTH = 10
private const val MAX_SCAN_ARCHIVES = 1000
private const val MAX_SCAN_DOCUMENTS = 20000
private val BIOS_ARCHIVES = setOf(
    "pgm.zip", "neogeo.zip", "skns.zip", "decocass.zip", "bubsys.zip",
    "cchip.zip", "isgsm.zip", "midssio.zip", "msx.zip", "namcoc69.zip",
    "namcoc70.zip", "namcoc75.zip", "nmk004.zip", "ym2608.zip",
    "channelf.zip", "coleco.zip", "dsp1.zip", "dsp1b.zip", "dsp2.zip",
    "dsp3.zip", "dsp4.zip", "fdsbios.zip", "neocdz.zip", "ngp.zip",
    "spectrum.zip", "spec128.zip", "spec1282a.zip", "st010.zip", "st011.zip"
)

class MainActivity : AppCompatActivity() {
    private lateinit var homeScreen: LinearLayout
    private lateinit var gameScreen: LinearLayout
    private lateinit var gameContainer: FrameLayout
    private lateinit var romListContainer: LinearLayout
    private lateinit var homeStatus: TextView
    private lateinit var gameTitleText: TextView

    private var retroView: GLRetroView? = null
    private var currentRom: File? = null
    private var romScanInProgress = false

    private var controlScale = 1.0f
    private var controlOpacity = 0.86f
    private var controlPreset = "standard"
    private var performancePreset = "lite"
    private var frameSkipMode = "off"
    private var lowColorMode = false
    private var cv1000ThreadBlitter = false
    private var cv1000SpeedHacks = false
    private var cv1000SyncBeforeDraw = false
    private var displayZoom = 1.0f
    private var displayOffsetX = 0.0f
    private var displayOffsetY = 0.0f
    private var fillScreen = false
    private var fullscreenMode = true
    private var orientationMode = "auto"
    private var shaderMode = "normal"
    private var viewportAlignment = ViewportAlignment.TOP
    private var controlOverlay: FrameLayout? = null
    private val controlPanels = mutableMapOf<String, View>()
    private val virtualButtons = mutableMapOf<String, ArcadeButtonView>()
    private val buttonMapping = mutableMapOf(
        "A" to KeyEvent.KEYCODE_BUTTON_A,
        "B" to KeyEvent.KEYCODE_BUTTON_B,
        "X" to KeyEvent.KEYCODE_BUTTON_X,
        "Y" to KeyEvent.KEYCODE_BUTTON_Y
    )
    private val activeExternalAxisKeys = mutableSetOf<Int>()
    private val controlPreferences by lazy {
        getSharedPreferences("arcade_control_settings", MODE_PRIVATE)
    }

    private val romDirectory: File
        get() = File(filesDir, "roms").apply { mkdirs() }

    private val romPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importRom(uri)
    }

    private val romFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            var persisted = false
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                persisted = true
            } catch (_: SecurityException) {
                // The selected folder remains usable for this scan session.
            }
            controlPreferences.edit().apply {
                if (persisted) putString("last_rom_folder", uri.toString())
                else remove("last_rom_folder")
            }
            scanRomFolder(uri)
        }
    }

    private val cheatPackPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importCheatPack(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controlScale = controlPreferences.getFloat("scale", 1.0f).coerceIn(0.75f, 1.25f)
        controlOpacity = controlPreferences.getFloat("opacity", 0.86f).coerceIn(0.35f, 1.0f)
        controlPreset = controlPreferences.getString("control_preset", "standard") ?: "standard"
        performancePreset = controlPreferences.getString("performance_preset", "lite") ?: "lite"
        frameSkipMode = controlPreferences.getString("frameskip_mode", "off") ?: "off"
        lowColorMode = controlPreferences.getBoolean("low_color_mode", false)
        cv1000ThreadBlitter = controlPreferences.getBoolean("cv1000_thread_blitter", false)
        cv1000SpeedHacks = controlPreferences.getBoolean("cv1000_speed_hacks", false)
        cv1000SyncBeforeDraw = controlPreferences.getBoolean("cv1000_sync_before_draw", false)
        displayZoom = controlPreferences.getFloat("video_zoom", 1.0f).coerceIn(0.75f, 1.75f)
        displayOffsetX = controlPreferences.getFloat("video_x", 0.0f).coerceIn(-0.30f, 0.30f)
        displayOffsetY = controlPreferences.getFloat("video_y", 0.0f).coerceIn(-0.30f, 0.30f)
        fillScreen = controlPreferences.getBoolean("video_fill", false)
        fullscreenMode = controlPreferences.getBoolean("fullscreen", true)
        orientationMode = controlPreferences.getString("orientation", "auto") ?: "auto"
        shaderMode = controlPreferences.getString("shader", "normal") ?: "normal"
        viewportAlignment = when (controlPreferences.getString("video_alignment", "top")) {
            "center" -> ViewportAlignment.CENTER
            "bottom" -> ViewportAlignment.BOTTOM
            else -> ViewportAlignment.TOP
        }
        buttonMapping.keys.toList().forEach { label ->
            buttonMapping[label] = controlPreferences.getInt(
                "map_" + label,
                buttonMapping[label] ?: KeyEvent.KEYCODE_BUTTON_A
            )
        }
        romDirectory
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
        introCard.addView(makeActionButton(
            "Pilih Folder ROM dan Pindai",
            android.R.drawable.ic_menu_search,
            false
        ) { romFolderPicker.launch(null) }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        introCard.addView(makeActionButton(
            "Pindai Ulang Folder Terakhir",
            android.R.drawable.ic_menu_rotate,
            false
        ) { rescanLastRomFolder() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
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
        toolbar.addView(makeIconButton(
            android.R.drawable.ic_menu_manage,
            "Pengaturan kontrol"
        ) { showControlSettings() }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            setMargins(dp(1), 0, dp(2), 0)
        })
        toolbar.addView(makeIconButton(
            android.R.drawable.ic_menu_search,
            "Cheat game"
        ) { showCheatManager() }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            setMargins(dp(1), 0, dp(1), 0)
        })
        screen.addView(toolbar)

        gameContainer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        screen.addView(gameContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { topMargin = dp(5) })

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
                "Tekan Tambah ROM atau pilih folder untuk memindai arsip game.",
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

    private fun rescanLastRomFolder() {
        val saved = controlPreferences.getString("last_rom_folder", null)
        if (saved.isNullOrBlank()) return
        scanRomFolder(Uri.parse(saved))
    }

    private fun isSupportedRomArchive(name: String): Boolean {
        val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return extension == "zip" || extension == "7z"
    }

    private fun isBiosArchive(name: String): Boolean {
        return name.lowercase(Locale.ROOT) in BIOS_ARCHIVES
    }

    private fun findImportedRom(fileName: String, expectedSize: Long): File? {
        val direct = File(romDirectory, fileName)
        if (direct.isFile && (expectedSize <= 0L || direct.length() == expectedSize)) {
            return direct
        }

        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val extension = if (dot > 0) fileName.substring(dot) else ""
        var index = 2
        while (index < 10000) {
            val candidate = File(romDirectory, base + " (" + index + ")" + extension)
            if (!candidate.exists()) return null
            if (candidate.isFile && (expectedSize <= 0L || candidate.length() == expectedSize)) {
                return candidate
            }
            index++
        }
        return null
    }

    private fun copyUriToFile(uri: Uri, destination: File, overwrite: Boolean): Boolean {
        destination.parentFile?.mkdirs()
        if (!overwrite && destination.isFile) return false

        val temporary = File(destination.parentFile, destination.name + ".importing")
        temporary.delete()
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Dokumen tidak dapat dibaca")

            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("File tujuan tidak dapat diperbarui")
            }
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            return true
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    private fun scanRomFolder(treeUri: Uri) {
        if (romScanInProgress) {
            Toast.makeText(this, "Pemindaian folder masih berjalan.", Toast.LENGTH_SHORT).show()
            return
        }
        romScanInProgress = true
        homeStatus.text = "Memindai folder ROM dan subfolder..."
        Thread {
            var imported = 0
            var biosInstalled = 0
            var skipped = 0
            var failed = 0
            var found = 0
            var visited = 0
            var truncated = false

            try {
                val directoryIds = java.util.ArrayDeque<Pair<String, Int>>()
                directoryIds.addLast(Pair(DocumentsContract.getTreeDocumentId(treeUri), 0))

                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                )

                while (directoryIds.isNotEmpty() &&
                    visited < MAX_SCAN_DOCUMENTS &&
                    found < MAX_SCAN_ARCHIVES
                ) {
                    val (parentId, depth) = directoryIds.removeLast()
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                        treeUri,
                        parentId
                    )
                    val cursor = contentResolver.query(
                        childrenUri,
                        projection,
                        null,
                        null,
                        null
                    ) ?: throw IllegalStateException("Penyedia folder tidak mengembalikan daftar file")

                    cursor.use { rows ->
                        val idColumn = rows.getColumnIndexOrThrow(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID
                        )
                        val nameColumn = rows.getColumnIndexOrThrow(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME
                        )
                        val mimeColumn = rows.getColumnIndexOrThrow(
                            DocumentsContract.Document.COLUMN_MIME_TYPE
                        )
                        val sizeColumn = rows.getColumnIndexOrThrow(
                            DocumentsContract.Document.COLUMN_SIZE
                        )

                        while (rows.moveToNext()) {
                            if (visited >= MAX_SCAN_DOCUMENTS || found >= MAX_SCAN_ARCHIVES) break
                            visited++

                            val documentId = rows.getString(idColumn) ?: continue
                            val documentName = rows.getString(nameColumn) ?: continue
                            val mimeType = rows.getString(mimeColumn) ?: ""
                            val size = if (rows.isNull(sizeColumn)) -1L else rows.getLong(sizeColumn)

                            if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (depth < MAX_SCAN_DEPTH) {
                                    directoryIds.addLast(Pair(documentId, depth + 1))
                                }
                                continue
                            }

                            if (!isSupportedRomArchive(documentName)) continue
                            found++

                            try {
                                val safeName = documentName
                                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    .trim('.', '_')
                                    .ifBlank { "game.zip" }
                                val documentUri = DocumentsContract.buildDocumentUriUsingTree(
                                    treeUri,
                                    documentId
                                )

                                if (isBiosArchive(safeName)) {
                                    val biosFolder = File(filesDir, "system/fbneo").apply { mkdirs() }
                                    val destination = File(
                                        biosFolder,
                                        safeName.lowercase(Locale.ROOT)
                                    )
                                    if (destination.isFile &&
                                        (size <= 0L || destination.length() == size)
                                    ) {
                                        skipped++
                                    } else {
                                        copyUriToFile(documentUri, destination, overwrite = true)
                                        biosInstalled++
                                    }
                                } else {
                                    if (findImportedRom(safeName, size) != null) {
                                        skipped++
                                    } else {
                                        val destination = uniqueRomFile(safeName)
                                        if (copyUriToFile(documentUri, destination, overwrite = false)) {
                                            imported++
                                        } else {
                                            skipped++
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                                failed++
                            }
                        }
                    }
                }

                truncated = directoryIds.isNotEmpty() ||
                    visited >= MAX_SCAN_DOCUMENTS ||
                    found >= MAX_SCAN_ARCHIVES
            } catch (error: Exception) {
                failed++
                android.util.Log.e("FBNeoScan", "Pemindaian folder gagal", error)
            }

            runOnUiThread {
                romScanInProgress = false
                refreshRomList()
                val summary = "Ditemukan " + found + " arsip. Ditambahkan: " + imported +
                    ", BIOS: " + biosInstalled + ", dilewati: " + skipped + ", gagal: " + failed + "."
                homeStatus.text = if (truncated) {
                    summary + " Batas aman pemindaian tercapai; pilih folder yang lebih khusus."
                } else {
                    summary
                }
                Toast.makeText(this, summary, Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun cheatPreferenceKey(optionKey: String): String {
        val gameId = currentRom?.nameWithoutExtension
            ?.lowercase(Locale.ROOT)
            ?: "unknown"
        return "cheat_option_" + gameId + "_" + optionKey
    }

    private fun showCheatManager() {
        val view = retroView
        if (view == null) {
            Toast.makeText(this, "Mulai game terlebih dahulu.", Toast.LENGTH_SHORT).show()
            return
        }

        val cheatVariables = try {
            val allVariables = view.getVariables()
            val restored = allVariables.mapNotNull { variable ->
                val key = variable.key ?: return@mapNotNull null
                val description = variable.description.orEmpty()
                val saved = controlPreferences.getString(cheatPreferenceKey(key), null)
                    ?: return@mapNotNull null
                val allowed = description.substringAfter(';', "")
                    .split('|')
                    .map { it.trim() }
                if (saved in allowed) Variable(key, saved, description) else null
            }
            if (restored.isNotEmpty()) {
                view.updateVariables(*restored.toTypedArray())
            }
            view.getVariables()
                .filter { variable ->
                    val key = variable.key.orEmpty()
                    val description = variable.description.orEmpty()
                    key.contains("cheat", ignoreCase = true) ||
                        description.substringBefore(';').contains("cheat", ignoreCase = true)
                }
                .sortedBy { it.description.orEmpty().substringBefore(';').lowercase(Locale.ROOT) }
        } catch (error: Exception) {
            android.util.Log.e("FBNeoCheats", "Gagal membaca opsi cheat", error)
            emptyList()
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        val intro = if (cheatVariables.isEmpty()) {
            "Belum ada cheat yang tersedia untuk game ini. Database cheat harus berisi file .ini dengan nama pendek game yang sesuai. Kamu bisa memasang paket ZIP milikmu dari tombol di bawah."
        } else {
            "Pilih nilai cheat untuk mengaktifkan atau menonaktifkannya. Perubahan diterapkan saat game berjalan."
        }
        content.addView(makeText(intro, 12f, Color.rgb(184, 196, 204)).apply {
            setPadding(0, 0, 0, dp(10))
        })

        cheatVariables.forEach { variable ->
            val key = variable.key ?: return@forEach
            val description = variable.description.orEmpty()
            val label = description.substringBefore(';')
                .substringAfter(": ")
                .ifBlank { key }
            val choices = description.substringAfter(';', "")
                .split('|')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (choices.isEmpty()) return@forEach

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(5), 0, dp(5))
            }
            row.addView(makeText(label, 13f, Color.WHITE, true))
            val spinner = Spinner(this)
            spinner.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_item,
                choices
            ).also { adapter ->
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            var currentValue = variable.value.orEmpty()
            spinner.setSelection(choices.indexOf(currentValue).coerceAtLeast(0))
            var firstSelection = true
            spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    item: View?,
                    position: Int,
                    id: Long
                ) {
                    if (firstSelection) {
                        firstSelection = false
                        return
                    }
                    val selectedValue = choices.getOrNull(position) ?: return
                    if (selectedValue == currentValue) return
                    try {
                        view.updateVariables(
                            Variable(
                                key = key,
                                value = selectedValue,
                                description = description
                            )
                        )
                        currentValue = selectedValue
                        controlPreferences.edit()
                            .putString(cheatPreferenceKey(key), selectedValue)
                            .apply()
                    } catch (error: Exception) {
                        android.util.Log.e("FBNeoCheats", "Gagal mengubah opsi $key", error)
                        Toast.makeText(
                            this@MainActivity,
                            "Gagal mengubah cheat ini.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            row.addView(spinner)
            content.addView(row)
        }

        content.addView(makeActionButton(
            "Impor database cheat dari ZIP",
            android.R.drawable.ic_menu_upload,
            false
        ) {
            cheatPackPicker.launch(
                arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
            )
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(content)
        }
        AlertDialog.Builder(this)
            .setTitle("Cheat - " + (currentRom?.nameWithoutExtension ?: "Game"))
            .setView(scroll)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun importCheatPack(uri: Uri) {
        Thread {
            var imported = 0
            var skipped = 0
            var totalBytes = 0L
            var entryCount = 0
            var failed = false
            val cheatDirectory = File(filesDir, "system/fbneo/cheats").apply { mkdirs() }

            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    ZipInputStream(input.buffered()).use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            entryCount++
                            if (entryCount > 5000) throw IllegalStateException("Terlalu banyak file di dalam ZIP")

                            val baseName = entry.name.substringAfterLast('/')
                            val lowerName = baseName.lowercase(Locale.ROOT)
                            val supported = !entry.isDirectory &&
                                (lowerName.endsWith(".ini") || lowerName == "cheat.dat")
                            val safeName = baseName
                                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                .trim('.', '_')
                                .lowercase(Locale.ROOT)
                                .ifBlank { "" }

                            val destination = if (supported && safeName.isNotBlank()) {
                                File(cheatDirectory, safeName)
                            } else null
                            val temporary = destination?.let { File(cheatDirectory, it.name + ".importing") }
                            val output = temporary?.outputStream()

                            try {
                                val buffer = ByteArray(8192)
                                var fileBytes = 0L
                                while (true) {
                                    val count = zip.read(buffer)
                                    if (count < 0) break
                                    totalBytes += count
                                    fileBytes += count
                                    if (totalBytes > 96L * 1024L * 1024L) {
                                        throw IllegalStateException("Ukuran database setelah diekstrak terlalu besar")
                                    }
                                    val fileLimit = if (lowerName == "cheat.dat") {
                                        32L * 1024L * 1024L
                                    } else {
                                        2L * 1024L * 1024L
                                    }
                                    if (fileBytes > fileLimit) {
                                        throw IllegalStateException("Satu file database melebihi batas ukuran")
                                    }
                                    output?.write(buffer, 0, count)
                                }
                            } finally {
                                output?.close()
                            }

                            if (destination != null && temporary != null) {
                                if (temporary.isFile && temporary.length() > 0L) {
                                    if (destination.exists()) destination.delete()
                                    if (temporary.renameTo(destination)) {
                                        imported++
                                    } else {
                                        temporary.delete()
                                        skipped++
                                    }
                                } else {
                                    temporary.delete()
                                    skipped++
                                }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("File ZIP tidak dapat dibaca")
            } catch (error: Exception) {
                failed = true
                android.util.Log.e("FBNeoCheats", "Gagal mengimpor paket cheat", error)
            }

            runOnUiThread {
                val message = if (failed) {
                    "Impor database cheat tidak selesai. Periksa file ZIP dan coba lagi."
                } else {
                    "Database cheat dipasang: $imported file, dilewati: $skipped. Tutup lalu buka ulang game agar daftar cheat dimuat."
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }.start()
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
            if (isBiosArchive(safeName)) {
                val biosFolder = File(filesDir, "system/fbneo").apply { mkdirs() }
                val destination = File(biosFolder, safeName.lowercase(Locale.ROOT))
                copyUriToFile(uri, destination, overwrite = true)
                Toast.makeText(this, "BIOS ditambahkan ke folder FBNeo.", Toast.LENGTH_LONG).show()
                return
            }

            if (findImportedRom(safeName, -1L) != null) {
                Toast.makeText(this, "ROM dengan nama itu sudah ada di perpustakaan.", Toast.LENGTH_LONG).show()
                return
            }
            val target = uniqueRomFile(safeName)
            copyUriToFile(uri, target, overwrite = false)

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
            shader = currentShaderConfig()
            viewportAlignment = this@MainActivity.viewportAlignment
            variables = performanceVariables(romFile)
            preferLowLatencyAudio = performancePreset != "lite"
            skipDuplicateFrames = true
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
        val overlay = buildControls()
        controlOverlay = overlay
        gameContainer.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        homeScreen.visibility = View.GONE
        gameScreen.visibility = View.VISIBLE
        lifecycle.addObserver(view)
        setGameFullscreen(fullscreenMode)
        applyOrientationMode()
        gameContainer.post { applyVideoViewport() }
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
        activeExternalAxisKeys.toList().forEach {
            view?.sendKeyEvent(KeyEvent.ACTION_UP, it)
        }
        activeExternalAxisKeys.clear()
        gameContainer.removeAllViews()
        setGameFullscreen(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        controlOverlay = null
        controlPanels.clear()
        virtualButtons.clear()
        currentRom = null
        if (showHome) {
            gameScreen.visibility = View.GONE
            homeScreen.visibility = View.VISIBLE
            refreshRomList()
        }
    }

    private fun buildControls(): FrameLayout {
        val overlay = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        controlPanels.clear()
        virtualButtons.clear()

        val joystickPanel = FrameLayout(this)
        val joystick = ArcadeJoystickView()
        joystickPanel.addView(joystick, FrameLayout.LayoutParams(
            dp(136), dp(136), Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(21) })
        addDragHandle(joystickPanel, "JOYSTICK", "joystick")
        addControlPanel(
            overlay,
            "joystick",
            joystickPanel,
            FrameLayout.LayoutParams(dp(152), dp(162), Gravity.BOTTOM or Gravity.START).apply {
                leftMargin = dp(8)
                bottomMargin = dp(8)
            }
        )

        val facePanel = FrameLayout(this)
        if (controlPreset == "neogeo") {
            val faceRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            faceRow.addView(
                createArcadeButton("A", Color.rgb(22, 177, 211)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(2), dp(1))
                }
            )
            faceRow.addView(
                createArcadeButton("B", Color.rgb(202, 45, 48)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(2), dp(1))
                }
            )
            faceRow.addView(
                createArcadeButton("X", Color.rgb(232, 174, 47), "C"),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(2), dp(1))
                }
            )
            faceRow.addView(
                createArcadeButton("Y", Color.rgb(57, 174, 103), "D"),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(1), dp(1))
                }
            )
            facePanel.addView(faceRow, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(2) })
            addDragHandle(facePanel, "TOMBOL NEO GEO", "actions")
            addControlPanel(
                overlay,
                "actions",
                facePanel,
                FrameLayout.LayoutParams(dp(216), dp(79), Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = dp(8)
                    bottomMargin = dp(8)
                }
            )
        } else {
            val faceGrid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            topRow.addView(
                createArcadeButton("Y", Color.rgb(22, 177, 211)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(2), dp(1))
                }
            )
            topRow.addView(
                createArcadeButton("X", Color.rgb(202, 45, 48)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(2), dp(1), dp(1), dp(1))
                }
            )
            faceGrid.addView(topRow)
            val bottomRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            bottomRow.addView(
                createArcadeButton("B", Color.rgb(202, 45, 48)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(1), dp(1), dp(2), dp(1))
                }
            )
            bottomRow.addView(
                createArcadeButton("A", Color.rgb(22, 177, 211)),
                LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                    setMargins(dp(2), dp(1), dp(1), dp(1))
                }
            )
            faceGrid.addView(bottomRow)
            facePanel.addView(faceGrid, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { topMargin = dp(22) })
            addDragHandle(facePanel, "TOMBOL", "actions")
            addControlPanel(
                overlay,
                "actions",
                facePanel,
                FrameLayout.LayoutParams(dp(116), dp(132), Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = dp(8)
                    bottomMargin = dp(8)
                }
            )
        }

        val utilityPanel = FrameLayout(this)
        val utilityRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        utilityRow.addView(
            makeArcadeUtilityButton("COIN", KeyEvent.KEYCODE_BUTTON_SELECT),
            LinearLayout.LayoutParams(dp(68), dp(32)).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
        )
        utilityRow.addView(
            makeArcadeUtilityButton("START", KeyEvent.KEYCODE_BUTTON_START),
            LinearLayout.LayoutParams(dp(68), dp(32)).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
        )
        utilityPanel.addView(utilityRow, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = dp(3) })
        addDragHandle(utilityPanel, "COIN / START", "system")
        addControlPanel(
            overlay,
            "system",
            utilityPanel,
            FrameLayout.LayoutParams(dp(158), dp(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(12)
            }
        )

        applyControlAppearance()
        return overlay
    }

    private fun createArcadeButton(
        label: String,
        color: Int,
        displayLabel: String = label
    ): ArcadeButtonView {
        val view = ArcadeButtonView(
            displayLabel,
            buttonMapping[label] ?: KeyEvent.KEYCODE_BUTTON_A,
            color
        )
        virtualButtons[label] = view
        return view
    }

    private fun addDragHandle(panel: FrameLayout, description: String, storageKey: String) {
        val handle = TextView(this).apply {
            text = "MOVE"
            textSize = 8f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(235, 242, 242))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(86, 100, 106), Color.rgb(30, 39, 44))
            ).apply {
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.rgb(131, 145, 149))
            }
            contentDescription = "Pindahkan kontrol " + description
            isClickable = true
            isFocusable = true
        }
        panel.addView(handle, FrameLayout.LayoutParams(dp(42), dp(19), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(1)
        })
        makePanelDraggable(panel, storageKey)
    }

    private fun addControlPanel(
        overlay: FrameLayout,
        key: String,
        panel: View,
        params: FrameLayout.LayoutParams
    ) {
        controlPanels[key] = panel
        overlay.addView(panel, params)
        panel.post {
            val density = resources.displayMetrics.density
            val savedX = controlPreferences.getFloat("pos_" + key + "_x", 0f) * density
            val savedY = controlPreferences.getFloat("pos_" + key + "_y", 0f) * density
            panel.translationX = savedX.coerceIn(-panel.left.toFloat(), (overlay.width - panel.right).toFloat())
            panel.translationY = savedY.coerceIn(-panel.top.toFloat(), (overlay.height - panel.bottom).toFloat())
        }
    }

    private fun makePanelDraggable(panel: View, key: String) {
        var downRawX = 0f
        var downRawY = 0f
        var startTranslationX = 0f
        var startTranslationY = 0f
        panel.tag = key
        val handle = (panel as? FrameLayout)?.let { frame ->
            if (frame.childCount > 0) frame.getChildAt(frame.childCount - 1) else null
        } ?: return
        handle.setOnTouchListener { handleView, event ->
            val overlay = controlOverlay ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    handleView.alpha = 0.72f
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startTranslationX = panel.translationX
                    startTranslationY = panel.translationY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nextX = startTranslationX + event.rawX - downRawX
                    val nextY = startTranslationY + event.rawY - downRawY
                    panel.translationX = nextX.coerceIn(
                        -panel.left.toFloat(),
                        (overlay.width - panel.right).toFloat()
                    )
                    panel.translationY = nextY.coerceIn(
                        -panel.top.toFloat(),
                        (overlay.height - panel.bottom).toFloat()
                    )
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handleView.alpha = 1.0f
                    val density = resources.displayMetrics.density
                    controlPreferences.edit()
                        .putFloat("pos_" + key + "_x", panel.translationX / density)
                        .putFloat("pos_" + key + "_y", panel.translationY / density)
                        .apply()
                    true
                }
                else -> true
            }
        }
    }

    private fun applyControlAppearance() {
        controlPanels.values.forEach { panel ->
            panel.alpha = controlOpacity
            panel.scaleX = controlScale
            panel.scaleY = controlScale
        }
    }

    private fun showControlSettings() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val fullscreenCheck = CheckBox(this).apply {
            text = "Layar penuh (sembunyikan bilah sistem)"
            setTextColor(Color.WHITE)
            isChecked = fullscreenMode
        }
        fullscreenCheck.setOnCheckedChangeListener { _, checked ->
            fullscreenMode = checked
            controlPreferences.edit().putBoolean("fullscreen", checked).apply()
            setGameFullscreen(checked)
        }

        val fillCheck = CheckBox(this).apply {
            text = "Isi layar (potong tepi gambar, patokan 4:3)"
            setTextColor(Color.WHITE)
            isChecked = fillScreen
        }
        fillCheck.setOnCheckedChangeListener { _, checked ->
            fillScreen = checked
            controlPreferences.edit().putBoolean("video_fill", checked).apply()
            applyVideoViewport()
        }

        val zoomLabel = makeText("", 13f, Color.WHITE)
        val zoomSeek = SeekBar(this).apply {
            max = 100
            progress = ((displayZoom - 0.75f) * 100f).toInt().coerceIn(0, 100)
        }
        val xLabel = makeText("", 13f, Color.WHITE)
        val xSeek = SeekBar(this).apply {
            max = 60
            progress = ((displayOffsetX + 0.30f) * 100f).toInt().coerceIn(0, 60)
        }
        val yLabel = makeText("", 13f, Color.WHITE)
        val ySeek = SeekBar(this).apply {
            max = 60
            progress = ((displayOffsetY + 0.30f) * 100f).toInt().coerceIn(0, 60)
        }

        fun updateDisplayLabels() {
            zoomLabel.text = "Zoom gambar: " + (displayZoom * 100f).toInt() + "%"
            xLabel.text = "Posisi horizontal: " + (displayOffsetX * 100f).toInt() + "%"
            yLabel.text = "Posisi vertikal: " + (displayOffsetY * 100f).toInt() + "%"
        }
        updateDisplayLabels()

        zoomSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                displayZoom = 0.75f + progress / 100f
                updateDisplayLabels()
                controlPreferences.edit().putFloat("video_zoom", displayZoom).apply()
                applyVideoViewport()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        xSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                displayOffsetX = progress / 100f - 0.30f
                updateDisplayLabels()
                controlPreferences.edit().putFloat("video_x", displayOffsetX).apply()
                applyVideoViewport()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        ySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                displayOffsetY = progress / 100f - 0.30f
                updateDisplayLabels()
                controlPreferences.edit().putFloat("video_y", displayOffsetY).apply()
                applyVideoViewport()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        content.addView(fullscreenCheck)
        content.addView(fillCheck)

        content.addView(makeText("PENGATURAN KONTROL", 11f, Color.rgb(105, 190, 181), true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        val controlSizeLabel = makeText("", 13f, Color.WHITE)
        val controlSizeSeek = SeekBar(this).apply {
            max = 50
            progress = ((controlScale - 0.75f) * 100f).toInt().coerceIn(0, 50)
        }
        val controlOpacityLabel = makeText("", 13f, Color.WHITE)
        val controlOpacitySeek = SeekBar(this).apply {
            max = 65
            progress = ((controlOpacity - 0.35f) * 100f).toInt().coerceIn(0, 65)
        }
        fun updateControlLabels() {
            controlSizeLabel.text = "Ukuran tombol: " + (controlScale * 100f).toInt() + "%"
            controlOpacityLabel.text = "Transparansi tombol: " + (controlOpacity * 100f).toInt() + "%"
        }
        updateControlLabels()
        controlSizeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                controlScale = 0.75f + progress / 100f
                updateControlLabels()
                controlPreferences.edit().putFloat("scale", controlScale).apply()
                applyControlAppearance()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        controlOpacitySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                controlOpacity = 0.35f + progress / 100f
                updateControlLabels()
                controlPreferences.edit().putFloat("opacity", controlOpacity).apply()
                applyControlAppearance()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        content.addView(controlSizeLabel)
        content.addView(controlSizeSeek)
        content.addView(controlOpacityLabel)
        content.addView(controlOpacitySeek)

        content.addView(makeText("OPTIMASI PERFORMA", 11f, Color.rgb(105, 190, 181), true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        content.addView(makeActionButton(
            "Mode performa: " + performancePresetLabel(),
            android.R.drawable.ic_menu_manage,
            false
        ) { showPerformanceDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        content.addView(makeText(
            if (performancePreset == "lite") {
                "Profil Ringan: audio 44,1 kHz, interpolasi audio dan shader dimatikan. Frameskip dapat diatur sendiri."
            } else {
                "Profil Standar: pengaturan audio dan gambar bawaan. Frameskip dapat diatur sendiri."
            },
            11f,
            Color.rgb(151, 164, 175)
        ).apply { setPadding(0, dp(5), 0, dp(2)) })

        content.addView(makeActionButton(
            "Frameskip: " + frameskipModeLabel(),
            android.R.drawable.ic_media_pause,
            false
        ) { showFrameskipDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })

        val lowColorCheck = CheckBox(this).apply {
            text = "Mode warna 16-bit (uji, dapat mengurangi beban memori grafis)"
            setTextColor(Color.WHITE)
            isChecked = lowColorMode
        }
        lowColorCheck.setOnCheckedChangeListener { _, checked ->
            lowColorMode = checked
            controlPreferences.edit().putBoolean("low_color_mode", checked).apply()
            Toast.makeText(
                this,
                "Mode warna 16-bit akan diterapkan setelah game dibuka ulang.",
                Toast.LENGTH_LONG
            ).show()
        }
        content.addView(lowColorCheck)

        if (isMuchiMuchiPork()) {
            content.addView(makeText("OPSI CV1000 - BISA DIATUR TERPISAH", 11f, Color.rgb(105, 190, 181), true).apply {
                setPadding(0, dp(12), 0, dp(4))
            })

            val threadBlitterCheck = CheckBox(this).apply {
                text = "Thread Blitter (uji multi-thread)"
                setTextColor(Color.WHITE)
                isChecked = cv1000ThreadBlitter
            }
            threadBlitterCheck.setOnCheckedChangeListener { _, checked ->
                cv1000ThreadBlitter = checked
                controlPreferences.edit().putBoolean("cv1000_thread_blitter", checked).apply()
                updateCv1000Variables()
            }
            content.addView(threadBlitterCheck)

            val speedHacksCheck = CheckBox(this).apply {
                text = "Speed Hacks (uji, dapat memengaruhi timing)"
                setTextColor(Color.WHITE)
                isChecked = cv1000SpeedHacks
            }
            speedHacksCheck.setOnCheckedChangeListener { _, checked ->
                cv1000SpeedHacks = checked
                controlPreferences.edit().putBoolean("cv1000_speed_hacks", checked).apply()
                updateCv1000Variables()
            }
            content.addView(speedHacksCheck)

            val syncBeforeDrawCheck = CheckBox(this).apply {
                text = "Sinkronisasi blitter sebelum gambar"
                setTextColor(Color.WHITE)
                isChecked = cv1000SyncBeforeDraw
            }
            syncBeforeDrawCheck.setOnCheckedChangeListener { _, checked ->
                cv1000SyncBeforeDraw = checked
                controlPreferences.edit().putBoolean("cv1000_sync_before_draw", checked).apply()
                updateCv1000Variables()
            }
            content.addView(syncBeforeDrawCheck)

            content.addView(makeText(
                "Mulai dari semua opsi CV1000 dalam keadaan mati. Aktifkan satu per satu dan uji apakah gambar tetap normal.",
                10f,
                Color.rgb(151, 164, 175)
            ).apply { setPadding(0, dp(2), 0, dp(4)) })
        }

        content.addView(makeText("PENGATURAN GAMBAR", 11f, Color.rgb(105, 190, 181), true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        content.addView(zoomLabel)
        content.addView(zoomSeek)
        content.addView(xLabel)
        content.addView(xSeek)
        content.addView(yLabel)
        content.addView(ySeek)

        content.addView(makeActionButton(
            "Perataan gambar: " + alignmentLabel(),
            android.R.drawable.ic_menu_sort_by_size,
            false
        ) { showAlignmentDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        content.addView(makeActionButton(
            "Orientasi: " + orientationLabel(),
            android.R.drawable.ic_menu_rotate,
            false
        ) { showOrientationDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        content.addView(makeActionButton(
            "Filter gambar: " + shaderLabel(),
            android.R.drawable.ic_menu_gallery,
            false
        ) { showShaderDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        content.addView(makeActionButton(
            "Preset tombol: " + controlPresetLabel(),
            android.R.drawable.ic_menu_sort_by_size,
            false
        ) { showControlPresetDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        content.addView(makeActionButton(
            "Pemetaan tombol",
            android.R.drawable.ic_menu_preferences,
            false
        ) { showButtonMappingDialog() }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(content)
        }
        AlertDialog.Builder(this)
            .setTitle("Pengaturan emulator")
            .setView(scroll)
            .setNeutralButton("Reset gambar") { _, _ -> resetVideoSettings() }
            .setNegativeButton("Reset kontrol") { _, _ -> resetControlPositionsAndSize() }
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun applyVideoViewport() {
        val view = retroView ?: return
        val width = gameContainer.width
        val height = gameContainer.height
        if (width <= 0 || height <= 0) return

        val screenAspect = width.toFloat() / height.toFloat()
        var viewportWidth = 1.0f
        var viewportHeight = 1.0f
        if (fillScreen) {
            val arcadeAspect = 4.0f / 3.0f
            if (screenAspect > arcadeAspect) {
                viewportHeight = screenAspect / arcadeAspect
            } else {
                viewportWidth = arcadeAspect / screenAspect
            }
        }

        viewportWidth *= displayZoom
        viewportHeight *= displayZoom
        val left = (1.0f - viewportWidth) / 2.0f + displayOffsetX
        val top = (1.0f - viewportHeight) / 2.0f + displayOffsetY
        view.viewport = RectF(left, top, left + viewportWidth, top + viewportHeight)
        view.viewportAlignment = viewportAlignment
    }

    private fun resetVideoSettings() {
        displayZoom = 1.0f
        displayOffsetX = 0.0f
        displayOffsetY = 0.0f
        fillScreen = false
        viewportAlignment = ViewportAlignment.TOP
        controlPreferences.edit()
            .putFloat("video_zoom", displayZoom)
            .putFloat("video_x", displayOffsetX)
            .putFloat("video_y", displayOffsetY)
            .putBoolean("video_fill", fillScreen)
            .putString("video_alignment", "top")
            .apply()
        applyVideoViewport()
        Toast.makeText(this, "Pengaturan gambar dikembalikan.", Toast.LENGTH_SHORT).show()
    }

    private fun setGameFullscreen(enabled: Boolean) {
        val flags = if (enabled) {
            (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
        window.decorView.systemUiVisibility = flags
    }

    private fun applyOrientationMode() {
        requestedOrientation = when (orientationMode) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun currentShaderConfig(): ShaderConfig {
        if (performancePreset == "lite") return ShaderConfig.Default
        return when (shaderMode) {
            "crt" -> ShaderConfig.CRT
            "lcd" -> ShaderConfig.LCD
            "sharp" -> ShaderConfig.Sharp
            else -> ShaderConfig.Default
        }
    }

    private fun alignmentLabel(): String = when (viewportAlignment) {
        ViewportAlignment.TOP -> "Atas"
        ViewportAlignment.BOTTOM -> "Bawah"
        else -> "Tengah"
    }

    private fun orientationLabel(): String = when (orientationMode) {
        "landscape" -> "Lanskap"
        "portrait" -> "Potret"
        else -> "Otomatis"
    }

    private fun shaderLabel(): String {
        val label = when (shaderMode) {
            "crt" -> "CRT"
            "lcd" -> "LCD"
            "sharp" -> "Tajam"
            else -> "Normal"
        }
        return if (performancePreset == "lite" && shaderMode != "normal") {
            "$label (nonaktif di Mode Ringan)"
        } else {
            label
        }
    }

    private fun showAlignmentDialog() {
        val labels = arrayOf("Atas", "Tengah", "Bawah")
        val values = arrayOf(
            ViewportAlignment.TOP,
            ViewportAlignment.CENTER,
            ViewportAlignment.BOTTOM
        )
        val selected = values.indexOf(viewportAlignment).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Perataan gambar")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                viewportAlignment = values[which]
                val value = when (viewportAlignment) {
                    ViewportAlignment.TOP -> "top"
                    ViewportAlignment.BOTTOM -> "bottom"
                    else -> "center"
                }
                controlPreferences.edit().putString("video_alignment", value).apply()
                applyVideoViewport()
                dialog.dismiss()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showOrientationDialog() {
        val labels = arrayOf("Otomatis", "Lanskap", "Potret")
        val values = arrayOf("auto", "landscape", "portrait")
        val selected = values.indexOf(orientationMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Orientasi layar")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                orientationMode = values[which]
                controlPreferences.edit().putString("orientation", orientationMode).apply()
                applyOrientationMode()
                dialog.dismiss()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showShaderDialog() {
        val labels = arrayOf("Normal", "CRT", "LCD", "Tajam")
        val values = arrayOf("normal", "crt", "lcd", "sharp")
        val selected = values.indexOf(shaderMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Filter gambar")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                shaderMode = values[which]
                controlPreferences.edit().putString("shader", shaderMode).apply()
                retroView?.shader = currentShaderConfig()
                dialog.dismiss()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun resetControlPositionsAndSize() {
        controlScale = 1.0f
        controlOpacity = 0.86f
        controlPreferences.edit()
            .putFloat("scale", controlScale)
            .putFloat("opacity", controlOpacity)
            .apply()
        resetControlPositions()
        applyControlAppearance()
    }

    private fun resetControlPositions() {
        controlPanels.forEach { (key, panel) ->
            panel.translationX = 0f
            panel.translationY = 0f
            controlPreferences.edit()
                .remove("pos_" + key + "_x")
                .remove("pos_" + key + "_y")
                .apply()
        }
    }

    private fun performancePresetLabel(): String =
        if (performancePreset == "lite") "Mode Ringan" else "Standar"

    private fun isMuchiMuchiPork(romFile: File? = currentRom): Boolean {
        val fileName = romFile?.nameWithoutExtension
            ?.lowercase(Locale.ROOT)
            ?: return false
        val compactName = fileName.filter { it.isLetterOrDigit() }
        return fileName.startsWith("mmpork") ||
            compactName.startsWith("muchimuchipork")
    }

    private fun performanceVariables(romFile: File? = currentRom): Array<Variable> {
        val fixedFrameskip = when (frameSkipMode) {
            "one" -> "1"
            "two" -> "2"
            "profile" -> if (performancePreset == "lite") "1" else "0"
            else -> "0"
        }
        val frameskipType = if (fixedFrameskip == "0") "disabled" else "Fixed"
        val audioIsLite = performancePreset == "lite"

        val variables = mutableListOf(
            Variable("fbneo-frameskip-type", frameskipType),
            Variable("fbneo-fixed-frameskip", fixedFrameskip),
            Variable("fbneo-samplerate", if (audioIsLite) "44100" else "48000"),
            Variable("fbneo-sample-interpolation", if (audioIsLite) "disabled" else "4-point 3rd order"),
            Variable("fbneo-fm-interpolation", if (audioIsLite) "disabled" else "4-point 3rd order"),
            Variable("fbneo-allow-depth-32", if (lowColorMode) "disabled" else "enabled")
        )

        // Keep CV1000 tuning independent from the global Standard/Lite profile.
        // All three options are off by default to preserve the game's original timing.
        if (isMuchiMuchiPork(romFile)) {
            variables.add(Variable(
                "fbneo-dipswitch-mmpork-Thread_Blitter",
                if (cv1000ThreadBlitter) "On" else "Off"
            ))
            variables.add(Variable(
                "fbneo-dipswitch-mmpork-Speed_Hacks",
                if (cv1000SpeedHacks) "On" else "Off"
            ))
            variables.add(Variable(
                "fbneo-dipswitch-mmpork-Thread_Sync",
                if (cv1000SyncBeforeDraw) "Before Draw" else "Before Exec"
            ))
        }
        return variables.toTypedArray()
    }

    private fun frameskipModeLabel(): String = when (frameSkipMode) {
        "profile" -> "Ikuti profil"
        "one" -> "Tetap 1 dari 2 frame"
        "two" -> "Tetap 2 dari 3 frame"
        else -> "Mati (gambar penuh)"
    }

    private fun showFrameskipDialog() {
        val values = arrayOf("off", "profile", "one", "two")
        val labels = arrayOf(
            "Mati - tampilkan setiap frame",
            "Ikuti profil - Ringan 1:2, Standar mati",
            "Tetap 1 dari 2 frame",
            "Tetap 2 dari 3 frame"
        )
        val selected = values.indexOf(frameSkipMode).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Frameskip")
            .setMessage("Frameskip dapat mengurangi beban render, tetapi gerakan menjadi kurang halus. Pilih Mati bila gambar terlihat berbayang atau tersendat.")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                frameSkipMode = values[which]
                controlPreferences.edit().putString("frameskip_mode", frameSkipMode).apply()
                try {
                    retroView?.updateVariables(*performanceVariables())
                } catch (error: Exception) {
                    android.util.Log.e("FBNeoPerformance", "Gagal mengubah frameskip", error)
                }
                dialog.dismiss()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun updateCv1000Variables() {
        try {
            retroView?.updateVariables(*performanceVariables())
            Toast.makeText(this, "Pengaturan CV1000 diperbarui.", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            android.util.Log.e("FBNeoPerformance", "Gagal mengubah opsi CV1000", error)
            Toast.makeText(this, "Pengaturan disimpan untuk sesi game berikutnya.", Toast.LENGTH_LONG).show()
        }
    }

    private fun showPerformanceDialog() {
        val labels = arrayOf(
            "Standar - gambar dan suara lebih halus",
            "Mode Ringan - kurangi beban untuk HP kelas menengah"
        )
        val selected = if (performancePreset == "lite") 1 else 0

        AlertDialog.Builder(this)
            .setTitle("Optimasi performa")
            .setMessage(
                "Mode Ringan menurunkan samplerate ke 44,1 kHz, mematikan interpolasi audio " +
                    "dan filter shader. Frameskip serta opsi CV1000 sekarang bisa diatur terpisah; " +
                    "keduanya tidak dikunci oleh profil Ringan atau Standar."
            )
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                performancePreset = if (which == 1) "lite" else "standard"
                controlPreferences.edit()
                    .putString("performance_preset", performancePreset)
                    .apply()

                try {
                    retroView?.updateVariables(*performanceVariables())
                    retroView?.shader = currentShaderConfig()
                } catch (error: Exception) {
                    android.util.Log.e("FBNeoPerformance", "Gagal menerapkan profil performa", error)
                    Toast.makeText(
                        this,
                        "Profil disimpan. Pengaturan akan diterapkan saat game dibuka ulang.",
                        Toast.LENGTH_LONG
                    ).show()
                }

                dialog.dismiss()
                Toast.makeText(
                    this,
                    if (performancePreset == "lite") {
                        "Mode Ringan aktif. Buka ulang game agar pengaturan audio diterapkan sepenuhnya."
                    } else {
                        "Mode Standar aktif. Buka ulang game agar seluruh pengaturan kembali normal."
                    },
                    Toast.LENGTH_LONG
                ).show()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun controlPresetLabel(): String =
        if (controlPreset == "neogeo") "Neo Geo (A B C D)" else "Standar (A B X Y)"

    private fun showControlPresetDialog() {
        val labels = arrayOf(
            "Standar - empat tombol bentuk diamond",
            "Neo Geo - empat tombol sejajar A B C D"
        )
        val selected = if (controlPreset == "neogeo") 1 else 0
        AlertDialog.Builder(this)
            .setTitle("Preset tombol")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                controlPreset = if (which == 1) "neogeo" else "standard"
                controlPreferences.edit().putString("control_preset", controlPreset).apply()
                resetControlPositions()
                rebuildControlOverlay()
                dialog.dismiss()
                showControlSettings()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun rebuildControlOverlay() {
        val oldOverlay = controlOverlay ?: return
        val index = gameContainer.indexOfChild(oldOverlay)
        if (index >= 0) gameContainer.removeViewAt(index)
        val overlay = buildControls()
        controlOverlay = overlay
        gameContainer.addView(overlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun showButtonMappingDialog() {
        val displayLabels = if (controlPreset == "neogeo") {
            arrayOf("A", "B", "C", "D")
        } else {
            arrayOf("A", "B", "X", "Y")
        }
        val internalLabels = arrayOf("A", "B", "X", "Y")
        AlertDialog.Builder(this)
            .setTitle("Pilih tombol virtual")
            .setItems(displayLabels) { _, index ->
                choosePhysicalButton(internalLabels[index], displayLabels[index])
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun choosePhysicalButton(label: String, displayLabel: String = label) {
        val optionNames = arrayOf("A", "B", "X", "Y", "L1", "R1", "L2", "R2")
        val optionCodes = intArrayOf(
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_L2,
            KeyEvent.KEYCODE_BUTTON_R2
        )
        val current = buttonMapping[label] ?: KeyEvent.KEYCODE_BUTTON_A
        val selected = optionCodes.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Pemetaan tombol " + displayLabel)
            .setSingleChoiceItems(optionNames, selected) { dialog, which ->
                val keyCode = optionCodes[which]
                buttonMapping[label] = keyCode
                controlPreferences.edit().putInt("map_" + label, keyCode).apply()
                virtualButtons[label]?.setKeyCode(keyCode)
                dialog.dismiss()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun makeArcadeUtilityButton(label: String, keyCode: Int): View {
        return TextView(this).apply {
            text = label
            textSize = 9f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(226, 232, 235))
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            contentDescription = label
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(75, 83, 89), Color.rgb(28, 33, 38), Color.rgb(12, 15, 18))
            ).apply {
                cornerRadius = dp(7).toFloat()
                setStroke(dp(1), Color.rgb(112, 121, 126))
            }
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        setTextColor(Color.rgb(105, 226, 218))
                        retroView?.sendKeyEvent(KeyEvent.ACTION_DOWN, keyCode)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        setTextColor(Color.rgb(226, 232, 235))
                        retroView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode)
                        true
                    }
                    else -> true
                }
            }
        }
    }

    private inner class ArcadeButtonView(
        private val buttonLabel: String,
        private var keyCode: Int,
        private val buttonColor: Int
    ) : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var isDown = false

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "Tombol " + buttonLabel
        }

        fun setKeyCode(newKeyCode: Int) {
            keyCode = newKeyCode
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desired = dp(49)
            setMeasuredDimension(
                resolveSize(desired, widthMeasureSpec),
                resolveSize(desired, heightMeasureSpec)
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height).toFloat()
            if (side <= 0f) return
            val cx = width / 2f
            val cy = height / 2f
            val radius = side * 0.46f
            val pressScale = if (isDown) 0.94f else 1f

            canvas.save()
            canvas.scale(pressScale, pressScale, cx, cy)

            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(5, 8, 10)
            canvas.drawCircle(cx, cy + radius * 0.11f, radius * 1.02f, paint)

            paint.shader = RadialGradient(
                cx - radius * 0.30f,
                cy - radius * 0.40f,
                radius * 1.65f,
                intArrayOf(
                    Color.rgb(250, 251, 248),
                    Color.rgb(153, 162, 165),
                    Color.rgb(56, 64, 69)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side * 0.025f
            paint.color = Color.rgb(225, 231, 229)
            canvas.drawCircle(cx, cy, radius * 0.86f, paint)
            paint.style = Paint.Style.FILL

            val buttonRadius = radius * 0.73f
            paint.shader = RadialGradient(
                cx - buttonRadius * 0.30f,
                cy - buttonRadius * 0.40f,
                buttonRadius * 1.55f,
                intArrayOf(
                    lighten(buttonColor, 1.62f),
                    buttonColor,
                    darken(buttonColor, 0.48f)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy + radius * 0.015f, buttonRadius, paint)
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side * 0.018f
            paint.color = darken(buttonColor, 0.38f)
            canvas.drawCircle(cx, cy + radius * 0.015f, buttonRadius, paint)
            paint.style = Paint.Style.FILL

            paint.shader = LinearGradient(
                cx,
                cy - buttonRadius * 0.82f,
                cx,
                cy - buttonRadius * 0.03f,
                Color.argb(145, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawOval(
                RectF(
                    cx - buttonRadius * 0.62f,
                    cy - buttonRadius * 0.77f,
                    cx + buttonRadius * 0.62f,
                    cy - buttonRadius * 0.08f
                ),
                paint
            )
            paint.shader = null

            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = side * 0.32f
            paint.setShadowLayer(side * 0.018f, 0f, side * 0.02f, Color.BLACK)
            val baseline = cy - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText(buttonLabel, cx, baseline, paint)
            paint.clearShadowLayer()

            canvas.restore()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isDown = true
                    retroView?.sendKeyEvent(KeyEvent.ACTION_DOWN, keyCode)
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (isDown) retroView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode)
                    isDown = false
                    invalidate()
                    performClick()
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (isDown) retroView?.sendKeyEvent(KeyEvent.ACTION_UP, keyCode)
                    isDown = false
                    invalidate()
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        private fun lighten(color: Int, factor: Float): Int {
            return Color.rgb(
                (Color.red(color) * factor).toInt().coerceAtMost(255),
                (Color.green(color) * factor).toInt().coerceAtMost(255),
                (Color.blue(color) * factor).toInt().coerceAtMost(255)
            )
        }

        private fun darken(color: Int, factor: Float): Int {
            return Color.rgb(
                (Color.red(color) * factor).toInt().coerceAtLeast(0),
                (Color.green(color) * factor).toInt().coerceAtLeast(0),
                (Color.blue(color) * factor).toInt().coerceAtLeast(0)
            )
        }
    }

    private inner class ArcadeJoystickView : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var activeKeys: Set<Int> = emptySet()
        private var offsetX = 0f
        private var offsetY = 0f

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "Joystick arah permainan"
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desired = dp(136)
            setMeasuredDimension(
                resolveSize(desired, widthMeasureSpec),
                resolveSize(desired, heightMeasureSpec)
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height).toFloat()
            if (side <= 0f) return
            val cx = width / 2f
            val cy = height / 2f
            val plateRadius = side * 0.46f

            paint.shader = LinearGradient(
                cx,
                cy - plateRadius,
                cx,
                cy + plateRadius,
                intArrayOf(Color.rgb(222, 226, 222), Color.rgb(91, 101, 106), Color.rgb(42, 49, 54)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(
                RectF(
                    cx - plateRadius,
                    cy - plateRadius,
                    cx + plateRadius,
                    cy + plateRadius
                ),
                side * 0.09f,
                side * 0.09f,
                paint
            )
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side * 0.018f
            paint.color = Color.rgb(235, 238, 233)
            canvas.drawRoundRect(
                RectF(
                    cx - plateRadius * 0.94f,
                    cy - plateRadius * 0.94f,
                    cx + plateRadius * 0.94f,
                    cy + plateRadius * 0.94f
                ),
                side * 0.08f,
                side * 0.08f,
                paint
            )
            paint.style = Paint.Style.FILL

            drawScrew(canvas, cx - plateRadius * 0.78f, cy - plateRadius * 0.78f, side)
            drawScrew(canvas, cx + plateRadius * 0.78f, cy - plateRadius * 0.78f, side)
            drawScrew(canvas, cx - plateRadius * 0.78f, cy + plateRadius * 0.78f, side)
            drawScrew(canvas, cx + plateRadius * 0.78f, cy + plateRadius * 0.78f, side)

            val baseRadius = side * 0.365f
            paint.shader = RadialGradient(
                cx - baseRadius * 0.25f,
                cy - baseRadius * 0.30f,
                baseRadius * 1.55f,
                intArrayOf(Color.rgb(233, 236, 232), Color.rgb(100, 109, 113), Color.rgb(25, 30, 34)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, baseRadius, paint)
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side * 0.025f
            paint.color = Color.rgb(26, 31, 35)
            canvas.drawCircle(cx, cy, baseRadius * 0.84f, paint)
            paint.style = Paint.Style.FILL

            paint.shader = RadialGradient(
                cx - baseRadius * 0.2f,
                cy - baseRadius * 0.2f,
                baseRadius,
                intArrayOf(Color.rgb(72, 81, 86), Color.rgb(27, 33, 38), Color.rgb(8, 11, 14)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, baseRadius * 0.79f, paint)
            paint.shader = null

            drawArrow(canvas, cx, cy - baseRadius * 0.72f, side * 0.065f, KeyEvent.KEYCODE_DPAD_UP)
            drawArrow(canvas, cx, cy + baseRadius * 0.72f, side * 0.065f, KeyEvent.KEYCODE_DPAD_DOWN)
            drawArrow(canvas, cx - baseRadius * 0.72f, cy, side * 0.065f, KeyEvent.KEYCODE_DPAD_LEFT)
            drawArrow(canvas, cx + baseRadius * 0.72f, cy, side * 0.065f, KeyEvent.KEYCODE_DPAD_RIGHT)

            val knobX = cx + offsetX * side * 0.12f
            val knobY = cy + offsetY * side * 0.12f
            val knobRadius = side * 0.205f
            paint.shader = RadialGradient(
                knobX - knobRadius * 0.36f,
                knobY - knobRadius * 0.42f,
                knobRadius * 1.58f,
                intArrayOf(Color.rgb(255, 120, 113), Color.rgb(205, 35, 38), Color.rgb(75, 9, 12)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(knobX, knobY + side * 0.015f, knobRadius, paint)
            paint.shader = null

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = side * 0.018f
            paint.color = Color.rgb(66, 21, 23)
            canvas.drawCircle(knobX, knobY + side * 0.015f, knobRadius, paint)
            paint.style = Paint.Style.FILL

            paint.shader = LinearGradient(
                knobX,
                knobY - knobRadius * 0.80f,
                knobX,
                knobY - knobRadius * 0.05f,
                Color.argb(150, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawOval(
                RectF(
                    knobX - knobRadius * 0.58f,
                    knobY - knobRadius * 0.76f,
                    knobX + knobRadius * 0.58f,
                    knobY - knobRadius * 0.10f
                ),
                paint
            )
            paint.shader = null
        }

        private fun drawScrew(canvas: Canvas, x: Float, y: Float, side: Float) {
            paint.shader = null
            paint.color = Color.rgb(49, 56, 61)
            canvas.drawCircle(x, y, side * 0.034f, paint)
            paint.color = Color.rgb(209, 214, 211)
            canvas.drawCircle(x, y, side * 0.023f, paint)
            paint.color = Color.rgb(75, 82, 86)
            paint.strokeWidth = side * 0.009f
            canvas.drawLine(x - side * 0.014f, y, x + side * 0.014f, y, paint)
        }

        private fun drawArrow(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            arrowSize: Float,
            keyCode: Int
        ) {
            val path = Path()
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    path.moveTo(cx, cy - arrowSize)
                    path.lineTo(cx - arrowSize * 0.72f, cy + arrowSize * 0.60f)
                    path.lineTo(cx + arrowSize * 0.72f, cy + arrowSize * 0.60f)
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    path.moveTo(cx, cy + arrowSize)
                    path.lineTo(cx - arrowSize * 0.72f, cy - arrowSize * 0.60f)
                    path.lineTo(cx + arrowSize * 0.72f, cy - arrowSize * 0.60f)
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    path.moveTo(cx - arrowSize, cy)
                    path.lineTo(cx + arrowSize * 0.60f, cy - arrowSize * 0.72f)
                    path.lineTo(cx + arrowSize * 0.60f, cy + arrowSize * 0.72f)
                }
                else -> {
                    path.moveTo(cx + arrowSize, cy)
                    path.lineTo(cx - arrowSize * 0.60f, cy - arrowSize * 0.72f)
                    path.lineTo(cx - arrowSize * 0.60f, cy + arrowSize * 0.72f)
                }
            }
            path.close()
            paint.color = if (activeKeys.contains(keyCode)) {
                Color.rgb(105, 226, 218)
            } else {
                Color.rgb(180, 188, 190)
            }
            canvas.drawPath(path, paint)
        }

        private fun updateTouch(x: Float, y: Float) {
            val side = minOf(width, height).toFloat()
            if (side <= 0f) return
            val dx = ((x - width / 2f) / (side * 0.34f)).coerceIn(-1f, 1f)
            val dy = ((y - height / 2f) / (side * 0.34f)).coerceIn(-1f, 1f)
            val nextKeys = mutableSetOf<Int>()
            if (dx < -0.20f) nextKeys.add(KeyEvent.KEYCODE_DPAD_LEFT)
            if (dx > 0.20f) nextKeys.add(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (dy < -0.20f) nextKeys.add(KeyEvent.KEYCODE_DPAD_UP)
            if (dy > 0.20f) nextKeys.add(KeyEvent.KEYCODE_DPAD_DOWN)

            (activeKeys - nextKeys).forEach {
                retroView?.sendKeyEvent(KeyEvent.ACTION_UP, it)
            }
            (nextKeys - activeKeys).forEach {
                retroView?.sendKeyEvent(KeyEvent.ACTION_DOWN, it)
            }
            activeKeys = nextKeys
            offsetX = dx
            offsetY = dy
            invalidate()
        }

        private fun releaseAll() {
            activeKeys.forEach {
                retroView?.sendKeyEvent(KeyEvent.ACTION_UP, it)
            }
            activeKeys = emptySet()
            offsetX = 0f
            offsetY = 0f
            invalidate()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    updateTouch(event.x, event.y)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                    releaseAll()
                    performClick()
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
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
                        "Kontrol, posisi gambar, layar penuh, orientasi, dan filter dapat diatur."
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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val gamepadKey = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_L2,
            KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_START -> true
            else -> false
        }
        if (retroView != null && gamepadKey &&
            (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP)
        ) {
            retroView?.sendKeyEvent(event.action, event.keyCode)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val joystickSource = (event.source and InputDevice.SOURCE_JOYSTICK) ==
            InputDevice.SOURCE_JOYSTICK
        if (retroView != null && joystickSource && event.action == MotionEvent.ACTION_MOVE) {
            var x = event.getAxisValue(MotionEvent.AXIS_X)
            var y = event.getAxisValue(MotionEvent.AXIS_Y)
            if (abs(x) < 0.15f) x = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            if (abs(y) < 0.15f) y = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            val nextKeys = mutableSetOf<Int>()
            if (x < -0.45f) nextKeys.add(KeyEvent.KEYCODE_DPAD_LEFT)
            if (x > 0.45f) nextKeys.add(KeyEvent.KEYCODE_DPAD_RIGHT)
            if (y < -0.45f) nextKeys.add(KeyEvent.KEYCODE_DPAD_UP)
            if (y > 0.45f) nextKeys.add(KeyEvent.KEYCODE_DPAD_DOWN)
            (activeExternalAxisKeys - nextKeys).forEach {
                retroView?.sendKeyEvent(KeyEvent.ACTION_UP, it)
            }
            (nextKeys - activeExternalAxisKeys).forEach {
                retroView?.sendKeyEvent(KeyEvent.ACTION_DOWN, it)
            }
            activeExternalAxisKeys.clear()
            activeExternalAxisKeys.addAll(nextKeys)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        gameContainer.post { applyVideoViewport() }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && retroView != null && fullscreenMode) {
            setGameFullscreen(true)
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (retroView != null) stopEmulator() else super.onBackPressed()
    }
}
