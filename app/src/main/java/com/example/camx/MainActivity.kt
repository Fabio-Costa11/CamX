package com.example.camx

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.example.camx.ui.theme.CamXTheme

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

// --- NAVEGAÇÃO E TODAS AS TELAS ESTÃO AQUI ---

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val cameraViewModel: CameraViewModel = viewModel()

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onStartInspection = { licensePlate ->
                    cameraViewModel.updateLicensePlate(licensePlate)
                    navController.navigate("camera")
                }
            )
        }
        composable("camera") {
            CameraScreen(
                viewModel = cameraViewModel,
                onReviewClick = { navController.navigate("review") },
                onBack = {
                    cameraViewModel.clearSession()
                    navController.popBackStack()
                }
            )
        }
        composable("review") {
            ReviewScreen(
                viewModel = cameraViewModel,
                onSendReport = {
                    cameraViewModel.onShareButtonClick()
                    cameraViewModel.clearSession()
                    navController.popBackStack("home", inclusive = false)
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}

// --- 1. HOME SCREEN ---
@Composable
fun HomeScreen(onStartInspection: (String) -> Unit) {
    var licensePlate by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = Icons.Default.NoPhotography, contentDescription = "App Logo", modifier = Modifier.size(120.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(16.dp))
        Text("Vistoria Forense", style = MaterialTheme.typography.headlineLarge)
        Spacer(modifier = Modifier.height(32.dp))
        OutlinedTextField(value = licensePlate, onValueChange = { licensePlate = it.uppercase() }, label = { Text("Matrícula do Veículo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = { onStartInspection(licensePlate) }, enabled = licensePlate.isNotBlank(), modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("Iniciar Vistoria", fontSize = 16.sp)
        }
    }
}

// --- 2. CAMERA SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(viewModel: CameraViewModel, onReviewClick: () -> Unit, onBack: () -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showThumbnail by remember { mutableStateOf(false) }
    val imageCapture = remember { ImageCapture.Builder().build() }
    var camera by remember { mutableStateOf<Camera?>(null) }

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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(uiState.licensePlate, fontWeight = FontWeight.Bold, color = Color.Yellow)
                        Text(uiState.gpsCoordinates, fontSize = 12.sp)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Voltar") } },
                actions = {
                    IconButton(onClick = { viewModel.onFlashModeClick() }) {
                        val flashIcon = when (uiState.flashMode) {
                            FlashMode.OFF -> R.drawable.ic_flash_off
                            FlashMode.ON -> R.drawable.ic_flash_on
                            FlashMode.TORCH -> R.drawable.ic_highlight
                        }
                        Icon(painterResource(id = flashIcon), contentDescription = "Flash")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.7f), titleContentColor = Color.White, navigationIconContentColor = Color.White, actionIconContentColor = Color.White)
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = Color.Black.copy(alpha = 0.7f), contentColor = Color.White) {
                IconButton(onClick = { viewModel.onFlipCameraClick() }) { Icon(Icons.Default.Cameraswitch, contentDescription = "Alternar Câmara") }
                Spacer(modifier = Modifier.weight(1f))
                val captureEnabled = !uiState.isProcessing && uiState.capturedProofs.size < 10
                FloatingActionButton(onClick = { if (captureEnabled) viewModel.onCertifyButtonClick(imageCapture) }, containerColor = if (captureEnabled) MaterialTheme.colorScheme.primary else Color.Gray) {
                    if (uiState.isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White)
                    } else {
                        Icon(Icons.Default.PhotoCamera, contentDescription = "Capturar")
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                BadgedBox(badge = { if (uiState.capturedProofs.isNotEmpty()) { Badge { Text("${uiState.capturedProofs.size}") } } }) {
                    IconButton(onClick = onReviewClick) { Icon(Icons.Default.PhotoLibrary, contentDescription = "Revisão") }
                }
            }
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            CameraPreview(
                context = LocalContext.current,
                imageCapture = imageCapture,
                cameraSelector = uiState.cameraSelector,
                camera = camera,
                onCameraBound = { newCamera -> camera = newCamera }
            )
            AnimatedVisibility(visible = showThumbnail, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
                Box(modifier = Modifier.size(120.dp).border(2.dp, Color.White, CircleShape)) {
                    uiState.currentProofBeingProcessed?.let { proof ->
                        AsyncImage(model = proof.filePath, contentDescription = "Thumbnail da Última Captura", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(CircleShape))
                    }
                }
            }
        }
    }
}

// --- 3. REVIEW SCREEN ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(viewModel: CameraViewModel, onSendReport: () -> Unit, onBack: () -> Unit) {
    // ... (Código do ReviewScreen permanece inalterado)
}

// --- CÂMARA PREVIEW HELPER (COM GESTOS) ---
@Composable
fun CameraPreview(
    context: Context,
    imageCapture: ImageCapture,
    cameraSelector: CameraSelector,
    camera: Camera?,
    onCameraBound: (Camera?) -> Unit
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
                camera.cameraControl.setZoomRatio(
                    (currentZoomRatio * delta).coerceIn(
                        camera.cameraInfo.zoomState.value?.minZoomRatio ?: 1f,
                        camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
                    )
                )
                return true
            }
        })

        val tapGestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val meteringPointFactory = previewView.meteringPointFactory
                val meteringPoint = meteringPointFactory.createPoint(e.x, e.y)
                val action = FocusMeteringAction.Builder(meteringPoint, FocusMeteringAction.FLAG_AF).build()
                camera.cameraControl.startFocusAndMetering(action)
                return true
            }
        })

        previewView.setOnTouchListener { _, event ->
            var didConsume = scaleGestureDetector.onTouchEvent(event)
            if (!didConsume) {
                didConsume = tapGestureDetector.onTouchEvent(event)
            }
            didConsume
        }
    }
    
    LaunchedEffect(cameraSelector) {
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
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}