package com.example.camtexttoqr

import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.camtexttoqr.databinding.ActivityMainBinding
import com.google.android.material.button.MaterialButton
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class SavedCodeItem(
    val id: Long,
    val name: String,
    val code: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var currentQrBitmap: Bitmap? = null
    private var currentEncodedText: String = ""
    private val savedItems = mutableListOf<SavedCodeItem>()

    private val prefs by lazy {
        getSharedPreferences("cam_text_to_qr_prefs", Context.MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        loadSavedItems()
        renderSavedList()
        setupListeners()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun setupListeners() {
        binding.etContent.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateQrCode(s?.toString().orEmpty())
            }
        })

        binding.switchStripWhitespace.setOnCheckedChangeListener { _, _ ->
            updateQrCode(binding.etContent.text?.toString().orEmpty())
        }

        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                renderSavedList(s?.toString().orEmpty())
            }
        })

        binding.btnPaste.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clipText = clipboard.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
                .orEmpty()

            if (clipText.isBlank()) {
                Toast.makeText(this, "클립보드에 텍스트가 없습니다.", Toast.LENGTH_SHORT).show()
            } else {
                setOriginalText(clipText)
            }
        }

        binding.btnAddToList.setOnClickListener {
            if (currentEncodedText.isNotEmpty()) {
                showSaveToListDialog(currentEncodedText)
            }
        }

        binding.btnSave.setOnClickListener {
            currentQrBitmap?.let { saveQrToGallery(it) }
        }

        binding.btnShareQr.setOnClickListener {
            currentQrBitmap?.let { shareQrBitmap(it) }
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        val extractedText = when (intent.action) {
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    intent.getStringExtra(Intent.EXTRA_TEXT)
                } else null
            }
            Intent.ACTION_PROCESS_TEXT -> {
                intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            }
            else -> null
        }

        if (!extractedText.isNullOrBlank()) {
            setOriginalText(extractedText)
        }
    }

    private fun setOriginalText(rawText: String) {
        val displayValue = if (binding.switchStripWhitespace.isChecked) {
            rawText.replace(Regex("\\s+"), "")
        } else {
            rawText.trim()
        }
        binding.etContent.setText(displayValue)
        binding.etContent.setSelection(displayValue.length)
    }

    private fun updateQrCode(rawText: String) {
        val textForQr = if (binding.switchStripWhitespace.isChecked) {
            rawText.replace(Regex("\\s+"), "")
        } else {
            rawText.trim()
        }
        currentEncodedText = textForQr

        if (textForQr.isEmpty()) {
            currentQrBitmap = null
            binding.ivQrCode.setImageBitmap(null)
            binding.tvEmptyState.visibility = View.VISIBLE
            binding.tvEncodedPreview.visibility = View.GONE
            binding.btnAddToList.isEnabled = false
            binding.btnSave.isEnabled = false
            binding.btnShareQr.isEnabled = false
            return
        }

        binding.tvEncodedPreview.text = "QR 반영 값: $textForQr"
        binding.tvEncodedPreview.visibility = View.VISIBLE

        val bitmap = generateQrBitmap(textForQr, 900)
        currentQrBitmap = bitmap
        binding.ivQrCode.setImageBitmap(bitmap)
        binding.tvEmptyState.visibility = View.GONE
        binding.btnAddToList.isEnabled = bitmap != null
        binding.btnSave.isEnabled = bitmap != null
        binding.btnShareQr.isEnabled = bitmap != null
    }

    private fun showSaveToListDialog(codeText: String) {
        val input = EditText(this).apply {
            hint = "상품명 또는 메모 입력 (예: 880 바코드)"
            setSingleLine(true)
            setPadding(48, 32, 48, 24)
        }

        AlertDialog.Builder(this)
            .setTitle("목록에 저장")
            .setMessage("코드: $codeText")
            .setView(input)
            .setPositiveButton("저장") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { codeText.take(20) }
                savedItems.add(0, SavedCodeItem(System.currentTimeMillis(), name, codeText))
                persistSavedItems()
                renderSavedList(binding.etSearch.text?.toString().orEmpty())
                Toast.makeText(this, "'$name' 저장 완료", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun loadSavedItems() {
        savedItems.clear()
        val raw = prefs.getString("saved_items_json", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                savedItems.add(
                    SavedCodeItem(
                        id = obj.optLong("id", i.toLong()),
                        name = obj.optString("name", ""),
                        code = obj.optString("code", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun persistSavedItems() {
        val array = JSONArray()
        savedItems.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("code", item.code)
            })
        }
        prefs.edit().putString("saved_items_json", array.toString()).apply()
    }

    private fun renderSavedList(query: String = "") {
        binding.llSavedList.removeAllViews()
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            savedItems
        } else {
            savedItems.filter {
                it.name.lowercase().contains(q) || it.code.lowercase().contains(q)
            }
        }

        if (filtered.isEmpty()) {
            binding.tvListEmpty.visibility = View.VISIBLE
            binding.tvListEmpty.text = if (savedItems.isEmpty()) {
                "저장된 항목이 없습니다.\n위에서 텍스트를 입력한 뒤 '목록에 저장'을 눌러보세요."
            } else {
                "'$query'에 대한 검색 결과가 없습니다."
            }
            return
        }

        binding.tvListEmpty.visibility = View.GONE
        val inflater = LayoutInflater.from(this)
        filtered.forEach { item ->
            val itemView = inflater.inflate(R.layout.item_saved_code, binding.llSavedList, false)
            itemView.findViewById<TextView>(R.id.tvItemName).text = item.name
            itemView.findViewById<TextView>(R.id.tvItemCode).text = item.code

            itemView.setOnClickListener {
                binding.etContent.setText(item.code)
                binding.etContent.setSelection(item.code.length)
                binding.scrollView.smoothScrollTo(0, 0)
            }

            itemView.findViewById<MaterialButton>(R.id.btnDeleteItem).setOnClickListener {
                savedItems.removeAll { it.id == item.id }
                persistSavedItems()
                renderSavedList(binding.etSearch.text?.toString().orEmpty())
            }

            binding.llSavedList.addView(itemView)
        }
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2
            )
            val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (bitMatrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "QR 코드 생성에 실패했습니다.", Toast.LENGTH_SHORT).show()
            null
        }
    }

    private fun saveQrToGallery(bitmap: Bitmap) {
        val filename = "QR_${System.currentTimeMillis()}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CamTextToQR")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            Toast.makeText(this, "저장에 실패했습니다.", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            }
            Toast.makeText(this, "갤러리에 저장되었습니다.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "저장 중 오류가 발생했습니다.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareQrBitmap(bitmap: Bitmap) {
        try {
            val cacheDir = File(cacheDir, "qr_images").apply { mkdirs() }
            val file = File(cacheDir, "shared_qr.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "QR 이미지 공유"))
        } catch (e: Exception) {
            Toast.makeText(this, "공유 중 오류가 발생했습니다.", Toast.LENGTH_SHORT).show()
        }
    }
}
