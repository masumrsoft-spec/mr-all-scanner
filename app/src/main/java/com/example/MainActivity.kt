package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.drive.findActivity
import com.example.security.configureAppCheck
import com.example.ui.CaptureSessionMode
import com.example.ui.ScannerViewModel
import com.example.ui.screens.AnnotationEditorScreen
import com.example.ui.screens.CameraScannerScreen
import com.example.ui.screens.CropAndFilterScreen
import com.example.ui.screens.DocumentViewerScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.QrScannerScreen
import com.example.ui.screens.SettingsAndDriveScreen
import com.example.ui.theme.MRScannerTheme

const val ROUTE_HOME = "home"
const val ROUTE_CAMERA = "camera"
const val ROUTE_CROP = "crop"
const val ROUTE_QR = "qr"
const val ROUTE_VIEWER = "viewer"
const val ROUTE_ANNOTATE = "annotate"
const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModel
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val viewModel: ScannerViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            MRScannerTheme(themeMode = settings.themeMode) {
                MRAllScannerApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun MRAllScannerApp(viewModel: ScannerViewModel) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val documents by viewModel.filteredDocuments.collectAsStateWithLifecycle()
    val trashedDocuments by viewModel.trashedDocuments.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFolderId by viewModel.selectedFolderId.collectAsStateWithLifecycle()
    val isTrashSelected by viewModel.isTrashSelected.collectAsStateWithLifecycle()
    val unlockedFolderIds by viewModel.unlockedFolderIds.collectAsStateWithLifecycle()
    val cropSession by viewModel.cropSession.collectAsStateWithLifecycle()
    val ocrState by viewModel.ocrState.collectAsStateWithLifecycle()
    val aiFixState by viewModel.aiFixState.collectAsStateWithLifecycle()
    val driveState by viewModel.driveState.collectAsStateWithLifecycle()
    val signatures by viewModel.signatures.collectAsStateWithLifecycle()
    val qrHistory by viewModel.qrHistory.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()

    var pendingGalleryTargetDocId by remember { mutableStateOf<Long?>(null) }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importGalleryUris(
                uris = uris,
                targetDocumentId = pendingGalleryTargetDocId,
                onReady = { navController.navigate(ROUTE_CROP) }
            )
        }
    }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onDriveConsentResult(context, result.resultCode, result.data)
    }

    LaunchedEffect(driveState.pendingConsent) {
        val pending = driveState.pendingConsent ?: return@LaunchedEffect
        driveConsentLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    LaunchedEffect(driveState.statusBanner, driveState.errorMessage) {
        val banner = driveState.errorMessage ?: driveState.statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(banner)
        viewModel.consumeDriveMessages()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME
        ) {
            composable(ROUTE_HOME) {
                HomeDashboardScreen(
                    documents = documents,
                    trashedDocuments = trashedDocuments,
                    folders = folders,
                    selectedFolderId = selectedFolderId,
                    isTrashSelected = isTrashSelected,
                    unlockedFolderIds = unlockedFolderIds,
                    searchQuery = searchQuery,
                    isGridView = settings.isGridView,
                    hasFolderPin = settings.hasFolderPin,
                    connectedEmail = settings.connectedGoogleEmail,
                    driveState = driveState,
                    onSearchChange = viewModel::setSearchQuery,
                    onSelectFolder = viewModel::selectFolder,
                    onSelectTrash = viewModel::selectTrash,
                    onUnlockFolder = viewModel::unlockFolder,
                    onLockFolderSession = viewModel::lockFolderSession,
                    onVerifyPin = viewModel::verifyPin,
                    onSetNewPin = { pin -> viewModel.setFolderPin(pin) },
                    onCreateFolder = viewModel::createFolder,
                    onToggleFolderLock = viewModel::toggleFolderLock,
                    onDeleteFolder = viewModel::deleteFolder,
                    onToggleGridView = viewModel::toggleGridView,
                    onOpenScanCamera = {
                        navController.navigate("$ROUTE_CAMERA?mode=${CaptureSessionMode.DOCUMENT.name}&docId=-1")
                    },
                    onOpenIdCardScan = {
                        navController.navigate("$ROUTE_CAMERA?mode=${CaptureSessionMode.ID_CARD_FRONT.name}&docId=-1")
                    },
                    onOpenQrScanner = { navController.navigate(ROUTE_QR) },
                    onOpenGalleryImport = {
                        pendingGalleryTargetDocId = null
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onOpenDocument = { docId -> navController.navigate("$ROUTE_VIEWER/$docId") },
                    onRenameDocument = viewModel::renameDocument,
                    onMoveDocument = viewModel::moveDocumentToFolder,
                    onUpdateTags = viewModel::updateDocumentTags,
                    onShareDocumentPdf = { docId ->
                        viewModel.exportAndSharePdf(context, docId, settings.defaultPageSize)
                    },
                    onBackupSingleDocument = { docId ->
                        viewModel.backupSingleDocumentToDrive(context, docId)
                    },
                    onDeleteDocument = viewModel::deleteDocument,
                    onRestoreDocument = viewModel::restoreDocument,
                    onDeleteDocumentForever = viewModel::deleteDocumentForever,
                    onEmptyTrash = viewModel::emptyTrash,
                    onBackupAllDrive = { viewModel.backupAllToDrive(context) },
                    onConnectGoogle = { viewModel.connectGoogleAccount(context) },
                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                )
            }

            composable(
                route = "$ROUTE_CAMERA?mode={mode}&docId={docId}",
                arguments = listOf(
                    navArgument("mode") { type = NavType.StringType; defaultValue = CaptureSessionMode.DOCUMENT.name },
                    navArgument("docId") { type = NavType.LongType; defaultValue = -1L }
                )
            ) { backStackEntry ->
                val modeName = backStackEntry.arguments?.getString("mode") ?: CaptureSessionMode.DOCUMENT.name
                val mode = runCatching { CaptureSessionMode.valueOf(modeName) }
                    .getOrDefault(CaptureSessionMode.DOCUMENT)
                val targetDocId = backStackEntry.arguments?.getLong("docId")?.takeIf { it > 0L }

                CameraScannerScreen(
                    initialMode = mode,
                    createOutputFile = { viewModel.repository.createWorkingImageFile("cam") },
                    onCapturedBatchComplete = { files, isIdCard ->
                        val isBack = mode == CaptureSessionMode.ID_CARD_BACK &&
                            cropSession.idFrontProcessedPath != null
                        viewModel.startCameraCaptureSession(
                            capturedFiles = files,
                            targetDocumentId = targetDocId,
                            isIdCardFlow = isIdCard || isBack,
                            preserveIdFront = isBack
                        )
                        navController.navigate(ROUTE_CROP)
                    },
                    onGalleryImagesPicked = { uris ->
                        viewModel.importGalleryUris(uris, targetDocId) {
                            navController.navigate(ROUTE_CROP)
                        }
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(ROUTE_CROP) {
                CropAndFilterScreen(
                    session = cropSession,
                    onSelectPageIndex = viewModel::setActiveDraftIndex,
                    onUpdateCorners = viewModel::updateActiveDraftCorners,
                    onAutoDetectCorners = viewModel::reDetectActiveDraftCorners,
                    onUpdateFilter = viewModel::updateActiveDraftFilter,
                    onSave = {
                        viewModel.commitCropAndSave(
                            hostContext = context,
                            onDocumentSaved = { docId ->
                                navController.navigate("$ROUTE_VIEWER/$docId") {
                                    popUpTo(ROUTE_HOME)
                                }
                            },
                            onNeedIdBackCapture = {
                                navController.navigate("$ROUTE_CAMERA?mode=${CaptureSessionMode.ID_CARD_BACK.name}&docId=-1") {
                                    popUpTo(ROUTE_CROP) { inclusive = true }
                                }
                            }
                        )
                    },
                    onCancel = { navController.popBackStack() }
                )
            }

            composable(ROUTE_QR) {
                QrScannerScreen(
                    history = qrHistory,
                    onRecordScan = viewModel::recordQrScan,
                    onClearHistory = viewModel::clearQrHistory,
                    onToast = viewModel::showToast,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "$ROUTE_VIEWER/{docId}",
                arguments = listOf(navArgument("docId") { type = NavType.LongType })
            ) { backStackEntry ->
                val docId = backStackEntry.arguments?.getLong("docId") ?: 0L
                val document by viewModel.observeDocument(docId).collectAsStateWithLifecycle(initialValue = null)
                val pages by viewModel.observePages(docId).collectAsStateWithLifecycle(initialValue = emptyList())

                DocumentViewerScreen(
                    document = document,
                    pages = pages,
                    defaultPageSize = settings.defaultPageSize,
                    ocrState = ocrState,
                    aiFixState = aiFixState,
                    isDriveSyncing = driveState.isSyncing,
                    onRenameDocument = { newName -> viewModel.renameDocument(docId, newName) },
                    onAddPageCamera = {
                        navController.navigate("$ROUTE_CAMERA?mode=${CaptureSessionMode.DOCUMENT.name}&docId=$docId")
                    },
                    onAddPageGallery = {
                        pendingGalleryTargetDocId = docId
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onReCropPage = { page ->
                        viewModel.startReEditPage(page)
                        navController.navigate(ROUTE_CROP)
                    },
                    onAnnotatePage = { page ->
                        navController.navigate("$ROUTE_ANNOTATE/${page.documentId}/${page.id}")
                    },
                    onExtractOcr = viewModel::runOcrForPage,
                    onSaveOcrText = viewModel::updateOcrText,
                    onClearOcrState = viewModel::clearOcrState,
                    onRunAiFix = viewModel::runAiMagicFix,
                    onApproveAiFix = viewModel::approveAiMagicFix,
                    onClearAiFix = viewModel::clearAiFixState,
                    onMovePage = { from, to -> viewModel.movePage(docId, pages, from, to) },
                    onDeletePage = viewModel::deletePage,
                    onExportSharePdf = { size -> viewModel.exportAndSharePdf(context, docId, size) },
                    onExportShareJpgs = { viewModel.exportAndShareJpgs(context, docId) },
                    onPrintPdf = { size ->
                        context.findActivity()?.let { act ->
                            viewModel.printDocument(act, docId, size)
                        }
                    },
                    onBackupToDrive = { viewModel.backupSingleDocumentToDrive(context, docId) },
                    onToast = viewModel::showToast,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = "$ROUTE_ANNOTATE/{docId}/{pageId}",
                arguments = listOf(
                    navArgument("docId") { type = NavType.LongType },
                    navArgument("pageId") { type = NavType.LongType }
                )
            ) { backStackEntry ->
                val docId = backStackEntry.arguments?.getLong("docId") ?: 0L
                val pageId = backStackEntry.arguments?.getLong("pageId") ?: 0L
                val pages by viewModel.observePages(docId).collectAsStateWithLifecycle(initialValue = emptyList())
                val targetPage = pages.find { it.id == pageId }

                if (targetPage != null) {
                    AnnotationEditorScreen(
                        page = targetPage,
                        savedSignatures = signatures,
                        onSaveSignature = viewModel::saveSignature,
                        onDeleteSignature = viewModel::deleteSignature,
                        onSaveAnnotations = { annotations ->
                            viewModel.saveAnnotations(pageId, docId, annotations)
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            composable(ROUTE_SETTINGS) {
                SettingsAndDriveScreen(
                    settings = settings,
                    folders = folders,
                    driveState = driveState,
                    onConnectGoogle = { viewModel.connectGoogleAccount(context) },
                    onDisconnectGoogle = viewModel::disconnectGoogleAccount,
                    onBackupAllToDrive = { viewModel.backupAllToDrive(context) },
                    onFetchDriveBackups = { viewModel.fetchDriveBackups(context) },
                    onRestoreBackupFile = { file -> viewModel.restoreBackupFromDrive(context, file) },
                    onToggleAutoBackup = viewModel::setAutoBackupDrive,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetDefaultPageSize = viewModel::setDefaultPageSize,
                    onSetPin = viewModel::setFolderPin,
                    onToggleFolderLock = viewModel::toggleFolderLock,
                    onDeleteFolder = viewModel::deleteFolder,
                    onBack = { navController.popBackStack() }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp, start = 16.dp, end = 16.dp)
        )
    }
}
