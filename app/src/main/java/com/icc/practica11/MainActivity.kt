package com.icc.practica11

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.AdapterView
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.snackbar.Snackbar
import com.icc.practica11.databinding.ActivityMainBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // Launcher para solicitar permisos en Android 9 o menor
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            saveImageToGallery()
        } else {
            showMessage("Permiso de almacenamiento denegado", true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val paint = binding.paintView

        binding.spTool.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                paint.currentTool = PaintView.Tool.values()[position]
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Paleta de color
        binding.btnCBlack.setOnClickListener { applyColor(Color.BLACK) }
        binding.btnCRed.setOnClickListener { applyColor(0xFFF44336.toInt()) }
        binding.btnCGreen.setOnClickListener { applyColor(0xFF4CAF50.toInt()) }
        binding.btnCBlue.setOnClickListener { applyColor(0xFF2196F3.toInt()) }
        binding.btnCYellow.setOnClickListener { applyColor(0xFFFFEB3B.toInt()) }

        // Mezclador RGB
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                val c = Color.rgb(
                    binding.seekR.progress,
                    binding.seekG.progress,
                    binding.seekB.progress
                )
                applyColor(c)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        binding.seekR.setOnSeekBarChangeListener(listener)
        binding.seekG.setOnSeekBarChangeListener(listener)
        binding.seekB.setOnSeekBarChangeListener(listener)

        // Grosor
        binding.seekStroke.setOnSeekBarChangeListener(object :
            SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar?,
                progress: Int,
                fromUser: Boolean
            ) {
                paint.strokeWidthPx = progress.coerceAtLeast(1).toFloat()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Acciones
        binding.btnUndo.setOnClickListener { paint.undo() }
        binding.btnClear.setOnClickListener { paint.clearAll() }

        // Botón Guardar
        binding.btnSave.setOnClickListener {
            checkPermissionAndSave()
        }
    }

    private fun applyColor(color: Int) {
        binding.paintView.currentColor = color
        binding.vColorPreview.setBackgroundColor(color)
    }

    /**
     * Verifica permisos según la versión de Android y procede a guardar
     */
    private fun checkPermissionAndSave() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ no requiere permisos para escribir en MediaStore
            saveImageToGallery()
        } else {
            // Android 9 o menor requiere permiso de escritura
            when {
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED -> {
                    saveImageToGallery()
                }
                else -> {
                    requestPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
        }
    }

    /**
     * Guarda la imagen en la galería del dispositivo
     * Usa scoped storage para Android 10+ y almacenamiento legacy para versiones anteriores
     */
    private fun saveImageToGallery() {
        // Verificar que la vista tenga dimensiones válidas
        if (binding.paintView.width <= 0 || binding.paintView.height <= 0) {
            showMessage("Error: La vista no está lista para guardar", true)
            return
        }

        // Deshabilitar el botón mientras se guarda
        binding.btnSave.isEnabled = false
        showMessage("Guardando imagen...", false)

        // Realizar la operación en un hilo secundario
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Obtener el bitmap de la vista
                val bitmap = withContext(Dispatchers.Main) {
                    binding.paintView.getBitmap()
                }

                if (bitmap == null) {
                    withContext(Dispatchers.Main) {
                        showMessage("Error: No se pudo crear la imagen", true)
                        binding.btnSave.isEnabled = true
                    }
                    return@launch
                }

                // Generar nombre de archivo con timestamp
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                    .format(Date())
                val fileName = "MiniPaint_$timestamp.png"

                val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // Android 10+ usando MediaStore
                    saveBitmapToMediaStore(bitmap, fileName)
                } else {
                    // Android 9 o menor usando almacenamiento tradicional
                    saveBitmapLegacy(bitmap, fileName)
                }

                // Mostrar resultado en el hilo principal
                withContext(Dispatchers.Main) {
                    if (saved) {
                        showMessage("Imagen guardada exitosamente: $fileName", false)
                    } else {
                        showMessage("Error al guardar la imagen", true)
                    }
                    binding.btnSave.isEnabled = true
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    showMessage("Error: ${e.message}", true)
                    binding.btnSave.isEnabled = true
                }
            }
        }
    }

    /**
     * Guarda el bitmap usando MediaStore (Android 10+)
     * No requiere permisos de almacenamiento
     */
    private fun saveBitmapToMediaStore(bitmap: Bitmap, fileName: String): Boolean {
        return try {
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/MiniPaint")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                contentValues
            )

            uri?.let {
                contentResolver.openOutputStream(it)?.use { outputStream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(it, contentValues, null, null)
                }

                true
            } ?: false

        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Guarda el bitmap usando almacenamiento tradicional (Android 9 o menor)
     * Requiere permiso WRITE_EXTERNAL_STORAGE
     */
    private fun saveBitmapLegacy(bitmap: Bitmap, fileName: String): Boolean {
        return try {
            val picturesDir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES
            )
            val appDir = File(picturesDir, "MiniPaint")

            if (!appDir.exists()) {
                appDir.mkdirs()
            }

            val file = File(appDir, fileName)
            val outputStream: OutputStream = FileOutputStream(file)

            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
            outputStream.flush()
            outputStream.close()

            // Notificar a la galería sobre el nuevo archivo
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DATA, file.absolutePath)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            }
            contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)

            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Muestra un mensaje al usuario usando Snackbar
     */
    private fun showMessage(message: String, isError: Boolean) {
        val snackbar = Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
        if (isError) {
            snackbar.setBackgroundTint(ContextCompat.getColor(this, android.R.color.holo_red_dark))
        } else {
            snackbar.setBackgroundTint(ContextCompat.getColor(this, android.R.color.holo_green_dark))
        }
        snackbar.show()
    }
}