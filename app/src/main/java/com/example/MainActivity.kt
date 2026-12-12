package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.example.data.TryOnHistoryEntity
import com.example.data.WardrobeItemEntity
import com.example.ui.HomeScreen
import com.example.ui.TryOnViewModel
import com.example.ui.autocolab.UnifiedGpuConnectScreen
import com.example.ui.theme.DressUpTheme
import com.example.worker.WorkScheduler
import dagger.hilt.android.AndroidEntryPoint
import java.text.DateFormat
import java.util.Date

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WorkScheduler.scheduleCacheCleanup(this)

        setContent {
            DressUpTheme {
                val navController = rememberNavController()
                val viewModel: TryOnViewModel = hiltViewModel()
                val uiState by viewModel.uiState.collectAsState()
                val tryOnState by viewModel.tryOnState.collectAsState()
                val wardrobeItems by viewModel.wardrobeItems.collectAsState()
                val wardrobeCount by viewModel.wardrobeCount.collectAsState()
                val historyCount by viewModel.historyCount.collectAsState()
                val recentHistory by viewModel.recentHistory.collectAsState()
                val allHistory by viewModel.allHistory.collectAsState()

                NavHost(navController = navController, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            uiState = uiState,
                            tryOnState = tryOnState,
                            wardrobeItems = wardrobeItems,
                            wardrobeCount = wardrobeCount,
                            historyCount = historyCount,
                            recentHistory = recentHistory,
                            onConnectGpu = { navController.navigate("unified-gpu") },
                            onTryOn = { personImage, garmentImage, personUri, garmentUri, category, preferCloud ->
                                viewModel.startTryOn(
                                    personImage,
                                    garmentImage,
                                    personUri,
                                    garmentUri,
                                    category,
                                    preferCloud = preferCloud
                                )
                            },
                            onWardrobe = { navController.navigate("wardrobe") },
                            onSaveGarmentToWardrobe = { name, category, uri ->
                                viewModel.addToWardrobe(name, category, uri)
                            },
                            onHistory = { navController.navigate("history") },
                            onCategorySelected = { viewModel.selectCategory(it) },
                            onResetTryOn = { viewModel.resetTryOn() },
                            onDeleteAllLocalData = { viewModel.deleteAllLocalData() }
                        )
                    }

                    composable("unified-gpu") {
                        UnifiedGpuConnectScreen(
                            unifiedManager = viewModel.getGpuManager(),
                            onConnected = { navController.popBackStack() },
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable("wardrobe") {
                        WardrobeScreen(
                            items = wardrobeItems,
                            onRemove = viewModel::removeFromWardrobe,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable("history") {
                        HistoryScreen(
                            items = allHistory,
                            onRemove = viewModel::removeHistory,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun WardrobeScreen(
    items: List<WardrobeItemEntity>,
    onRemove: (WardrobeItemEntity) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Wardrobe") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Your saved clothing items will appear here.", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = item.thumbnailUri.ifBlank { item.localUri },
                                contentDescription = item.name,
                                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                Text(item.category, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRemove(item) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove ${item.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
private fun HistoryScreen(
    items: List<TryOnHistoryEntity>,
    onRemove: (TryOnHistoryEntity) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Try-On History (${items.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Your successful try-ons will appear here.", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items, key = { it.id }) { item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            AsyncImage(
                                model = item.resultImageUri,
                                contentDescription = "Try-on result for ${item.category}",
                                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(10.dp)),
                                contentScale = ContentScale.Crop
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.garmentName.ifBlank { item.category },
                                        style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${item.backendUsed} · ${item.processingTimeMs} ms · ${DateFormat.getDateTimeInstance().format(Date(item.createdAt))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onRemove(item) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove try-on history")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
