package com.example.keepnotes.ui.drawing

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.keepnotes.R
import com.example.keepnotes.databinding.ActivityDrawingBinding
import java.io.File
import java.io.FileOutputStream

class DrawingActivity : AppCompatActivity() {

    companion object {
        const val RESULT_IMAGE_PATH = "result_image_path"
    }

    private lateinit var binding: ActivityDrawingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDrawingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        binding.btnBack.setOnClickListener { finish() }
        binding.btnUndo.setOnClickListener { binding.drawingView.undo() }
        binding.btnClear.setOnClickListener { binding.drawingView.clear() }
        binding.btnSave.setOnClickListener { saveDrawing() }

        binding.btnDrawBlack.setOnClickListener { binding.drawingView.setBrushColor(Color.parseColor("#212121")) }
        binding.btnDrawRed.setOnClickListener { binding.drawingView.setBrushColor(Color.parseColor("#E53935")) }
        binding.btnDrawBlue.setOnClickListener { binding.drawingView.setBrushColor(Color.parseColor("#1E88E5")) }
        binding.btnDrawGreen.setOnClickListener { binding.drawingView.setBrushColor(Color.parseColor("#43A047")) }
        binding.btnDrawOrange.setOnClickListener { binding.drawingView.setBrushColor(Color.parseColor("#FB8C00")) }
        binding.btnEraser.setOnClickListener { binding.drawingView.setBrushColor(Color.WHITE) }

        binding.btnSizeSmall.setOnClickListener { binding.drawingView.setBrushSize(5f) }
        binding.btnSizeMedium.setOnClickListener { binding.drawingView.setBrushSize(12f) }
        binding.btnSizeLarge.setOnClickListener { binding.drawingView.setBrushSize(22f) }
    }

    private fun saveDrawing() {
        if (!binding.drawingView.hasDrawing()) {
            Toast.makeText(this, R.string.draw_empty, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val mediaDir = File(filesDir, "media").apply { if (!exists()) mkdirs() }
            val outFile = File(mediaDir, "draw_${System.currentTimeMillis()}.png")
            val bitmap = binding.drawingView.exportBitmap()
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            bitmap.recycle()
            setResult(RESULT_OK, Intent().putExtra(RESULT_IMAGE_PATH, outFile.absolutePath))
            finish()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error) + ": ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
