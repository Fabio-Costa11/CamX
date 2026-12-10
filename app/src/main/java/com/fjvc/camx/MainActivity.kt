package com.fjvc.camx

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.fjvc.camx.ui.theme.CamXTheme
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CamXTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

// --- NAVEGAÇÃO ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val cameraViewModel: CameraViewModel = viewModel()
    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            val uiState by cameraViewModel.uiState.collectAsStateWithLifecycle()
            HomeScreen(
                sessionLoaded = uiState.sessionLoaded,
                savedPlate = uiState.licensePlate,
                savedProofCount = uiState.capturedProofs.size,
                missingProofs = uiState.missingProofs,
                onContinue = { navController.navigate("camera") },
                onStartNew = { licensePlate -> cameraViewModel.startNewInspection(licensePlate); navController.navigate("camera") },
                onDiscard = { cameraViewModel.finishInspection() },
            )
        }
        // Voltar da câmara mantém a vistoria: o ecrã inicial oferece continuá-la ou descartá-la.
        composable("camera") { CameraScreen(viewModel = cameraViewModel, onReviewClick = { navController.navigate("review") }, onBack = { navController.popBackStack() }) }
        // Enviar não termina a vistoria: o utilizador volta à revisão e termina-a quando o relatório chegou.
        composable("review") {
            val uiState by cameraViewModel.uiState.collectAsStateWithLifecycle()
            ReviewScreen(
                licensePlate = uiState.licensePlate,
                proofs = uiState.capturedProofs,
                lastSharedAt = uiState.lastSharedAt,
                onShare = { cameraViewModel.shareReport() },
                onDeleteProof = { cameraViewModel.removeProof(it) },
                onFinish = { cameraViewModel.finishInspection(); navController.popBackStack("home", inclusive = false) },
                onBack = { navController.popBackStack() },
            )
        }
    }
}

// --- TELAS ---

@Composable
private fun proofCountText(count: Int): String =
    if (count == 0) stringResource(R.string.proof_count_zero) else pluralStringResource(R.plurals.proof_count, count, count)

/**
 * Ecrã inicial. Se houver uma vistoria guardada, oferece continuá-la ou descartá-la. Uma matrícula
 * diferente da guardada só começa depois de confirmar que as provas anteriores são apagadas.
 */
@Composable
fun HomeScreen(
    sessionLoaded: Boolean,
    savedPlate: String,
    savedProofCount: Int,
    missingProofs: Int = 0,
    onContinue: () -> Unit,
    onStartNew: (String) -> Unit,
    onDiscard: () -> Unit,
) {
    var licensePlate by remember { mutableStateOf("") }
    var confirmReplace by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val hasSaved = savedPlate.isNotBlank()
    val savedProofsText = proofCountText(savedProofCount)
    Column(
        // imePadding: com o ecrã de ponta a ponta, o teclado tapava o botão "Iniciar Vistoria".
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = Icons.Default.NoPhotography, contentDescription = stringResource(R.string.cd_app_logo), modifier = Modifier.size(120.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.home_title), style = MaterialTheme.typography.headlineLarge)
        Spacer(modifier = Modifier.height(32.dp))
        if (hasSaved) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.home_saved_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.home_saved_summary, savedPlate, savedProofsText), style = MaterialTheme.typography.bodyMedium)
                    if (missingProofs > 0) {
                        Text(
                            pluralStringResource(R.plurals.home_missing_proofs, missingProofs, missingProofs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        Text(stringResource(R.string.home_continue, savedPlate), fontSize = 16.sp)
                    }
                    TextButton(onClick = { confirmDiscard = true }, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.home_discard))
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text(stringResource(R.string.home_or_new), style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(8.dp))
        }
        val canStart = sessionLoaded && licensePlate.isNotBlank()
        val start: () -> Unit = {
            when (decideStart(licensePlate, savedPlate, savedProofCount)) {
                StartAction.CONTINUE_SAVED -> onContinue()
                StartAction.CONFIRM_REPLACE -> confirmReplace = true
                StartAction.START_NEW -> onStartNew(licensePlate.trim())
            }
        }
        // Com o cartão da vistoria guardada, o teclado tapa o botão: a tecla de ação do teclado inicia também.
        OutlinedTextField(
            value = licensePlate,
            onValueChange = { licensePlate = it.uppercase() },
            label = { Text(stringResource(R.string.home_plate_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (canStart) { keyboard?.hide(); start() } }),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = start,
            enabled = canStart,
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Text(stringResource(R.string.home_start), fontSize = 16.sp)
        }
    }

    if (confirmReplace) {
        val newPlate = licensePlate.trim()
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.replace_title)) },
            text = { Text(stringResource(R.string.replace_text, savedPlate, savedProofsText, newPlate)) },
            confirmButton = {
                TextButton(onClick = { confirmReplace = false; onStartNew(newPlate) }) { Text(stringResource(R.string.replace_confirm, newPlate)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title, savedPlate)) },
            text = { Text(if (savedProofCount == 0) stringResource(R.string.discard_text_empty) else stringResource(R.string.discard_text, savedProofsText)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text(stringResource(R.string.discard_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(viewModel: CameraViewModel, onReviewClick: () -> Unit, onBack: () -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val imageCapture = remember { ImageCapture.Builder().build() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var showThumbnail by remember { mutableStateOf(false) }
    var tapCoordinates by remember { mutableStateOf(Offset.Zero) }
    var showFocusIndicator by remember { mutableStateOf(false) }

    // Pede câmara e localização ao entrar; a pré-visualização só é montada com a câmara autorizada.
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val cameraGranted = result[Manifest.permission.CAMERA] == true
        val locationGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onPermissionsResult(cameraGranted, locationGranted)
    }
    LaunchedEffect(Unit) {
        fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        if (granted(Manifest.permission.CAMERA) && granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            viewModel.onPermissionsResult(cameraGranted = true, locationGranted = true)
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    val cameraPermissionGranted = uiState.permissionsGranted || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    LaunchedEffect(uiState.currentProofBeingProcessed) {
        if (uiState.currentProofBeingProcessed != null) {
            showThumbnail = true
            kotlinx.coroutines.delay(1500L)
            showThumbnail = false
            viewModel.onAnimationFinished()
        }
    }
    LaunchedEffect(uiState.flashMode, camera) {
        camera?.cameraControl?.enableTorch(uiState.flashMode == FlashMode.TORCH)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(uiState.licensePlate, fontWeight = FontWeight.Bold, color = Color.Yellow)
                            Text(uiState.gpsCoordinates, fontSize = 12.sp)
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) } },
                    actions = {
                        IconButton(onClick = { viewModel.onFlashModeClick() }) {
                            val flashIcon = when (uiState.flashMode) {
                                FlashMode.OFF -> R.drawable.ic_flash_off
                                FlashMode.ON -> R.drawable.ic_flash_on
                                FlashMode.TORCH -> R.drawable.ic_highlight
                            }
                            Icon(painterResource(id = flashIcon), stringResource(R.string.cd_flash))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.5f), titleContentColor = Color.White, navigationIconContentColor = Color.White, actionIconContentColor = Color.White)
                )
            },
            bottomBar = {
                BottomAppBar(
                    containerColor = Color.Black.copy(alpha = 0.5f),
                    contentColor = Color.White
                ) {
                    IconButton(onClick = { viewModel.onFlipCameraClick() }) { Icon(Icons.Default.Cameraswitch, stringResource(R.string.cd_switch_camera)) }
                    Spacer(modifier = Modifier.weight(1f))
                    val captureEnabled = !uiState.isProcessing && uiState.capturedProofs.size < CameraViewModel.MAX_PROOFS
                    FloatingActionButton(
                        onClick = { if (captureEnabled) viewModel.onCertifyButtonClick(imageCapture) },
                        containerColor = if (captureEnabled) MaterialTheme.colorScheme.primary else Color.Gray,
                    ) {
                        if (uiState.isProcessing) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White)
                        } else {
                            Icon(Icons.Default.PhotoCamera, stringResource(R.string.cd_capture))
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    BadgedBox(badge = { if (uiState.capturedProofs.isNotEmpty()) Badge { Text("${uiState.capturedProofs.size}") } }) {
                        IconButton(onClick = onReviewClick) { Icon(Icons.Default.PhotoLibrary, stringResource(R.string.cd_review)) }
                    }
                }
            }
        ) { paddingValues ->
            // A pré-visualização fica no conteúdo do Scaffold (por baixo das barras): o Surface do
            // Scaffold intercetava os toques e o foco e o zoom nunca chegavam à PreviewView.
            Box(modifier = Modifier.fillMaxSize()) {
                if (cameraPermissionGranted) {
                    CameraPreview(
                        context = context,
                        imageCapture = imageCapture,
                        cameraSelector = uiState.cameraSelector,
                        camera = camera,
                        onCameraBound = { newCamera -> camera = newCamera },
                        onTapToFocus = { coordinates ->
                            tapCoordinates = coordinates
                            showFocusIndicator = true
                        }
                    )
                }

                FocusIndicator(
                    position = tapCoordinates,
                    isVisible = showFocusIndicator,
                    onAnimationFinished = { showFocusIndicator = false }
                )

                AnimatedVisibility(
                    visible = showThumbnail,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize().padding(paddingValues)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                         Box(modifier = Modifier.size(120.dp).border(2.dp, Color.White, CircleShape)) {
                            uiState.currentProofBeingProcessed?.let { proof ->
                                AsyncImage(model = proof.filePath, contentDescription = stringResource(R.string.cd_thumbnail), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Revisão das provas. Enviar abre a partilha e mantém a vistoria; "Terminar" apaga-a depois de
 * confirmar. Eliminar uma prova também pede confirmação.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    licensePlate: String,
    proofs: List<ProofResult>,
    lastSharedAt: Long?,
    onShare: () -> Unit,
    onDeleteProof: (ProofResult) -> Unit,
    onFinish: () -> Unit,
    onBack: () -> Unit,
) {
    var proofToDelete by remember { mutableStateOf<Pair<Int, ProofResult>?>(null) }
    var confirmFinish by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title, licensePlate)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back)) } }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (lastSharedAt != null) {
                        val time = remember(lastSharedAt) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(lastSharedAt)) }
                        Text(
                            stringResource(R.string.review_last_shared, time),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { confirmFinish = true }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.review_finish))
                        }
                        Button(
                            onClick = onShare,
                            enabled = proofs.isNotEmpty(),
                            modifier = Modifier.weight(2f),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1ED760), contentColor = Color.Black)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.cd_send))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.review_send), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        if (proofs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.review_empty), textAlign = TextAlign.Center)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 120.dp),
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(proofs) { index, proof ->
                    Box(modifier = Modifier.aspectRatio(1f)) {
                        AsyncImage(model = proof.filePath, contentDescription = stringResource(R.string.cd_proof), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)))
                        IconButton(onClick = { proofToDelete = index to proof }, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape)) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_delete), tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    proofToDelete?.let { (index, proof) ->
        AlertDialog(
            onDismissRequest = { proofToDelete = null },
            title = { Text(stringResource(R.string.delete_proof_title, index + 1)) },
            text = { Text(stringResource(R.string.delete_proof_text)) },
            confirmButton = {
                TextButton(onClick = { proofToDelete = null; onDeleteProof(proof) }) { Text(stringResource(R.string.delete_proof_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { proofToDelete = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    if (confirmFinish) {
        val count = proofCountText(proofs.size)
        val text = when {
            proofs.isEmpty() -> stringResource(R.string.discard_text_empty)
            lastSharedAt != null -> stringResource(R.string.finish_text_shared, count)
            else -> stringResource(R.string.finish_text_not_shared, count)
        }
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text(stringResource(R.string.finish_title, licensePlate)) },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { confirmFinish = false; onFinish() }) { Text(stringResource(R.string.finish_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmFinish = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
fun FocusIndicator(position: Offset, isVisible: Boolean, onAnimationFinished: () -> Unit) {
    val density = LocalDensity.current
    val sizeDp = 80.dp
    
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(animationSpec = tween(200)),
        exit = fadeOut(animationSpec = tween(500)),
        modifier = Modifier.offset {
            with(density) {
                IntOffset(
                    (position.x - sizeDp.toPx() / 2).toInt(),
                    (position.y - sizeDp.toPx() / 2).toInt()
                )
            }
        }
    ) {
        Box(modifier = Modifier.size(sizeDp).border(2.dp, Color.White, CircleShape))
    }
    LaunchedEffect(isVisible) {
        if (isVisible) {
            delay(700L)
            onAnimationFinished()
        }
    }
}

@Composable
fun CameraPreview(
    context: Context,
    imageCapture: ImageCapture,
    cameraSelector: CameraSelector,
    camera: Camera?,
    onCameraBound: (Camera?) -> Unit,
    onTapToFocus: (Offset) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraProviderFuture = remember { ProcessCameraProvider.getInstance(context) }
    val previewView = remember { PreviewView(context) }

    LaunchedEffect(camera, previewView) {
        if (camera == null) return@LaunchedEffect

        val scaleGestureDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val currentZoomRatio = camera.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                val delta = detector.scaleFactor
                camera.cameraControl.setZoomRatio((currentZoomRatio * delta).coerceIn(camera.cameraInfo.zoomState.value?.minZoomRatio ?: 1f, camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f))
                return true
            }
        })

        val tapGestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                onTapToFocus(Offset(e.x, e.y))
                val meteringPointFactory = previewView.meteringPointFactory
                val meteringPoint = meteringPointFactory.createPoint(e.x, e.y)
                val action = FocusMeteringAction.Builder(meteringPoint, FocusMeteringAction.FLAG_AF).build()
                camera.cameraControl.startFocusAndMetering(action)
                return true
            }
        })

        // ScaleGestureDetector.onTouchEvent devolve sempre true: os dois detetores recebem todos os eventos.
        previewView.setOnTouchListener { view, event ->
            scaleGestureDetector.onTouchEvent(event)
            if (!scaleGestureDetector.isInProgress) tapGestureDetector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
            true
        }
    }
    
    LaunchedEffect(cameraSelector) {
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            try {
                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageCapture)
                onCameraBound(boundCamera)
            } catch (exc: Exception) {
                Log.e("CameraPreview", "Falha ao ligar a câmara", exc)
                onCameraBound(null)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}