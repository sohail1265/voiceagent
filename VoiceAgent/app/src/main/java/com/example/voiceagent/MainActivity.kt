package com.example.voiceagent

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File

class MainActivity : Activity(), RecognitionListener {

    private val modelAsset = "model-en"          // folder name inside app/src/main/assets/
    private var model: Model? = null
    private var speech: SpeechService? = null

    private lateinit var status: TextView
    private lateinit var button: Button

    private val perms = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_CONTACTS
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply { text = "Loading model..."; textSize = 18f; gravity = Gravity.CENTER }
        button = Button(this).apply {
            text = "Tap & speak"
            isEnabled = false
            setOnClickListener { startListening() }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(button)
        })

        if (perms.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(perms, 1)
        }
        loadModel()
    }

    // ---- Model loading (copies assets -> internal storage once, fully offline) ----
    private fun loadModel() {
        Thread {
            try {
                val dest = File(filesDir, modelAsset)
                val ready = File(dest, ".ready")
                if (!ready.exists()) {
                    dest.deleteRecursively()
                    copyAssets(modelAsset, dest)
                    ready.writeText("ok")
                }
                model = Model(dest.absolutePath)
                runOnUiThread { status.text = "Ready. Say: \"set alarm at seven thirty\" or \"call Ali\""; button.isEnabled = true }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Model error: ${e.message}\nPut a Vosk model in assets/$modelAsset" }
            }
        }.start()
    }

    private fun copyAssets(path: String, dest: File) {
        val children = assets.list(path) ?: emptyArray()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            assets.open(path).use { i -> dest.outputStream().use { o -> i.copyTo(o) } }
        } else {
            dest.mkdirs()
            children.forEach { copyAssets("$path/$it", File(dest, it)) }
        }
    }

    // ---- Listening ----
    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(perms, 1); return
        }
        val m = model ?: return
        speech?.stop()
        speech = SpeechService(Recognizer(m, 16000.0f), 16000.0f)
        speech?.startListening(this, 10000)
        status.text = "Listening..."
    }

    private fun stopListening() {
        speech?.stop()
        speech?.shutdown()
        speech = null
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onResult(hypothesis: String?) {
        val text = JSONObject(hypothesis ?: return).optString("text")
        if (text.isBlank()) return
        stopListening()
        status.text = "Heard: $text"
        handle(CommandParser.parse(text))
    }
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(e: Exception?) { status.text = "Error: ${e?.message}" }
    override fun onTimeout() { stopListening(); status.text = "Nothing heard. Tap again." }

    // ---- Actions (all via Android's built-in apps, no internet) ----
    private fun handle(cmd: CommandParser.Command) {
        when (cmd) {
            is CommandParser.Command.SetAlarm -> setAlarm(cmd.hour, cmd.minute)
            is CommandParser.Command.Call -> callContact(cmd.name)
            CommandParser.Command.Unknown -> toast("Command samajh nahi aaya")
        }
    }

    private fun setAlarm(hour: Int, minute: Int) {
        val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Voice Agent")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        try {
            startActivity(i)
            toast("Alarm set: %02d:%02d".format(hour, minute))
        } catch (e: Exception) {
            toast("Alarm set nahi hua: ${e.message}")
        }
    }

    private fun callContact(name: String) {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
        ) { requestPermissions(perms, 1); toast("Permissions do, phir dobara bolo"); return }

        val number = findNumber(name)
        if (number == null) { toast("Contact nahi mila: $name"); return }
        startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number))))
    }

    private fun findNumber(name: String): String? {
        val cursor = contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"), null
        )
        cursor?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        super.onDestroy()
        stopListening()
        model?.close()
    }
}
