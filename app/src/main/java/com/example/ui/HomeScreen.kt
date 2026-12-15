package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.TryOnHistoryEntity
import com.example.data.WardrobeItemEntity
import com.example.data.WardrobeCategoryMapper
import com.example.data.GarmentCategory
import com.example.engine.TryOnState
import com.example.engine.TryOnBackendLabels
import com.example.engine.calculateInSampleSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.ui.theme.Purple40
import com.example.ui.theme.Purple80

/**
 * HOME SCREEN - Production-Grade Market Standard UI
 *
 * Connected to TryOnViewModel via UDF pattern.
 * All state is passed in as parameters; no local business logic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    tryOnState: TryOnState,
    wardrobeItems: List<WardrobeItemEntity>,
    wardrobeCount: Int,
    historyCount: Int,
    recentHistory: List<TryOnHistoryEntity>,
    onConnectGpu: () -> Unit,
    onTryOn: (Bitmap, Bitmap, String, String, GarmentCategory, Boolean) -> Unit,
    onWardrobe: () -> Unit,
    onSaveGarmentToWardrobe: (String, String, String) -> Unit,
    onHistory: () -> Unit,
    onCategorySelected: (String) -> Unit,
    onResetTryOn: () -> Unit,
    onDeleteAllLocalData: () -> Unit
) {
    val scrollState = rememberScrollState()
    var selectedCategory by remember { mutableStateOf(uiState.selectedCategory) }
    var showTryOnDialog by remember { mutableStateOf(false) }
    var showResultDialog by remember { mutableStateOf(false) }
    var showWardrobePicker by remember { mutableStateOf(false) }
    var savedToWardrobe by rememberSaveable { mutableStateOf(false) }
    var selectedTryOnCategory by remember { mutableStateOf(GarmentCategory.DRESS) }
    var useHostedTryOn by rememberSaveable { mutableStateOf(true) }
    var hostedConsentGiven by remember { mutableStateOf(false) }
    var showDeleteDataDialog by rememberSaveable { mutableStateOf(false) }
    var showGarmentCategoryMenu by remember { mutableStateOf(false) }
    var selectedPersonImage by remember { mutableStateOf<Bitmap?>(null) }
    var selectedGarmentImage by remember { mutableStateOf<Bitmap?>(null) }
    var personImageError by remember { mutableStateOf<String?>(null) }
    var garmentImageError by remember { mutableStateOf<String?>(null) }
    var selectedPersonUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var selectedGarmentUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var selectingPersonImage by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (selectingPersonImage) {
                selectedPersonImage = null
                personImageError = null
                selectedPersonUri = uri
                hostedConsentGiven = false
            } else {
                selectedGarmentImage = null
                garmentImageError = null
                selectedGarmentUri = uri
                hostedConsentGiven = false
            }
        }
    }

    LaunchedEffect(selectedPersonUri) {
        val uri = selectedPersonUri ?: return@LaunchedEffect
        selectedPersonImage = withContext(Dispatchers.IO) {
            runCatching { decodeSampledBitmap(context, uri) }.getOrNull()
        }
        personImageError = if (selectedPersonImage == null) "Couldn’t read this person photo. Choose a JPG, PNG, or WebP image." else null
    }
    LaunchedEffect(selectedGarmentUri) {
        val uri = selectedGarmentUri ?: return@LaunchedEffect
        selectedGarmentImage = withContext(Dispatchers.IO) {
            runCatching { decodeSampledBitmap(context, uri) }.getOrNull()
        }
        garmentImageError = if (selectedGarmentImage == null) "Couldn’t read this garment photo. Choose a JPG, PNG, or WebP image." else null
    }

    LaunchedEffect(tryOnState) {
        if (tryOnState is TryOnState.Success) {
            savedToWardrobe = false
            showResultDialog = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Purple40,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Dress-Up AI",
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showDeleteDataDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete all local data")
                    }
                    IconButton(onClick = onConnectGpu) {
                        BadgedBox(
                            badge = {
                                Badge(containerColor = Color(0xFF4CAF50)) {
                                    Text("Free", fontSize = 8.sp)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Memory,
                                contentDescription = "GPU"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showTryOnDialog = true },
                icon = { Icon(Icons.Default.CameraAlt, null) },
                text = { Text("AI Try-On") },
                containerColor = Purple40,
                contentColor = Color.White
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .verticalScroll(scrollState)
                    .fillMaxSize()
            ) {
                uiState.errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
                }
                HeroBanner(onTryOn = { showTryOnDialog = true })

                CategoryChips(
                    selected = selectedCategory,
                    onSelect = {
                        selectedCategory = it
                        onCategorySelected(it)
                    }
                )

                FeaturedOutfitsSection()

                QuickActionsGrid(
                    wardrobeCount = wardrobeCount,
                    historyCount = historyCount,
                    onWardrobe = onWardrobe,
                    onHistory = onHistory,
                    onConnectGpu = onConnectGpu
                )

                RecentTryOnsSection(
                    history = recentHistory,
                    onViewAll = onHistory
                )

                HowItWorksSection()

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Pipeline progress overlay
            if (tryOnState !is TryOnState.Idle && tryOnState !is TryOnState.Success && tryOnState !is TryOnState.Error) {
                PipelineProgressOverlay(
                    state = tryOnState,
                    onCancel = onResetTryOn
                )
            }

            // Error snackbar
            if (tryOnState is TryOnState.Error) {
                val error = tryOnState as TryOnState.Error
                ErrorSnackbar(
                    message = error.message,
                    onDismiss = onResetTryOn,
                    onRetry = {
                        val person = selectedPersonImage
                        val garment = selectedGarmentImage
                        val personUri = selectedPersonUri
                        val garmentUri = selectedGarmentUri
                        if (person != null && garment != null && personUri != null && garmentUri != null) {
                            onTryOn(
                                person,
                                garment,
                                personUri.toString(),
                                garmentUri.toString(),
                                selectedTryOnCategory,
                                useHostedTryOn
                            )
                        } else {
                            onResetTryOn()
                        }
                    },
                    onUseLocalPreview = if (useHostedTryOn) {
                        {
                            val person = selectedPersonImage
                            val garment = selectedGarmentImage
                            val personUri = selectedPersonUri
                            val garmentUri = selectedGarmentUri
                            if (person != null && garment != null && personUri != null && garmentUri != null) {
                                useHostedTryOn = false
                                onTryOn(
                                    person,
                                    garment,
                                    personUri.toString(),
                                    garmentUri.toString(),
                                    selectedTryOnCategory,
                                    false
                                )
                            } else {
                                onResetTryOn()
                            }
                        }
                    } else null
                )
            }
        }
    }

    if (showDeleteDataDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDataDialog = false },
            title = { Text("Delete all local data?") },
            text = {
                Text(
                    "This removes saved try-on history and results, wardrobe entries, downloaded AI models, cached files, saved backend endpoints and photo access grants from this device. It cannot erase copies already sent to Google Colab, Kaggle, Hugging Face or another configured provider."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDataDialog = false
                    selectedPersonImage = null
                    selectedGarmentImage = null
                    selectedPersonUri = null
                    selectedGarmentUri = null
                    personImageError = null
                    garmentImageError = null
                    hostedConsentGiven = false
                    useHostedTryOn = false
                    showTryOnDialog = false
                    showResultDialog = false
                    onDeleteAllLocalData()
                }) { Text("Delete local data") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDataDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showTryOnDialog) {
        AlertDialog(
            onDismissRequest = { showTryOnDialog = false },
            title = { Text("Choose photos for your try-on") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ImageSelectionRow("Person photo", selectedPersonImage) {
                        selectingPersonImage = true
                        imagePicker.launch(arrayOf("image/*"))
                    }
                    ImageSelectionRow("Garment photo", selectedGarmentImage) {
                        selectingPersonImage = false
                        imagePicker.launch(arrayOf("image/*"))
                    }
                    OutlinedButton(
                        onClick = { showWardrobePicker = true },
                        enabled = wardrobeItems.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Checkroom, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose from My Wardrobe (${wardrobeItems.size})")
                    }
                    if (wardrobeItems.isEmpty()) {
                        Text(
                            "Save a garment from a try-on result to reuse it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    (personImageError ?: garmentImageError)?.let { message ->
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Garment type", style = MaterialTheme.typography.labelLarge)
                    Box {
                        OutlinedButton(onClick = { showGarmentCategoryMenu = true }) {
                            Text(
                                when (selectedTryOnCategory) {
                                    GarmentCategory.DRESS -> "Dress"
                                    GarmentCategory.UPPER -> "Top"
                                    GarmentCategory.LOWER -> "Bottoms"
                                    GarmentCategory.OUTERWEAR -> "Outerwear"
                                    GarmentCategory.LINGERIE -> "Lingerie"
                                    GarmentCategory.SWIMWEAR -> "Swimwear"
                                    GarmentCategory.UNDEFINED -> "Dress"
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = showGarmentCategoryMenu,
                            onDismissRequest = { showGarmentCategoryMenu = false }
                        ) {
                            listOf(
                                GarmentCategory.DRESS to "Dress",
                                GarmentCategory.UPPER to "Top",
                                GarmentCategory.LOWER to "Bottoms",
                                GarmentCategory.OUTERWEAR to "Outerwear",
                                GarmentCategory.LINGERIE to "Lingerie",
                                GarmentCategory.SWIMWEAR to "Swimwear"
                            ).forEach { (category, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedTryOnCategory = category
                                        showGarmentCategoryMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        "Choose a clear, full-body photo and a separate photo of the selected garment type.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI garment replacement", style = MaterialTheme.typography.labelLarge)
                            Text(
                                if (useHostedTryOn) {
                                    "Hosted AI is selected. Photos are sent only after you give consent below."
                                } else {
                                    "Choose Local preview to keep both selected photos on this device."
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Switch(
                            checked = useHostedTryOn,
                            onCheckedChange = {
                                useHostedTryOn = it
                                hostedConsentGiven = false
                            }
                        )
                    }
                    if (useHostedTryOn) {
                        Text(
                            "Both photos are sent to the connected GPU service you selected (your PC, Google Colab, Kaggle, or Hugging Face). Use HTTPS for remote endpoints. If routed through a hosted API, its configured provider may also process them. Provider regions and retention are controlled by those services, not this app; DressUp cannot delete provider-side copies. The local result is retained for up to 30 days.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = hostedConsentGiven, onCheckedChange = { hostedConsentGiven = it })
                            Text(
                                "I understand and consent to sending both selected photos to the connected remote service.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedPersonImage != null && selectedGarmentImage != null &&
                        selectedPersonUri != null && selectedGarmentUri != null &&
                        (!useHostedTryOn || hostedConsentGiven),
                    onClick = {
                        val person = selectedPersonImage
                        val garment = selectedGarmentImage
                        if (person != null && garment != null) {
                            showTryOnDialog = false
                            val personUri = selectedPersonUri
                            val garmentUri = selectedGarmentUri
                            if (personUri != null && garmentUri != null) {
                                onTryOn(
                                    person,
                                    garment,
                                    personUri.toString(),
                                    garmentUri.toString(),
                                    selectedTryOnCategory,
                                    useHostedTryOn
                                )
                            } else {
                                onResetTryOn()
                            }
                        }
                    }
                ) { Text("Change attire") }
            },
            dismissButton = {
                TextButton(onClick = { showTryOnDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showWardrobePicker) {
        AlertDialog(
            onDismissRequest = { showWardrobePicker = false },
            title = { Text("Choose a saved garment") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    wardrobeItems.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedGarmentUri = Uri.parse(item.localUri)
                                    selectedTryOnCategory = WardrobeCategoryMapper.toGarmentCategory(item.category)
                                    selectingPersonImage = false
                                    showWardrobePicker = false
                                }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = item.thumbnailUri.ifBlank { item.localUri },
                                contentDescription = item.name,
                                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(item.name, style = MaterialTheme.typography.titleSmall)
                                Text(item.category, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showWardrobePicker = false }) { Text("Cancel") }
            }
        )
    }

    val result = tryOnState as? TryOnState.Success
    if (showResultDialog && result != null && selectedPersonImage != null) {
        AlertDialog(
            onDismissRequest = {
                showResultDialog = false
                onResetTryOn()
            },
            title = { Text("Before and after") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Before", style = MaterialTheme.typography.labelLarge)
                            Image(
                                bitmap = selectedPersonImage!!.asImageBitmap(),
                                contentDescription = "Before try-on",
                                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("After", style = MaterialTheme.typography.labelLarge)
                            Image(
                                bitmap = result.resultBitmap.asImageBitmap(),
                                contentDescription = "After try-on",
                                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                    Text("Processed in ${result.processingTimeMs} ms · ${result.backendUsed}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        when {
                            TryOnBackendLabels.isHosted(result.backendUsed) ->
                                "Hosted AI processed both photos; output quality varies."
                            result.backendUsed == TryOnBackendLabels.LOCAL_FALLBACK ->
                                "Hosted processing failed. This is a rough local overlay fallback."
                            else ->
                                "Local preview uses a simple overlay, not photorealistic garment replacement."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(
                        enabled = !savedToWardrobe && selectedGarmentUri != null,
                        onClick = {
                            val garmentUri = selectedGarmentUri ?: return@TextButton
                            val category = selectedTryOnCategory.name.lowercase()
                            val displayName = "${category.replaceFirstChar { it.uppercase() }} garment"
                            onSaveGarmentToWardrobe(displayName, category, garmentUri.toString())
                            savedToWardrobe = true
                        }
                    ) {
                        Text(if (savedToWardrobe) "Saved to wardrobe" else "Save garment to wardrobe")
                    }
                    TextButton(onClick = {
                        showResultDialog = false
                        onResetTryOn()
                    }) { Text("Done") }
                }
            }
        )
    }
}

@Composable
private fun ImageSelectionRow(label: String, image: Bitmap?, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = label,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.width(12.dp))
        } else {
            Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(if (image == null) "Select $label" else "Change $label")
    }
}

@Composable
private fun HeroBanner(onTryOn: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .height(200.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Purple40, Purple80.copy(alpha = 0.8f))
                )
            )
            .clickable { onTryOn() }
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Virtual Try-On Preview",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Preview garment placement on your photo",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onTryOn,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Purple40
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.CameraAlt, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Try Now", fontWeight = FontWeight.SemiBold)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 40.dp, y = 40.dp)
                .size(140.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f))
        )
    }
}

@Composable
private fun CategoryChips(selected: String, onSelect: (String) -> Unit) {
    val categories = listOf(
        "All" to Icons.Default.Apps,
        "Dresses" to Icons.Default.Female,
        "Tops" to Icons.Default.Checkroom,
        "Bottoms" to Icons.Default.Male,
        "Outerwear" to Icons.Default.Layers,
        "Lingerie" to Icons.Default.Favorite,
        "Swimwear" to Icons.Default.Apps
    )
    LazyRow(
        modifier = Modifier.padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        items(categories) { (name, icon) ->
            val isSelected = name == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(name) },
                label = { Text(name) },
                leadingIcon = if (isSelected) {
                    { Icon(icon, null, modifier = Modifier.size(18.dp)) }
                } else null,
                modifier = Modifier.height(36.dp)
            )
        }
    }
}

@Composable
private fun FeaturedOutfitsSection() {
    Column(modifier = Modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Trending Now",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(featuredOutfits) { outfit ->
                OutfitCard(outfit)
            }
        }
    }
}

@Composable
private fun OutfitCard(outfit: OutfitItem) {
    Card(
        modifier = Modifier.width(160.dp),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Color(0xFFF5F5F5))
            ) {
                Icon(
                    imageVector = Icons.Default.Checkroom,
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp),
                    tint = Color.Gray.copy(alpha = 0.5f)
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Purple40
                ) {
                    Text(
                        "AI",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Column(modifier = Modifier.padding(12.dp)) {
                Text(outfit.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                Text(
                    outfit.category,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QuickActionsGrid(
    wardrobeCount: Int,
    historyCount: Int,
    onWardrobe: () -> Unit,
    onHistory: () -> Unit,
    onConnectGpu: () -> Unit
) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(
            "Quick Actions",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickActionCard(
                icon = Icons.Default.Doorbell,
                label = "My Wardrobe",
                sublabel = "$wardrobeCount items",
                color = Color(0xFFE3F2FD),
                iconColor = Color(0xFF1976D2),
                modifier = Modifier.weight(1f),
                onClick = onWardrobe
            )
            QuickActionCard(
                icon = Icons.Default.History,
                label = "History",
                sublabel = "$historyCount try-ons",
                color = Color(0xFFF3E5F5),
                iconColor = Color(0xFF7B1FA2),
                modifier = Modifier.weight(1f),
                onClick = onHistory
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickActionCard(
                icon = Icons.Default.Memory,
                label = "Free GPU",
                sublabel = "Connect a hosted backend",
                color = Color(0xFFE8F5E9),
                iconColor = Color(0xFF388E3C),
                modifier = Modifier.fillMaxWidth(),
                onClick = onConnectGpu
            )
        }
    }
}

@Composable
private fun QuickActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    sublabel: String,
    color: Color,
    iconColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(90.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color)
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(icon, null, tint = iconColor, modifier = Modifier.size(28.dp))
            Column {
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(sublabel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RecentTryOnsSection(
    history: List<TryOnHistoryEntity>,
    onViewAll: () -> Unit
) {
    Column(modifier = Modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Recent Try-Ons",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onViewAll) { Text("View All") }
        }

        if (history.isEmpty()) {
            EmptyTryOnsPlaceholder()
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history.take(10)) { item ->
                    RecentItemCard(item)
                }
            }
        }
    }
}

@Composable
private fun EmptyTryOnsPlaceholder() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .padding(32.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.PhotoLibrary,
                null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text("No try-ons yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Tap the AI Try-On button to start",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun RecentItemCard(item: TryOnHistoryEntity) {
    Card(
        modifier = Modifier.width(140.dp),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(Color(0xFFF5F5F5))
            ) {
                if (item.resultImageUri.isNotEmpty()) {
                    AsyncImage(
                        model = item.resultImageUri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        Icons.Default.Person,
                        null,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(40.dp),
                        tint = Color.Gray.copy(alpha = 0.4f)
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    item.garmentName.ifEmpty { "Try-On #${item.id}" },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1
                )
                Text(
                    formatTimeAgo(item.createdAt),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HowItWorksSection() {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(
            "How It Works",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(16.dp))
        val steps = listOf(
            Triple("1", "Upload Photo", "Take or select your photo"),
            Triple("2", "Choose Outfit", "Pick from wardrobe or upload"),
            Triple("3", "AI Try-On", "Local preview or optional connected hosted AI"),
        )
        steps.forEach { (num, title, desc) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = Purple40,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            num,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(desc, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PipelineProgressOverlay(
    state: TryOnState,
    onCancel: () -> Unit
) {
    val (title, progress) = when (state) {
        is TryOnState.Preprocessing -> state.step to state.progress
        is TryOnState.DetectingBody -> state.step to state.progress
        is TryOnState.Segmenting -> state.step to state.progress
        is TryOnState.GarmentWarping -> state.step to state.progress
        is TryOnState.CloudGenerating -> state.step to state.progress
        is TryOnState.EnhancingImage -> state.step to state.progress
        is TryOnState.SavingResult -> state.step to state.progress
        else -> "Processing..." to 0f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .padding(32.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(modifier = Modifier.size(48.dp))
                Spacer(modifier = Modifier.height(16.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun ErrorSnackbar(
    message: String,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onUseLocalPreview: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.errorContainer,
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    message,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = onRetry) { Text("Retry") }
                if (onUseLocalPreview != null) {
                    TextButton(onClick = onUseLocalPreview) { Text("Local preview") }
                }
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

// ---------------------------------------------------------------- data helpers

data class OutfitItem(val id: String, val name: String, val category: String)

private val featuredOutfits = listOf(
    OutfitItem("1", "Summer Floral Dress", "Dresses"),
    OutfitItem("2", "Classic Blue Jeans", "Bottoms"),
    OutfitItem("3", "Silk Evening Gown", "Dresses"),
    OutfitItem("4", "Casual Blazer", "Outerwear"),
    OutfitItem("5", "Bohemian Top", "Tops")
)

private fun formatTimeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    val minutes = diff / (1000 * 60)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        hours < 24 -> "$hours hr ago"
        days < 7 -> "$days days ago"
        else -> "Long ago"
    }
}


private fun decodeSampledBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.setTargetSampleSize(
                calculateInSampleSize(info.size.width, info.size.height, 1280)
            )
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply {
        inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 1280)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}
