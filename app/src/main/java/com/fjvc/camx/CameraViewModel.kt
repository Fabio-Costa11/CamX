package com.fjvc.camx

import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipData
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
import androidx.annotation.StringRes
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
    val gpsCoordinates: String = "",
    val sessionLoaded: Boolean = false, // A sessão guardada já foi lida (ou não existe).
    val licensePlate: String = "",
    val capturedProofs: List<ProofResult> = emptyList(),
    val currentProofBeingProcessed: ProofResult? = null,
    val cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
)

// --- VIEW MODEL ---
class CameraViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val SHARE_DIR = "partilha"
        const val MAX_PROOFS = 10
    }

    private fun str(@StringRes id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private val _uiState = MutableStateFlow(CameraUiState(gpsCoordinates = application.getString(R.string.gps_waiting_permissions)))
    val uiState = _uiState.asStateFlow()

    private val fusedLocationClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(application)
    private val sessionManager = SessionManager(application)
    private val timeManager = TimeManager(ApacheNtpClient())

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
            _uiState.update { it.copy(sessionLoaded = true) }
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
            deleteProofFiles(_uiState.value.capturedProofs)
            sessionManager.clearSession()
        }
        _uiState.update {
            it.copy(
                licensePlate = "",
                capturedProofs = emptyList(),
                currentProofBeingProcessed = null,
                gpsStatus = GpsStatus.IDLE,
                gpsCoordinates = str(R.string.gps_waiting_permissions),
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            )
        }
        checkLocationServicesEnabled()
    }

    private fun deleteProofFiles(proofs: List<ProofResult>) {
        proofs.forEach { proof ->
            try {
                val file = File(proof.filePath)
                if (file.exists()) { file.delete() }
            } catch (e: Exception) {
                Log.e("CameraViewModel", "Erro ao apagar ficheiro: ${e.message}")
            }
        }
    }

    // --- MANIPULAÇÃO DE DADOS DA UI ---

    /**
     * Começa uma vistoria para [plate]. As provas de uma vistoria anterior são apagadas: a matrícula está
     * gravada nas fotos, por isso nunca passam para outra. O ecrã inicial pergunta antes de chamar isto.
     */
    fun startNewInspection(plate: String) {
        deleteProofFiles(_uiState.value.capturedProofs)
        _uiState.update { it.copy(licensePlate = plate.trim(), capturedProofs = emptyList(), currentProofBeingProcessed = null) }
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
            _uiState.update { it.copy(gpsStatus = GpsStatus.IDLE, gpsCoordinates = str(R.string.gps_service_disabled)) }
        } else if (_uiState.value.permissionsGranted && isEnabled) {
            _uiState.update { it.copy(gpsCoordinates = str(R.string.gps_waiting)) }
        }
    }

    fun getLocationSettingsIntent(): Intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    fun onPermissionsResult(cameraGranted: Boolean, locationGranted: Boolean) {
        if (cameraGranted && locationGranted) {
            _uiState.update { it.copy(permissionsGranted = true) }
            checkLocationServicesEnabled()
        } else {
            _uiState.update { it.copy(permissionsGranted = false, gpsCoordinates = str(R.string.gps_permissions_needed)) }
        }
    }

    // --- FLUXO PRINCIPAL DE CAPTURA E PARTILHA ---

    fun onCertifyButtonClick(imageCapture: ImageCapture) {
        if (_uiState.value.capturedProofs.size >= MAX_PROOFS) {
            Toast.makeText(getApplication(), str(R.string.toast_photo_limit, MAX_PROOFS), Toast.LENGTH_SHORT).show()
            return
        }
        if (!_uiState.value.isLocationServiceEnabled) {
            Toast.makeText(getApplication(), str(R.string.toast_enable_location), Toast.LENGTH_LONG).show()
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, currentProofBeingProcessed = null, gpsStatus = GpsStatus.SEARCHING, gpsCoordinates = str(R.string.gps_searching)) }

            val certifiedTime = timeManager.getCertifiedTime()

            getLocation { lat, long ->
                val gpsString = "$lat, $long"
                _uiState.update { it.copy(gpsStatus = GpsStatus.FOUND, gpsCoordinates = str(R.string.gps_found, gpsString)) }
                captureAndProcessImage(imageCapture, lat, long, certifiedTime)
            }
        }
    }

    /**
     * Partilha o relatório e termina a vistoria.
     *
     * A app de destino só lê as imagens depois de a sessão ser limpa, por isso as fotos são movidas
     * (renomeadas, sem cópia) para cache/partilha antes de limpar a sessão. Essa pasta é esvaziada na
     * partilha seguinte.
     */
    fun shareReportAndFinish() {
        val context = getApplication<Application>().applicationContext
        val proofs = _uiState.value.capturedProofs
        if (proofs.isEmpty()) {
            Toast.makeText(context, str(R.string.toast_nothing_to_share), Toast.LENGTH_SHORT).show()
            clearSession()
            return
        }

        val authority = "${context.packageName}.provider"
        val shareDir = File(context.cacheDir, SHARE_DIR)
        shareDir.listFiles()?.forEach { it.delete() }
        shareDir.mkdirs()
        val imageUris = ArrayList<Uri>()
        proofs.forEach { proof ->
            val source = File(proof.filePath)
            val shared = File(shareDir, source.name)
            if (!source.renameTo(shared)) source.copyTo(shared, overwrite = true)
            imageUris += FileProvider.getUriForFile(context, authority, shared)
        }

        val separator = "--------------------------------------------------\n\n"
        val shareTextBuilder = StringBuilder(str(R.string.report_header, _uiState.value.licensePlate)).append("\n").append(separator)
        proofs.forEachIndexed { index, proof ->
            val date = WatermarkText.formatDate(proof.timestamp)
            shareTextBuilder.append(str(R.string.report_proof, index + 1, File(proof.filePath).name, proof.hash, date, proof.gps, proof.timeSource))
                .append("\n").append(separator)
        }
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, imageUris)
            putExtra(Intent.EXTRA_TEXT, shareTextBuilder.toString().trim())
            putExtra(Intent.EXTRA_SUBJECT, str(R.string.share_subject, _uiState.value.licensePlate))
            // O ClipData leva a permissão de leitura de todas as imagens através do seletor.
            clipData = ClipData.newRawUri("Provas", imageUris.first()).apply {
                imageUris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, str(R.string.share_chooser_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(chooser)
        } catch (e: Exception) {
            Log.e("CameraViewModel", "Falha ao iniciar a partilha", e)
        }
        clearSession()
    }

    // --- FUNÇÕES PRIVADAS AUXILIARES ---

    @SuppressLint("MissingPermission")
    private fun getLocation(onLocationFound: (Double, Double) -> Unit) {
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { location: Location? ->
                if (location != null) onLocationFound(location.latitude, location.longitude)
                else handleCaptureError(str(R.string.error_no_location))
            }
            .addOnFailureListener { handleCaptureError(str(R.string.error_gps, it.message.orEmpty())) }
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
                        val gpsString = WatermarkText.formatGps(lat, long)
                        val watermarkText = WatermarkText.build(_uiState.value.licensePlate, gpsString, time.timestamp, time.source)
                        addWatermark(photoFile, watermarkText)
                        // SHA-256 do JPEG final (já com a marca de água): pode ser confirmado sobre o ficheiro partilhado.
                        val hash = sha256Hex(photoFile)
                        val authority = "${context.packageName}.provider"
                        val imageUri = FileProvider.getUriForFile(context, authority, photoFile)
                        val result = ProofResult(hash, imageUri, time.timestamp, gpsString, time.source, photoFile.absolutePath)
                        withContext(Dispatchers.Main) {
                            addProof(result)
                            _uiState.update { it.copy(isProcessing = false) }
                        }
                    } catch (e: Exception) {
                        handleCaptureError(str(R.string.error_process_image, e.message.orEmpty()))
                    }
                }
            }
            override fun onError(exc: ImageCaptureException) {
                handleCaptureError(str(R.string.error_take_photo, exc.message.orEmpty()))
            }
        })
    }

    private fun handleCaptureError(message: String) {
        viewModelScope.launch(Dispatchers.Main) {
            Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()
            _uiState.update { it.copy(isProcessing = false, gpsStatus = GpsStatus.IDLE, gpsCoordinates = str(R.string.gps_capture_failed)) }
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