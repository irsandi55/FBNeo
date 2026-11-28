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
        val temporary = File(stateDirectory, "${destination.name}.tmp")
        stateOperationInProgress = true
        Toast.makeText(this, "Menyimpan state...", Toast.LENGTH_SHORT).show()

        Thread {
            val message = try {
                temporary.delete()
                val saved = view.serializeStateToFile(temporary.absolutePath)
                if (!saved || !temporary.isFile || temporary.length() == 0L) {
                    throw IllegalStateException(
                        "FBNeo tidak berhasil menulis state. Periksa log native untuk detail."
                    )
                }

                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
                "State berhasil disimpan ke Slot $slot."
            } catch (error: Throwable) {
                temporary.delete()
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
                val loaded = view.unserializeStateFromFile(file.absolutePath)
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
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(4))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(63, 70, 75), Color.rgb(24, 29, 34), Color.rgb(11, 15, 19))
            ).apply {
                cornerRadius = dp(13).toFloat()
                setStroke(dp(1), Color.rgb(91, 101, 107))
            }
        }

        val joystick = ArcadeJoystickView()
        controls.addView(joystick, LinearLayout.LayoutParams(0, dp(136), 1.05f))

        val faceButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        topRow.addView(
            ArcadeButtonView("Y", KeyEvent.KEYCODE_BUTTON_Y, Color.rgb(22, 177, 211)),
            LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            }
        )
        topRow.addView(
            ArcadeButtonView("X", KeyEvent.KEYCODE_BUTTON_X, Color.rgb(202, 45, 48)),
            LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            }
        )
        faceButtons.addView(topRow)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottomRow.addView(
            ArcadeButtonView("B", KeyEvent.KEYCODE_BUTTON_B, Color.rgb(202, 45, 48)),
            LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            }
        )
        bottomRow.addView(
            ArcadeButtonView("A", KeyEvent.KEYCODE_BUTTON_A, Color.rgb(22, 177, 211)),
            LinearLayout.LayoutParams(dp(49), dp(49)).apply {
                setMargins(dp(2), dp(1), dp(2), dp(1))
            }
        )
        faceButtons.addView(bottomRow)
        controls.addView(faceButtons, LinearLayout.LayoutParams(0, dp(112), 1.05f))

        val systemButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), 0, dp(3), 0)
        }
        systemButtons.addView(
            makeArcadeUtilityButton("COIN", KeyEvent.KEYCODE_BUTTON_SELECT),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            ).apply { bottomMargin = dp(7) }
        )
        systemButtons.addView(
            makeArcadeUtilityButton("START", KeyEvent.KEYCODE_BUTTON_START),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(38)
            )
        )
        controls.addView(systemButtons, LinearLayout.LayoutParams(0, dp(96), 0.78f))
        return controls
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
        private val keyCode: Int,
        private val buttonColor: Int
    ) : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var isDown = false

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "Tombol " + buttonLabel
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
