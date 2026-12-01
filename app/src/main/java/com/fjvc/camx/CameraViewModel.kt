package com.fjvc.camx

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.location.Location
import android.location.LocationManager
import android.media.ExifInterface
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat // Importação adicionada
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executor

// --- DEFINIÇÕES DE DADOS ---
enum class FlashMode { OFF, ON, TORCH }
enum class GpsStatus { IDLE, SEARCHING, FOUND }

data class ProofResult(
    val hash: String,
    val imageUri: Uri,
    val timestamp: Long,
    val gps: String,
    val timeSource: String,
    val filePath: String
)

data class CameraUiState(
    val permissionsGranted: Boolean = false,
    val isProcessing: Boolean = false,
    val flashMode: FlashMode = FlashMode.OFF,
    val isLocationServiceEnabled: Boolean = false,
    val gpsStatus: GpsStatus = GpsStatus.IDLE,
    val gpsCoordinates: String = "A aguardar permissões...",
    val licensePlate: String = "",
    val capturedProofs: List<ProofResult> = emptyList(),
    val currentProofBeingProcessed: ProofResult? = null,
    val cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
)

// --- VIEW MODEL ---
class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState = _uiState.asStateFlow()

    private val fusedLocationClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(application)
    private val sessionManager = SessionManager(application)

    init {
        loadSession()
        checkLocationServicesEnabled()
    }
    
    // --- LÓGICA DE SESSÃO ---

    private fun loadSession() {
        viewModelScope.launch {
            val savedSession = sessionManager.loadSession()
            if (savedSession != null && savedSession.licensePlate.isNotBlank()) {
                val context = getApplication<Application>().applicationContext
                val authority = "${context.packageName}.provider"
                
                val proofs = savedSession.proofs.mapNotNull { serializableProof ->
                    try {
                        val file = File(serializableProof.filePath)
                        if (file.exists()) {
                            ProofResult(
                                hash = serializableProof.hash,
                                timestamp = serializableProof.timestamp,
                                gps = serializableProof.gps,
                                timeSource = serializableProof.timeSource,
                                filePath = serializableProof.filePath,
                                imageUri = FileProvider.getUriForFile(context, authority, file)
                            )
                        } else { null }
                    } catch (e: Exception) {
                        Log.e("CameraViewModel", "Falha ao carregar URI: ${serializableProof.filePath}", e)
                        null
                    }
                }
                _uiState.update {
                    it.copy(licensePlate = savedSession.licensePlate, capturedProofs = proofs)
                }
            }
        }
    }
    
    private fun saveCurrentSession() {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            if (state.licensePlate.isNotBlank()) {
                val serializableProofs = state.capturedProofs.map { proof ->
                    SerializableProofResult(
                        hash = proof.hash,
                        timestamp = proof.timestamp,
                        gps = proof.gps,
                        timeSource = proof.timeSource,
                        filePath = proof.filePath
                    )
                }
                sessionManager.saveSession(SessionData(state.licensePlate, serializableProofs))
            }
        }
    }

    fun clearSession() {
        viewModelScope.launch {
            _uiState.value.capturedProofs.forEach { proof ->
                try {
                    val file = File(proof.filePath)
                    if (file.exists()) { file.delete() }
                } catch (e: Exception) {
                    Log.e("CameraViewModel", "Erro ao apagar ficheiro: ${e.message}")
                }
            }
            sessionManager.clearSession()
        }
        _uiState.update {
            it.copy(
                licensePlate = "",
                capturedProofs = emptyList(),
                currentProofBeingProcessed = null,
                gpsStatus = GpsStatus.IDLE,
                gpsCoordinates = "A aguardar permissões...",
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            )
        }
        checkLocationServicesEnabled()
    }

    // --- MANIPULAÇÃO DE DADOS DA UI ---

    fun updateLicensePlate(plate: String) {
        _uiState.update { it.copy(licensePlate = plate) }
        saveCurrentSession()
    }

    private fun addProof(proof: ProofResult) {
        _uiState.update { it.copy(capturedProofs = it.capturedProofs + proof, currentProofBeingProcessed = proof) }
        saveCurrentSession()
    }

    fun removeProof(proof: ProofResult) {
        _uiState.update { it.copy(capturedProofs = it.capturedProofs.filter { item -> item != proof }) }
        try {
            val file = File(proof.filePath)
            if (file.exists()) { file.delete() }
        } catch (e: Exception) {
            Log.e("CameraViewModel", "Erro ao apagar ficheiro: ${e.message}")
        }
        saveCurrentSession()
    }

    fun onAnimationFinished() {
        _uiState.update { it.copy(currentProofBeingProcessed = null) }
    }

    // --- CONTROLOS DA CÂMARA E HARDWARE ---

    fun onFlipCameraClick() {
        _uiState.update {
            val newSelector = if (it.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            it.copy(cameraSelector = newSelector)
        }
    }

    fun onFlashModeClick() {
        _uiState.update { 
            val newMode = when (it.flashMode) {
                FlashMode.OFF -> FlashMode.ON
                FlashMode.ON -> FlashMode.TORCH
                FlashMode.TORCH -> FlashMode.OFF
            }
            it.copy(flashMode = newMode)
        }
    }

    fun checkLocationServicesEnabled() {
        val context = getApplication<Application>().applicationContext
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val isEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) || locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        _uiState.update { it.copy(isLocationServiceEnabled = isEnabled) }
        if (!isEnabled && _uiState.value.permissionsGranted) {
            _uiState.update { it.copy(gpsStatus = GpsStatus.IDLE, gpsCoordinates = "Serviço de Localização desativado.") }
        } else if (_uiState.value.permissionsGranted && isEnabled) {
            _uiState.update { it.copy(gpsCoordinates = "A aguardar GPS...") }
        }
    }

    fun getLocationSettingsIntent(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    fun onPermissionsResult(cameraGranted: Boolean, locationGranted: Boolean) {
        if (cameraGranted && locationGranted) {
            _uiState.update { it.copy(permissionsGranted = true) }
            checkLocationServicesEnabled()
        } else {
            _uiState.update { it.copy(permissionsGranted = false, gpsCoordinates = "Permissões necessárias.") }
        }
    }

    // --- FLUXO PRINCIPAL DE CAPTURA E PARTILHA ---

    fun onCertifyButtonClick(imageCapture: ImageCapture) {
        if (_uiState.value.capturedProofs.size >= 10) {
            Toast.makeText(getApplication(), "Limite de 10 fotos atingido.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!_uiState.value.isLocationServiceEnabled) {
            Toast.makeText(getApplication(), "Por favor, ative o serviço de localização.", Toast.LENGTH_LONG).show()
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, currentProofBeingProcessed = null, gpsStatus = GpsStatus.SEARCHING, gpsCoordinates = "🟡 A procurar GPS...") }
            
            val certifiedTime = TimeManager.getCertifiedTime()
            
            getLocation { lat, long ->
                val gpsString = "$lat, $long"
                _uiState.update { it.copy(gpsStatus = GpsStatus.FOUND, gpsCoordinates = "🟢 $gpsString") }
                captureAndProcessImage(imageCapture, lat, long, certifiedTime)
            }
        }
    }

    fun onShareButtonClick() {
        val context = getApplication<Application>().applicationContext
        val proofs = _uiState.value.capturedProofs
        if (proofs.isEmpty()) { 
            Toast.makeText(context, "Não há fotos para partilhar.", Toast.LENGTH_SHORT).show()
            return
        }

        val imageUris = ArrayList(proofs.map { it.imageUri })
        val shareTextBuilder = StringBuilder("RELATÓRIO DE VISTORIA - MATRÍCULA: ${_uiState.value.licensePlate}\n--------------------------------------------------\n\n")
        proofs.forEachIndexed { index, proof ->
            val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(proof.timestamp))
            shareTextBuilder.append("PROVA #${index + 1}\n  HASH SHA-256: ${proof.hash}\n  DATA/HORA: $date\n  GPS: ${proof.gps}\n  FONTE DO TEMPO: ${proof.timeSource}\n--------------------------------------------------\n\n")
        }
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, imageUris)
            putExtra(Intent.EXTRA_TEXT, shareTextBuilder.toString().trim())
            putExtra(Intent.EXTRA_SUBJECT, "Vistoria CamX - Matrícula: ${_uiState.value.licensePlate}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(shareIntent)
        } catch (e: Exception) {
            Log.e("CameraViewModel", "Falha ao iniciar a atividade de partilha múltipla", e)
        }
    }

    // --- FUNÇÕES PRIVADAS AUXILIARES ---

    @SuppressLint("MissingPermission")
    private fun getLocation(onLocationFound: (Double, Double) -> Unit) {
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location: Location? ->
                if (location != null) onLocationFound(location.latitude, location.longitude)
                else handleCaptureError("Não foi possível obter a localização GPS.")
            }
            .addOnFailureListener { handleCaptureError("Erro ao aceder ao GPS: ${it.message}") }
    }

    private fun captureAndProcessImage(imageCapture: ImageCapture, lat: Double, long: Double, time: CertifiedTime) {
        imageCapture.flashMode = when (_uiState.value.flashMode) {
            FlashMode.ON -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
        val context = getApplication<Application>().applicationContext
        val photoFile = File(context.cacheDir, "forensic_proof_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
        imageCapture.takePicture(outputOptions, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val gpsString = "$lat,$long"
                        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).format(Date(time.timestamp))
                        val watermarkText = "Matrícula: ${_uiState.value.licensePlate}\nGPS: $gpsString | $date\nFonte do Tempo: ${time.source}"
                        addWatermark(photoFile, watermarkText)
                        val imageBytes = photoFile.readBytes()
                        val hash = generateProofHash(imageBytes, gpsString, time.timestamp, time.source)
                        val watermarkTextWithHash = "HASH: ${hash.take(12)}...\n$watermarkText"
                        addWatermark(photoFile, watermarkTextWithHash)
                        val authority = "${context.packageName}.provider"
                        val imageUri = FileProvider.getUriForFile(context, authority, photoFile)
                        val result = ProofResult(hash, imageUri, time.timestamp, gpsString, time.source, photoFile.absolutePath)
                        withContext(Dispatchers.Main) {
                            addProof(result)
                            _uiState.update { it.copy(isProcessing = false) }
                        }
                    } catch (e: Exception) {
                        handleCaptureError("Erro ao processar imagem: ${e.message}")
                    }
                }
            }
            override fun onError(exc: ImageCaptureException) {
                handleCaptureError("Erro ao tirar foto: ${exc.message}")
            }
        })
    }

    private fun generateProofHash(imageBytes: ByteArray, gpsData: String, timestamp: Long, timeSource: String): String {
        val dataToHash = imageBytes + gpsData.toByteArray() + timestamp.toString().toByteArray() + timeSource.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(dataToHash).joinToString("") { "%02x".format(it) }
    }

    private fun handleCaptureError(message: String) {
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
            _uiState.update { it.copy(isProcessing = false, gpsStatus = GpsStatus.IDLE, gpsCoordinates = "Falha na captura.") }
        }
    }

    private fun addWatermark(file: File, text: String) {
        val options = BitmapFactory.Options().apply { inMutable = true }
        var bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
        // A CameraX grava a orientação no EXIF; o BitmapFactory ignora-a e o compress descarta-a, por isso rodam-se os píxeis.
        val rotation = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rotation != 0f) {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation) }, true)
            bitmap.recycle()
            bitmap = if (rotated.isMutable) rotated else rotated.copy(Bitmap.Config.ARGB_8888, true)
        }
        val canvas = Canvas(bitmap)
        // Tamanho do texto proporcional à foto (36 px fixos ficavam ilegíveis numa foto de 12 MP).
        val textSizePx = minOf(bitmap.width, bitmap.height) * 0.028f
        val scale = textSizePx / 36f
        val paint = Paint().apply { color = Color.WHITE; textSize = textSizePx; isAntiAlias = true; textAlign = Paint.Align.LEFT; setShadowLayer(5f * scale, 2f * scale, 2f * scale, Color.BLACK) }
        val backgroundPaint = Paint().apply { color = Color.argb(128, 0, 0, 0) }
        val padding = 20f * scale
        var yPos = (bitmap.height - padding)
        val lines = text.split("\n").reversed()
        for (line in lines) {
            val textBounds = Rect()
            paint.getTextBounds(line, 0, line.length, textBounds)
            val backgroundRect = RectF(0f, yPos - textBounds.height() - padding, bitmap.width.toFloat(), yPos + (padding/2))
            canvas.drawRect(backgroundRect, backgroundPaint)
            canvas.drawText(line, padding, yPos, paint)
            yPos -= textBounds.height() + (padding / 2)
        }
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out) }
    }
}