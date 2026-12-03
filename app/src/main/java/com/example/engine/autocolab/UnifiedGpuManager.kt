           connectToBackend(backendToConnect.info)

            } catch (e: Exception) {
                Log.e(TAG, "Auto-connect failed", e)
                _state.value = UnifiedState.Failed(
                    reason = e.message ?: "Unknown error",
                    fallbackOptions = listOf("huggingface", "colab", "kaggle")
                )
            }
        }
    }

    /**
     * Connect to a specific backend by ID.
     */
    fun connectToBackend(backendId: String) {
        if (!TryOnBackendRouter.isImplemented(backendId)) {
            _state.value = UnifiedState.Failed(
                reason = "${BACKENDS.find { it.id == backendId }?.name ?: backendId} is coming soon; its connection is not implemented yet.",
                fallbackOptions = listOf("selfhosted", "colab", "kaggle", "huggingface")
            )
            return
        }
        val backend = BACKENDS.find { it.id == backendId }
            ?: throw IllegalArgumentException("Unknown backend: $backendId")
        scope.launch {
            try {
                connectToBackend(backend)
            } catch (e: Exception) {
                Log.e(TAG, "Backend connection failed", e)
                _state.value = UnifiedState.Failed(
                    reason = e.message ?: "Backend connection failed",
                    fallbackOptions = listOf("huggingface", "colab", "kaggle")
                )
            }
        }
    }

    private suspend fun connectToBackend(backend: BackendInfo) {
        _state.value = UnifiedState.Connecting(backend.name, "Initializing...")

        when (backend.id) {
            "selfhosted" -> connectSelfHosted()
            "kaggle" -> connectKaggle()
            "colab" -> connectColab()
            "huggingface" -> connectHuggingFace()
            "lightning" -> connectLightning()
            "modal" -> connectModal()
            "runpod" -> connectRunPod()
            else -> throw IllegalStateException("Unsupported backend: ${backend.id}")
        }
    }

    // ---------------------------------------------------------------- backend-specific connections

    private suspend fun connectSelfHosted() {
        _state.value = UnifiedState.Connecting("Your PC", "Checking for running server...")

        // Try to detect if user has a self-hosted server running
        val detected = selfHostedManager.detectRunningServer()

        if (detected != null) {
            freeCloudClient.setNgrokEndpoint(detected)
            _state.value = UnifiedState.Connected(
                BACKENDS.first { it.id == "selfhosted" },
                detected,
                "Local GPU"
            )
        } else {
            // Guide user to start their PC server
            _state.value = UnifiedState.Failed(
                "No self-hosted server detected. Please start the server on your PC first.",
                listOf("colab", "kaggle", "huggingface")
            )
        }
    }

    private suspend fun connectKaggle() {
        _state.value = UnifiedState.Connecting("Kaggle", "Launching Kaggle notebook...")

        // Kaggle uses a similar pairing approach to Colab
        kaggleManager.startConnectionFlow()

        // Wait for connection
        kaggleManager.state.collect { state ->
            when (state) {
                is AutoKaggleManager.KaggleState.Connected -> {
                    freeCloudClient.setKaggleEndpoint(state.endpointUrl)
                    freeCloudClient.setKaggleAccessToken(state.accessToken)
                    _state.value = UnifiedState.Connected(
                        BACKENDS.first { it.id == "kaggle" },
                        state.endpointUrl,
                        state.gpuName,
                        state.accessToken
                    )
                }
                is AutoKaggleManager.KaggleState.Failed -> {
                    _state.value = UnifiedState.Failed(
                        "Kaggle connection failed: ${state.reason}",
                        listOf("colab", "huggingface")
                    )
                }
                else -> {
                    _state.value = UnifiedState.Connecting(
                        "Kaggle",
                        state.javaClass.simpleName
                    )
                }
            }
        }
    }

    private suspend fun connectColab() {
        _state.value = UnifiedState.Connecting("Google Colab", "Launching Colab notebook...")

        colabManager.startConnectionFlow(PAIRING_SERVER)

        colabManager.state.collect { state ->
            when (state) {
                is AutoColabManager.ConnectionState.Connected -> {
                    freeCloudClient.setColabEndpoint(state.endpointUrl)
                    freeCloudClient.setColabAccessToken(state.accessToken)
                    _state.value = UnifiedState.Connected(
                        BACKENDS.first { it.id == "colab" },
                        state.endpointUrl,
                        state.gpuName,
                        state.accessToken
                    )
                }
                is AutoColabManager.ConnectionState.Failed -> {
                    _state.value = UnifiedState.Failed(
                        "Colab connection failed: ${state.reason}",
                        listOf("huggingface", "kaggle")
                    )
                }
                is AutoColabManager.ConnectionState.AwaitingColab -> {
                    _state.value = UnifiedState.Connecting(
                        "Google Colab",
                        "Waiting for notebook to start... (${state.timeElapsedSeconds}s)"
                    )
                }
                else -> {
                    _state.value = UnifiedState.Connecting(
                        "Google Colab",
                        state.javaClass.simpleName
                    )
                }
            }
        }
    }

    private suspend fun connectHuggingFace() {
        _state.value = UnifiedState.Connecting("Hugging Face", "Testing Inference API...")

        val success = hfManager.testConnection()

        if (success) {
            _state.value = UnifiedState.Connected(
                BACKENDS.first { it.id == "huggingface" },
                "https://api-inference.huggingface.co",
                "Shared GPU"
            )
        } else {
            _state.value = UnifiedState.Failed(
                "Hugging Face Inference API is not responding. It may be temporarily unavailable.",
                listOf("colab", "kaggle")
            )
        }
    }

    private suspend fun connectLightning() {
        _state.value = UnifiedState.Connecting("Lightning AI", "This backend requires manual setup. See documentation.")
        // Lightning AI requires account creation and API key
        // Guide user through setup
        _state.value = UnifiedState.Failed(
            "Lightning AI requires a free account and API key. Please set it up in Settings > Backends > Lightning AI.",
            listOf("colab", "huggingface")
        )
    }

    private suspend fun connectModal() {
        _state.value = UnifiedState.Connecting("Modal Labs", "This backend requires manual setup. See documentation.")
        _state.value = UnifiedState.Failed(
            "Modal Labs requires a free account and API token. Please set it up in Settings > Backends > Modal.",
            listOf("colab", "huggingface")
        )
    }

    private suspend fun connectRunPod() {
        _state.value = UnifiedState.Connecting("RunPod", "This backend requires manual setup. See documentation.")
        _state.value = UnifiedState.Failed(
            "RunPod requires a free account and API key. Please set it up in Settings > Backends > RunPod.",
            listOf("colab", "huggingface")
        )
    }

    // ---------------------------------------------------------------- scanning

    /**
     * Scans all backends in parallel to check availability.
     */
    private suspend fun scanAllBackends(): List<BackendStatus> = coroutineScope {
        BACKENDS.filter { TryOnBackendRouter.isImplemented(it.id) }.map { backend ->
            async {
                scanBackend(backend)
            }
        }.awaitAll()
    }

    private suspend fun scanBackend(backend: BackendInfo): BackendStatus {
        val startTime = System.currentTimeMillis()

        return try {
            val (isAvailable, isActive, error) = when (backend.id) {
                "selfhosted" -> scanSelfHosted()
                "kaggle" -> scanKaggle()
                "colab" -> scanColab()
                "huggingface" -> scanHuggingFace()
                "lightning" -> scanLightning()
                "modal" -> scanModal()
                "runpod" -> scanRunPod()
                else -> Triple(false, false, "Unknown backend")
            }

            val latency = System.currentTimeMillis() - startTime

            BackendStatus(
                info = backend,
                isAvailable = isAvailable,
                isActive = isActive,
                latencyMs = latency,
                lastError = error
            )
        } catch (e: Exception) {
            BackendStatus(
                info = backend,
                isAvailable = false,
                isActive = false,
                latencyMs = System.currentTimeMillis() - startTime,
                lastError = e.message
            )
        }
    }

    private suspend fun scanSelfHosted(): Triple<Boolean, Boolean, String?> {
        val running = selfHostedManager.detectRunningServer() != null
        return Triple(running, running, if (running) null else "No running server detected")
    }

    private suspend fun scanKaggle(): Triple<Boolean, Boolean, String?> {
        // Check if Kaggle notebook endpoint is configured and responding
        return kaggleManager.checkStatus()
    }

    private suspend fun scanColab(): Triple<Boolean, Boolean, String?> {
        // Check if Colab endpoint is configured and responding
        return Triple(true, false, null) // Always available, not active until connected
    }

    private suspend fun scanHuggingFace(): Triple<Boolean, Boolean, String?> {
        return try {
            val request = Request.Builder()
                .url("https://api-inference.huggingface.co/status")
                .build()
            val reachable = okHttpClient.newCall(request).execute().use { response ->
                response.isSuccessful
            }
            Triple(reachable, false, if (reachable) null else "Inference API status check failed")
        } catch (e: Exception) {
            // A network failure must not be treated as availability; otherwise auto-connect
            // selects HF and never reaches the Colab launch fallback.
            Triple(false, false, e.message ?: "Inference API status check failed")
        }
    }

    private suspend fun scanLightning(): Triple<Boolean, Boolean, String?> {
        return Triple(true, false, null) // Requires manual setup
    }

    private suspend fun scanModal(): Triple<Boolean, Boolean, String?> {
        return Triple(true, false, null) // Requires manual setup
    }

    private suspend fun scanRunPod(): Triple<Boolean, Boolean, String?> {
        return Triple(true, false, null) // Requires manual setup
    }

    // ---------------------------------------------------------------- public utilities

    fun reset() {
        _state.value = UnifiedState.Idle
        freeCloudClient.clearPairedBackends()
        colabManager.reset()
        kaggleManager.reset()
    }

    fun cancel() {
        colabManager.cancelConnection()
        kaggleManager.cancelConnection()
        freeCloudClient.clearPairedBackends()
        _state.value = UnifiedState.Idle
    }

    fun cleanup() {
        scope.cancel()
        colabManager.cleanup()
        kaggleManager.cleanup()
    }

    /**
     * Returns the currently connected endpoint URL, or null.
     */
    fun getActiveEndpoint(): String? {
        return when (val s = _state.value) {
            is UnifiedState.Connected -> s.endpointUrl
            else -> null
        }
    }

    /**
     * Returns true if any backend is currently connected.
     */
    fun isConnected(): Boolean = _state.value is UnifiedState.Connected
}

