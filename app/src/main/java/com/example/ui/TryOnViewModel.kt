package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.TryOnHistoryFileStore
import com.example.data.createTryOnHistoryEntity
import com.example.data.createWardrobeItemEntity
import com.example.data.GarmentCategory
import com.example.data.TryOnHistoryDao
import com.example.data.WardrobeDao
import com.example.data.WardrobeItemEntity
import com.example.engine.TryOnPipelineV3
import com.example.engine.TryOnState
import com.example.engine.autocolab.UnifiedGpuManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * CENTRALIZED VIEWMODEL - Single Source of Truth
 *
 * Implements Unidirectional Data Flow (UDF):
 * - All UI state lives in this ViewModel
 * - UI only observes StateFlow and sends events back
 * - No local state in Composables
 */
@HiltViewModel
class TryOnViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pipeline: TryOnPipelineV3,
    private val wardrobeDao: WardrobeDao,
    private val historyDao: TryOnHistoryDao,
    private val gpuManager: UnifiedGpuManager
) : ViewModel() {

    // ---------------------------------------------------------------- pipeline state
    private val _tryOnState = MutableStateFlow<TryOnState>(TryOnState.Idle)
    val tryOnState: StateFlow<TryOnState> = _tryOnState.asStateFlow()
    private var tryOnJob: Job? = null
    private val historyImageStore = TryOnHistoryFileStore(java.io.File(context.filesDir, "tryon_history"))

    // ---------------------------------------------------------------- UI state
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    // ---------------------------------------------------------------- reactive data from Room
    val wardrobeItems = wardrobeDao.getAllItemsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val wardrobeCount = wardrobeDao.getItemCountFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val recentHistory = historyDao.getRecentSuccessFlow(limit = 10)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allHistory = historyDao.getAllHistoryFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val historyCount = historyDao.getHistoryCountFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // ---------------------------------------------------------------- GPU state
    val gpuState = gpuManager.state

    // ---------------------------------------------------------------- init
    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            // Any async init here
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    // ---------------------------------------------------------------- user actions

    fun startTryOn(
        personImage: Bitmap,
        garmentImage: Bitmap,
        personImageUri: String,
        garmentImageUri: String,
        garmentCategory: GarmentCategory = GarmentCategory.DRESS,
        preferCloud: Boolean = false
    ) {
        tryOnJob?.cancel()
        tryOnJob = viewModelScope.launch {
            _tryOnState.value = TryOnState.Preprocessing("Starting...", 0f)

            pipeline.executeTryOn(
                personImage,
                garmentImage,
                category = garmentCategory,
                preferCloud = preferCloud
            )
                .collect { state ->
                    _tryOnState.value = state

                    // Persist successful results to history
                    if (state is TryOnState.Success) {
                        val historyItem = createTryOnHistoryEntity(
                            personImageUri = personImageUri,
                            garmentImageUri = garmentImageUri,
                            resultImageUri = state.resultUri,
                            backendUsed = state.backendUsed,
                            processingTimeMs = state.processingTimeMs,
                            category = garmentCategory.name.lowercase()
                        )
                        try {
                            historyDao.insertHistory(historyItem)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.e("TryOnViewModel", "Try-on succeeded but history could not be saved", error)
                        }
                    }
                }
        }
    }

    fun resetTryOn() {
        tryOnJob?.cancel()
        tryOnJob = null
        _tryOnState.value = TryOnState.Idle
    }

    fun addToWardrobe(name: String, category: String, uri: String) {
        viewModelScope.launch {
            val item = createWardrobeItemEntity(name, category, uri)
            wardrobeDao.insertItem(item)
        }
    }

    fun removeFromWardrobe(item: WardrobeItemEntity) {
        viewModelScope.launch {
            wardrobeDao.deleteItem(item)
        }
    }

    fun removeHistory(item: com.example.data.TryOnHistoryEntity) {
        viewModelScope.launch {
            historyDao.deleteHistory(item)
            historyImageStore.deleteResultFile(item.resultImageUri)
        }
    }

    fun autoConnectGpu() {
        gpuManager.autoConnect()
    }

    fun disconnectGpu() {
        gpuManager.reset()
    }

    fun getGpuManager(): UnifiedGpuManager = gpuManager

    fun selectCategory(category: String) {
        _uiState.value = _uiState.value.copy(selectedCategory = category)
    }

    // ---------------------------------------------------------------- cleanup
    override fun onCleared() {
        super.onCleared()
        pipeline.cleanup()
    }
}

/**
 * Immutable UI state for HomeScreen.
 * Single source of truth for all non-domain UI state.
 */
data class HomeUiState(
    val isLoading: Boolean = false,
    val selectedCategory: String = "All",
    val errorMessage: String? = null,
    val isGpuConnected: Boolean = false,
    val gpuBackendName: String = ""
)
