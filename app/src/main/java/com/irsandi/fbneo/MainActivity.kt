package com.irsandi.fbneo

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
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

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var gameContainer: FrameLayout
    private var retroView: GLRetroView? = null

    private val romPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) copyAndStartRom(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16, 20, 24))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 18f
            setTextColor(Color.WHITE)
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))

        val chooseButton = Button(this).apply {
            text = getString(R.string.select_rom)
            setOnClickListener { romPicker.launch(arrayOf("*/*")) }
        }
        header.addView(chooseButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(48)
        ))

        val licenseButton = Button(this).apply {
            text = "Lisensi"
            setOnClickListener { showLicenses() }
        }
        header.addView(licenseButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(48)
        ))
        root.addView(header)

        statusText = TextView(this).apply {
            text = getString(R.string.waiting_rom)
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(dp(2), dp(4), dp(2), dp(6))
        }
        root.addView(statusText)

        gameContainer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        root.addView(gameContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        root.addView(buildControls(), LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
    }

    private fun buildControls(): View {
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(2))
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

    private fun copyAndStartRom(uri: Uri) {
        try {
            val displayName = contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "game.rom"

            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "game.rom" }
            val romDirectory = File(cacheDir, "roms").apply { mkdirs() }
            val romFile = File(romDirectory, safeName)

            contentResolver.openInputStream(uri)?.use { input ->
                romFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("File ROM tidak dapat dibuka")

            startEmulator(romFile)
        } catch (error: Exception) {
            statusText.text = "Gagal membaca file: ${error.message ?: "kesalahan tidak diketahui"}"
            Toast.makeText(this, statusText.text, Toast.LENGTH_LONG).show()
        }
    }

    private fun startEmulator(romFile: File) {
        if (retroView != null) {
            Toast.makeText(
                this,
                "Tutup dan buka kembali aplikasi untuk memilih game lain.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val coreFile = File(applicationInfo.nativeLibraryDir, "libfbneo_libretro_android.so")
        if (!coreFile.isFile) {
            statusText.text = "Core FBNeo tidak ditemukan di APK."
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
        retroView = view
        gameContainer.removeAllViews()
        gameContainer.addView(view, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        lifecycle.addObserver(view)
        view.requestFocus()
        statusText.text = "Memuat: ${romFile.name}"
    }

    private fun showLicenses() {
        val choices = arrayOf(
            "FBNeo - lisensi non-komersial",
            "LibretroDroid - GNU GPL v3"
        )
        AlertDialog.Builder(this)
            .setTitle("Lisensi perangkat lunak")
            .setItems(choices) { _, index ->
                when (index) {
                    0 -> showLicenseText("Lisensi FBNeo", "licenses/FBNeo-license.txt")
                    1 -> showLicenseText("GNU GPL v3 - LibretroDroid", "licenses/GPL-3.0.txt")
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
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
        val scroll = ScrollView(this).apply {
            addView(message)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(scroll)
            .setPositiveButton("Tutup", null)
            .show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        super.onDestroy()
        retroView = null
    }
}
