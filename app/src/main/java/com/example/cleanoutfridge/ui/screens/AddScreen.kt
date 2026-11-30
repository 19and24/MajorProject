package com.example.cleanoutfridge.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.cleanoutfridge.BuildConfig
import com.example.cleanoutfridge.data.remote.ApiException
import com.example.cleanoutfridge.data.remote.NetworkUnavailableException
import com.example.cleanoutfridge.data.remote.dto.IngredientDto
import com.example.cleanoutfridge.data.remote.dto.VisionScanItemDto
import com.example.cleanoutfridge.data.repository.IngredientRepository
import com.example.cleanoutfridge.data.repository.VisionRepository
import com.example.cleanoutfridge.model.FoodItem
import com.example.cleanoutfridge.model.addDays
import com.example.cleanoutfridge.model.categoryById
import com.example.cleanoutfridge.model.emojiForCategory
import com.example.cleanoutfridge.model.fmtDate
import com.example.cleanoutfridge.model.isValidIsoDate
import com.example.cleanoutfridge.model.normalizeCategoryForForm
import com.example.cleanoutfridge.model.normalizeIsoDate
import com.example.cleanoutfridge.model.today
import com.example.cleanoutfridge.ui.components.CategoryGrid
import com.example.cleanoutfridge.ui.components.DateField
import com.example.cleanoutfridge.ui.components.EmojiPickerDialog
import com.example.cleanoutfridge.ui.components.EmojiPickerSquareButton
import com.example.cleanoutfridge.ui.components.IngredientSuggestionSection
import com.example.cleanoutfridge.ui.components.QuantityUnitFields
import com.example.cleanoutfridge.ui.theme.AppFonts
import com.example.cleanoutfridge.ui.theme.FoodColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

private enum class ScanPhase { IDLE, ANALYZING, RESULTS }

private data class DetectedItem(
    val id: String,
    val name: String,
    val category: String,
    val emoji: String,
    val confidence: Int,
    val expiryDate: String,
    val selected: Boolean,
    val editOpen: Boolean,
    val quantityText: String = "1",
    val unit: String = "개",
    val ingredientId: Int = 0,
    val linkedIngredientName: String? = null,
)

private fun VisionScanItemDto.toDetectedItem(index: Int): DetectedItem {
    val cat = normalizeCategoryForForm(category)
    val resolvedCategory = cat?.id ?: "기타"
    val safeExpiryDays = if (expiryDays <= 0 && confidence < 85) {
        cat?.defaultDays ?: 7
    } else {
        expiryDays
    }
    return DetectedItem(
        id = "det-$index",
        name = name,
        category = resolvedCategory,
        emoji = emoji.ifBlank { cat?.emoji ?: emojiForCategory(resolvedCategory) },
        confidence = confidence,
        expiryDate = addDays(safeExpiryDays),
        selected = true,
        editOpen = false,
    )
}

/** Reads EXIF orientation, fixes portrait rotation, and compresses to a high-clarity JPEG (max 2048px). */
private fun readImageBytes(context: Context, uri: Uri): ByteArray {
    val orientation = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("이미지를 열 수 없어요.")
    val original = input.use { BitmapFactory.decodeStream(it) }
        ?: throw IllegalStateException("이미지를 읽을 수 없어요.")

    val maxSide = 2048
    val scale = (maxSide.toFloat() / maxOf(original.width, original.height)).coerceAtMost(1f)
    val matrix = Matrix()
    if (scale < 1f) {
        matrix.postScale(scale, scale)
    }
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
    }

    val bitmap = if (!matrix.isIdentity) {
        Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
    } else {
        original
    }

    return try {
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    } finally {
        if (bitmap !== original) {
            original.recycle()
        }
    }
}

private fun createCameraOutputUri(context: Context): Uri {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File(dir, "scan-${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
}

@Composable
fun AddScreen(
    onAdd: (FoodItem) -> Unit,
    onDone: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visionRepository = remember { VisionRepository() }
    val ingredientRepository = remember { IngredientRepository() }

    var phase by remember { mutableStateOf(ScanPhase.IDLE) }
    val detected = remember { mutableStateListOf<DetectedItem>() }
    var bulkSuccess by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var manualSuccess by remember { mutableStateOf(false) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var showSourcePicker by remember { mutableStateOf(false) }

    var formName by remember { mutableStateOf("") }
    var formCategory by remember { mutableStateOf("유제품") }
    var formEmoji by remember { mutableStateOf("🥛") }
    var formEmojiCustomized by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var formQuantity by remember { mutableStateOf("1") }
    var formUnit by remember { mutableStateOf("개") }
    var formExpiry by remember { mutableStateOf(addDays(7)) }
    var selectedIngredient by remember { mutableStateOf<IngredientDto?>(null) }
    var ingredientSuggestions by remember { mutableStateOf<List<IngredientDto>>(emptyList()) }

    LaunchedEffect(formName, selectedIngredient) {
        val trimmed = formName.trim()
        if (trimmed.isEmpty() || selectedIngredient?.name == trimmed) {
            ingredientSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        ingredientSuggestions = runCatching {
            ingredientRepository.getIngredients(keyword = trimmed, size = 6).items
        }.getOrDefault(emptyList())
    }

    fun runScan(uri: Uri) {
        phase = ScanPhase.ANALYZING
        scanError = null
        scope.launch {
            try {
                val bytes = readImageBytes(context, uri)
                val items = visionRepository.scanPhoto(bytes)
                detected.clear()
                detected.addAll(items.mapIndexed { i, dto -> dto.toDetectedItem(i) })
                if (detected.isEmpty()) {
                    scanError = "사진에서 식재료를 찾지 못했어요. 다시 찍어보시겠어요?"
                    phase = ScanPhase.IDLE
                } else {
                    phase = ScanPhase.RESULTS
                }
            } catch (e: Exception) {
                scanError = e.toScanErrorMessage()
                phase = ScanPhase.IDLE
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) runScan(uri) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success -> pendingCameraUri?.let { if (success) runScan(it) } }

    fun openCamera() {
        try {
            val uri = createCameraOutputUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            scanError = "이 기기에서 카메라 앱을 열 수 없어요."
        } catch (_: SecurityException) {
            scanError = "카메라 권한이 필요해요. 권한을 허용한 뒤 다시 시도해주세요."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            openCamera()
        } else {
            scanError = "카메라 권한이 필요해요. 권한을 허용한 뒤 다시 시도해주세요."
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            openCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun launchGallery() {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    LaunchedEffect(phase) { onFullScreenChange(phase != ScanPhase.IDLE) }

    LaunchedEffect(bulkSuccess) {
        if (bulkSuccess) {
            delay(1200)
            bulkSuccess = false
            phase = ScanPhase.IDLE
            detected.clear()
            onDone()
        }
    }

    LaunchedEffect(manualSuccess) {
        if (manualSuccess) {
            delay(1000)
            manualSuccess = false
            formName = ""
            formCategory = "유제품"
            formEmoji = "🥛"
            formEmojiCustomized = false
            formQuantity = "1"
            formUnit = "개"
            formExpiry = addDays(7)
            selectedIngredient = null
            ingredientSuggestions = emptyList()
            onDone()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (phase) {
            ScanPhase.ANALYZING -> AnalyzingPhase()
            ScanPhase.RESULTS -> ResultsPhase(
                detected = detected,
                bulkSuccess = bulkSuccess,
                onClose = { phase = ScanPhase.IDLE; detected.clear() },
                onToggleSelectAll = {
                    val all = detected.all { it.selected }
                    for (i in detected.indices) detected[i] = detected[i].copy(selected = !all)
                },
                onToggleSelect = { id ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) detected[idx] = detected[idx].copy(selected = !detected[idx].selected)
                },
                onToggleEdit = { id ->
                    for (i in detected.indices) {
                        detected[i] = detected[i].copy(editOpen = detected[i].id == id && !detected[i].editOpen)
                    }
                },
                onUpdateDate = { id, date ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) detected[idx] = detected[idx].copy(expiryDate = date)
                },
                onUpdateCategory = { id, catId ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        val cat = categoryById(catId)
                        detected[idx] = detected[idx].copy(
                            category = catId,
                            emoji = cat?.emoji ?: emojiForCategory(catId),
                            expiryDate = addDays(cat?.defaultDays ?: 7),
                        )
                    }
                },
                onUpdateQuantity = { id, qty ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) detected[idx] = detected[idx].copy(quantityText = qty)
                },
                onUpdateUnit = { id, unit ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) detected[idx] = detected[idx].copy(unit = unit)
                },
                onUpdateName = { id, name ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        val current = detected[idx]
                        val keepLink = current.linkedIngredientName == name.trim()
                        detected[idx] = current.copy(
                            name = name,
                            ingredientId = if (keepLink) current.ingredientId else 0,
                            linkedIngredientName = if (keepLink) current.linkedIngredientName else null,
                        )
                    }
                },
                onSelectDetectedIngredient = { id, dto ->
                    val idx = detected.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        val current = detected[idx]
                        val matchedCat = normalizeCategoryForForm(dto?.category)
                        detected[idx] = current.copy(
                            name = dto?.name ?: current.name,
                            category = matchedCat?.id ?: current.category,
                            emoji = matchedCat?.emoji ?: dto?.emoji?.takeIf { it.isNotBlank() } ?: current.emoji,
                            expiryDate = if (matchedCat != null) addDays(matchedCat.defaultDays) else current.expiryDate,
                            ingredientId = dto?.id ?: 0,
                            linkedIngredientName = dto?.name,
                        )
                    }
                },
                ingredientRepository = ingredientRepository,
                onDeleteDetected = { id -> detected.removeAll { it.id == id } },
                onAddManual = {
                    val cat = categoryById("기타")
                    detected.add(
                        DetectedItem(
                            id = "manual-${UUID.randomUUID()}",
                            name = "",
                            category = "기타",
                            emoji = cat?.emoji ?: "🍱",
                            confidence = -1,
                            expiryDate = addDays(cat?.defaultDays ?: 7),
                            selected = true,
                            editOpen = true,
                        ),
                    )
                },
                onRescan = { detected.clear(); phase = ScanPhase.IDLE; showSourcePicker = true },
                onConfirmAll = {
                    detected.filter { it.selected && it.name.isNotBlank() }.forEach {
                        val qty = it.quantityText.trim().toDoubleOrNull()?.takeIf { q -> q > 0.0 } ?: 1.0
                        onAdd(
                            FoodItem(
                                id = UUID.randomUUID().toString(),
                                ingredientId = it.ingredientId,
                                name = it.name,
                                category = it.category,
                                expiryDate = normalizeIsoDate(it.expiryDate) ?: addDays(7),
                                emoji = it.emoji,
                                addedDate = today(),
                                quantity = qty,
                                unit = it.unit.trim().ifBlank { "개" },
                            ),
                        )
                    }
                    bulkSuccess = true
                },
            )
            ScanPhase.IDLE -> IdlePhase(
                formName = formName,
                onNameChange = {
                    formName = it
                    if (selectedIngredient?.name != it.trim()) {
                        selectedIngredient = null
                    }
                },
                selectedIngredient = selectedIngredient,
                ingredientSuggestions = ingredientSuggestions,
                onSelectSuggestion = { dto ->
                    selectedIngredient = dto
                    if (dto != null) {
                        formName = dto.name
                        val matchedCat = normalizeCategoryForForm(dto.category)
                        if (matchedCat != null) {
                            formCategory = matchedCat.id
                            if (!formEmojiCustomized) {
                                formEmoji = matchedCat.emoji
                            }
                            formExpiry = addDays(matchedCat.defaultDays)
                        } else if (!formEmojiCustomized) {
                            formEmoji = dto.emoji?.takeIf { it.isNotBlank() } ?: emojiForCategory(dto.category)
                        }
                    }
                },
                formCategory = formCategory,
                formEmoji = formEmoji,
                onEmojiClick = { showEmojiPicker = true },
                formQuantity = formQuantity,
                formUnit = formUnit,
                formExpiry = formExpiry,
                onCategorySelect = { id ->
                    val cat = categoryById(id)
                    formCategory = id
                    if (!formEmojiCustomized) {
                        formEmoji = cat?.emoji ?: emojiForCategory(id)
                    }
                    formExpiry = addDays(cat?.defaultDays ?: 7)
                },
                onQuantityChange = { formQuantity = it },
                onUnitChange = { formUnit = it },
                onExpiryChange = { formExpiry = it },
                manualSuccess = manualSuccess,
                onSubmit = {
                    val normalizedExpiry = normalizeIsoDate(formExpiry) ?: return@IdlePhase
                    val qty = formQuantity.trim().toDoubleOrNull()?.takeIf { it > 0.0 } ?: return@IdlePhase
                    val unit = formUnit.trim().ifBlank { return@IdlePhase }
                    if (formName.isNotBlank()) {
                        onAdd(
                            FoodItem(
                                id = UUID.randomUUID().toString(),
                                ingredientId = selectedIngredient?.id ?: 0,
                                name = formName,
                                category = formCategory,
                                expiryDate = normalizedExpiry,
                                emoji = formEmoji,
                                addedDate = today(),
                                quantity = qty,
                                unit = unit,
                            ),
                        )
                        manualSuccess = true
                    }
                },
                onCameraClick = { showSourcePicker = true },
                scanError = scanError,
                onDismissScanError = { scanError = null },
            )
        }

        if (showSourcePicker) {
            PhotoSourceSheet(
                onDismiss = { showSourcePicker = false },
                onTakePhoto = { showSourcePicker = false; launchCamera() },
                onPickFromGallery = { showSourcePicker = false; launchGallery() },
            )
        }

        if (showEmojiPicker) {
            EmojiPickerDialog(
                currentEmoji = formEmoji,
                defaultEmoji = emojiForCategory(formCategory),
                onSelect = { chosen ->
                    formEmoji = chosen
                    formEmojiCustomized = true
                    showEmojiPicker = false
                },
                onResetDefault = {
                    formEmoji = emojiForCategory(formCategory)
                    formEmojiCustomized = false
                    showEmojiPicker = false
                },
                onDismiss = { showEmojiPicker = false },
            )
        }
    }
}

@Composable
private fun PhotoSourceSheet(onDismiss: () -> Unit, onTakePhoto: () -> Unit, onPickFromGallery: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(FoodColors.card)
                .clickable(enabled = false) {}
                .padding(20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "사진으로 식재료 인식",
                fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 18.sp, color = FoodColors.foreground,
            )
            Text(
                "한 장에 여러 식재료가 보이면 모두 인식해서 유통기한까지 채워드려요",
                fontFamily = AppFonts.dmSans, fontSize = 12.sp, color = FoodColors.mutedForeground,
            )
            Spacer(Modifier.height(4.dp))
            PhotoSourceOption(
                icon = Icons.Filled.PhotoCamera,
                label = "사진 찍기",
                onClick = onTakePhoto,
            )
            PhotoSourceOption(
                icon = Icons.Filled.Image,
                label = "갤러리에서 선택",
                onClick = onPickFromGallery,
            )
        }
    }
}

@Composable
private fun PhotoSourceOption(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(FoodColors.muted)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(FoodColors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Text(label, fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = FoodColors.foreground)
    }
}

@Composable
private fun AnalyzingPhase() {
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1309)), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(FoodColors.primary.copy(alpha = 0.15f))
                    .border(2.dp, FoodColors.primary.copy(alpha = 0.3f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.size(80.dp).clip(CircleShape).background(FoodColors.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("AI 분석 중", fontFamily = AppFonts.fraunces, fontWeight = FontWeight(900), fontSize = 24.sp, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(
                    "사진 속 식재료와 유통기한을 찾고 있어요...",
                    fontFamily = AppFonts.mono, fontSize = 14.sp, color = Color(0xFFA8D48A),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ResultsPhase(
    detected: List<DetectedItem>,
    bulkSuccess: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleEdit: (String) -> Unit,
    onUpdateDate: (String, String) -> Unit,
    onUpdateCategory: (String, String) -> Unit,
    onUpdateQuantity: (String, String) -> Unit,
    onUpdateUnit: (String, String) -> Unit,
    onUpdateName: (String, String) -> Unit,
    onSelectDetectedIngredient: (String, IngredientDto?) -> Unit,
    ingredientRepository: IngredientRepository,
    onDeleteDetected: (String) -> Unit,
    onAddManual: () -> Unit,
    onRescan: () -> Unit,
    onConfirmAll: () -> Unit,
) {
    val selectedItems = detected.filter { it.selected && it.name.isNotBlank() }
    val selectedCount = selectedItems.size
    val allSelectedValid = selectedItems.all {
        isValidIsoDate(it.expiryDate) &&
            (it.quantityText.trim().toDoubleOrNull()?.let { q -> q > 0.0 } == true) &&
            it.unit.isNotBlank()
    }
    val allSelected = detected.isNotEmpty() && detected.all { it.selected }

    Column(modifier = Modifier.fillMaxSize().background(FoodColors.background)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(FoodColors.card)
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("${detected.size}개 식재료 인식됨", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 20.sp, color = FoodColors.foreground)
                    Text("AI가 자동으로 분석했어요", fontFamily = AppFonts.dmMono, fontSize = 12.sp, color = FoodColors.mutedForeground)
                }
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp).clip(CircleShape).background(FoodColors.muted)) {
                    Icon(Icons.Filled.Close, contentDescription = "닫기", tint = FoodColors.mutedForeground, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.clickable { onToggleSelectAll() }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    if (allSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null, tint = FoodColors.primary, modifier = Modifier.size(16.dp),
                )
                Text(
                    if (allSelected) "전체 해제" else "전체 선택",
                    fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.primary,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            items(detected, key = { it.id }) { item ->
                DetectedItemRow(
                    item = item,
                    ingredientRepository = ingredientRepository,
                    onToggleSelect = onToggleSelect,
                    onToggleEdit = onToggleEdit,
                    onUpdateDate = onUpdateDate,
                    onUpdateCategory = onUpdateCategory,
                    onUpdateQuantity = onUpdateQuantity,
                    onUpdateUnit = onUpdateUnit,
                    onUpdateName = onUpdateName,
                    onSelectIngredient = onSelectDetectedIngredient,
                    onDelete = onDeleteDetected,
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(FoodColors.primarySoft)
                        .border(2.dp, FoodColors.primary.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                        .clickable { onAddManual() }
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = FoodColors.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("재료 직접 추가하기", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.primary)
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(FoodColors.muted)
                        .border(2.dp, FoodColors.border, RoundedCornerShape(20.dp))
                        .clickable { onRescan() }
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = FoodColors.mutedForeground, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("다시 촬영하기", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = FoodColors.mutedForeground)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(FoodColors.card)
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 24.dp),
        ) {
            if (selectedCount > 0) {
                Text(
                    "${selectedCount}개 선택됨",
                    fontFamily = AppFonts.dmSans, fontSize = 12.sp, color = FoodColors.mutedForeground,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp),
                )
            }
            Button(
                onClick = onConfirmAll,
                enabled = selectedCount > 0 && allSelectedValid && !bulkSuccess,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (bulkSuccess) FoodColors.primaryDark else FoodColors.primary,
                    disabledContainerColor = FoodColors.primary.copy(alpha = 0.4f),
                ),
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) {
                if (bulkSuccess) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("냉장고에 추가됐어요!", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color.White)
                } else {
                    Icon(Icons.Filled.ShoppingBag, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("${selectedCount}개 냉장고에 추가하기", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun DetectedItemRow(
    item: DetectedItem,
    ingredientRepository: IngredientRepository,
    onToggleSelect: (String) -> Unit,
    onToggleEdit: (String) -> Unit,
    onUpdateDate: (String, String) -> Unit,
    onUpdateCategory: (String, String) -> Unit,
    onUpdateQuantity: (String, String) -> Unit,
    onUpdateUnit: (String, String) -> Unit,
    onUpdateName: (String, String) -> Unit,
    onSelectIngredient: (String, IngredientDto?) -> Unit,
    onDelete: (String) -> Unit,
) {
    var suggestions by remember { mutableStateOf<List<IngredientDto>>(emptyList()) }

    LaunchedEffect(item.editOpen, item.name, item.ingredientId) {
        val trimmed = item.name.trim()
        if (!item.editOpen || trimmed.isEmpty() || item.ingredientId > 0) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = runCatching {
            ingredientRepository.getIngredients(keyword = trimmed, size = 6).items
        }.getOrDefault(emptyList())
    }
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FoodColors.card)
            .border(2.dp, if (item.selected) FoodColors.primary else FoodColors.border, shape)
            .alpha(if (item.selected) 1f else 0.55f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleSelect(item.id) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (item.selected) FoodColors.primary else Color.Transparent)
                    .border(2.dp, if (item.selected) FoodColors.primary else FoodColors.mutedForeground, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (item.selected) Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
            Box(modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(FoodColors.muted), contentAlignment = Alignment.Center) {
                Text(item.emoji, fontSize = 22.sp)
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        item.name.ifBlank { "이름을 입력하세요" }, fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                        color = if (item.name.isBlank()) FoodColors.mutedForeground else FoodColors.foreground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.confidence >= 0) {
                        val confColor = when {
                            item.confidence >= 92 -> FoodColors.primaryDark
                            item.confidence >= 85 -> FoodColors.warn
                            else -> FoodColors.urgent
                        }
                        val confBg = when {
                            item.confidence >= 92 -> FoodColors.primarySoft
                            item.confidence >= 85 -> FoodColors.warnSoft
                            else -> FoodColors.urgentSoft
                        }
                        Box(modifier = Modifier.clip(CircleShape).background(confBg).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text("인식률 ${item.confidence}%", fontFamily = AppFonts.dmMono, fontSize = 9.sp, fontWeight = FontWeight.Black, color = confColor)
                        }
                    }
                }
                Text(
                    buildAnnotatedString {
                        append("${item.category} · ")
                        withStyle(SpanStyle(color = FoodColors.primary, fontWeight = FontWeight.SemiBold)) { append(fmtDate(item.expiryDate)) }
                        append(" 까지")
                    },
                    fontFamily = AppFonts.dmSans, fontSize = 12.sp, color = FoodColors.mutedForeground,
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(FoodColors.muted)
                    .clickable { onToggleEdit(item.id) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (item.editOpen) Icons.Filled.ExpandLess else Icons.Filled.Edit,
                    contentDescription = "편집", tint = FoodColors.mutedForeground, modifier = Modifier.size(15.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(FoodColors.expiredSoft)
                    .clickable { onDelete(item.id) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "삭제", tint = FoodColors.expired, modifier = Modifier.size(16.dp))
            }
        }

        if (item.editOpen) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("이름", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = FoodColors.mutedForeground)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = item.name,
                    onValueChange = { onUpdateName(item.id, it) },
                    placeholder = { Text("예: 계란, 우유, 닭가슴살...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FoodColors.primary,
                        unfocusedBorderColor = FoodColors.border,
                        focusedContainerColor = FoodColors.muted,
                        unfocusedContainerColor = FoodColors.muted,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                IngredientSuggestionSection(
                    linkedName = item.linkedIngredientName,
                    suggestions = suggestions,
                    onSelect = { dto -> onSelectIngredient(item.id, dto) },
                    onClearLink = { onSelectIngredient(item.id, null) },
                )
                Spacer(Modifier.height(16.dp))
                Text("카테고리", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = FoodColors.mutedForeground)
                Spacer(Modifier.height(8.dp))
                CategoryGrid(selectedId = item.category, onSelect = { onUpdateCategory(item.id, it) })
                Spacer(Modifier.height(16.dp))
                Text("수량 · 단위", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = FoodColors.mutedForeground)
                Spacer(Modifier.height(8.dp))
                QuantityUnitFields(
                    quantityText = item.quantityText,
                    unit = item.unit,
                    onQuantityChange = { onUpdateQuantity(item.id, it) },
                    onUnitChange = { onUpdateUnit(item.id, it) },
                )
                Spacer(Modifier.height(16.dp))
                Text("유통기한", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = FoodColors.mutedForeground)
                Spacer(Modifier.height(8.dp))
                DateField(value = item.expiryDate, onValueChange = { onUpdateDate(item.id, it) })
            }
        }
    }
}

@Composable
private fun IdlePhase(
    formName: String,
    onNameChange: (String) -> Unit,
    selectedIngredient: IngredientDto?,
    ingredientSuggestions: List<IngredientDto>,
    onSelectSuggestion: (IngredientDto?) -> Unit,
    formCategory: String,
    formEmoji: String,
    onEmojiClick: () -> Unit,
    formQuantity: String,
    formUnit: String,
    formExpiry: String,
    onCategorySelect: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onUnitChange: (String) -> Unit,
    onExpiryChange: (String) -> Unit,
    manualSuccess: Boolean,
    onSubmit: () -> Unit,
    onCameraClick: () -> Unit,
    scanError: String?,
    onDismissScanError: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 24.dp),
    ) {
        if (scanError != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(FoodColors.urgentSoft)
                        .clickable { onDismissScanError() }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = FoodColors.urgent, modifier = Modifier.size(16.dp))
                    Text(scanError, fontFamily = AppFonts.dmSans, fontSize = 12.sp, color = FoodColors.urgent, modifier = Modifier.weight(1f))
                }
            }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF16210F), Color(0xFF1B2913), Color(0xFF1A1608))))
                    .clickable { onCameraClick() },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(modifier = Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(FoodColors.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("일괄 등록", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 18.sp, color = Color.White)
                        Text("AI가 자동으로 유통기한을 추천해요", fontFamily = AppFonts.dmSans, fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
                    }
                    Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 18.dp)
                        .clip(CircleShape)
                        .background(FoodColors.primary.copy(alpha = 0.2f))
                        .border(1.dp, FoodColors.primary.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text("🤖", fontSize = 12.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "AI 식재료 인식 · 유통기한 자동 계산 · 일괄 등록",
                        fontFamily = AppFonts.dmMono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFA8D48A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = FoodColors.border)
                Text("직접 입력", fontFamily = AppFonts.dmMono, fontSize = 12.sp, color = FoodColors.mutedForeground)
                HorizontalDivider(modifier = Modifier.weight(1f), color = FoodColors.border)
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column {
                    Text("식품명", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EmojiPickerSquareButton(
                            emoji = formEmoji,
                            onClick = onEmojiClick,
                            containerColor = FoodColors.card,
                        )
                        OutlinedTextField(
                            value = formName,
                            onValueChange = onNameChange,
                            placeholder = { Text("예: 계란, 우유, 닭가슴살...") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = FoodColors.primary,
                                unfocusedBorderColor = FoodColors.border,
                                focusedContainerColor = FoodColors.card,
                                unfocusedContainerColor = FoodColors.card,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    IngredientSuggestionSection(
                        linkedName = selectedIngredient?.name,
                        suggestions = ingredientSuggestions,
                        onSelect = { onSelectSuggestion(it) },
                        onClearLink = { onSelectSuggestion(null) },
                    )
                }
                Column {
                    Row {
                        Text("카테고리", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FoodColors.foreground)
                        Spacer(Modifier.width(6.dp))
                        Text("유통기한 자동 계산", fontSize = 11.sp, color = FoodColors.mutedForeground)
                    }
                    Spacer(Modifier.height(8.dp))
                    CategoryGrid(selectedId = formCategory, onSelect = onCategorySelect)
                }
                Column {
                    Text("수량 · 단위", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(8.dp))
                    QuantityUnitFields(
                        quantityText = formQuantity,
                        unit = formUnit,
                        onQuantityChange = onQuantityChange,
                        onUnitChange = onUnitChange,
                        containerColor = FoodColors.card,
                    )
                }
                Column {
                    Text("유통기한", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FoodColors.foreground)
                    Spacer(Modifier.height(8.dp))
                    DateField(value = formExpiry, onValueChange = onExpiryChange, containerColor = FoodColors.card)
                }
                val isQuantityValid = formQuantity.trim().toDoubleOrNull()?.let { it > 0.0 } == true
                Button(
                    onClick = onSubmit,
                    enabled = formName.isNotBlank() && isQuantityValid && formUnit.isNotBlank() && isValidIsoDate(formExpiry) && !manualSuccess,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (manualSuccess) FoodColors.primaryDark else FoodColors.primary,
                        disabledContainerColor = FoodColors.primary.copy(alpha = 0.4f),
                    ),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    if (manualSuccess) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("추가됐어요!", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color.White)
                    } else {
                        Text("$formEmoji ${formName.ifBlank { "식자재" }} 추가하기", fontFamily = AppFonts.nunito, fontWeight = FontWeight.Black, fontSize = 16.sp, color = Color.White)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun Exception.toScanErrorMessage(): String = when (this) {
    is NetworkUnavailableException -> message ?: "네트워크 연결을 확인해주세요."
    is ApiException -> message
    is IllegalStateException -> message ?: "사진을 처리할 수 없어요."
    else -> "사진 분석 중 문제가 발생했어요. 다시 시도해주세요."
}
