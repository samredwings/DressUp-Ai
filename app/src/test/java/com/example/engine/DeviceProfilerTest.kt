package com.example.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfilerTest {

    @Test
    fun highEndDeviceWithoutDownloadedModelsDoesNotUseOnDeviceAi() {
        assertFalse(DeviceProfiler.canUseOnDeviceAi(hardwareCapable = true, modelsAvailable = false))
    }

    @Test
    fun lowEndDeviceWithDownloadedModelsDoesNotUseOnDeviceAi() {
        assertFalse(DeviceProfiler.canUseOnDeviceAi(hardwareCapable = false, modelsAvailable = true))
    }

    @Test
    fun onDeviceAiRequiresBothHardwareAndModels() {
        assertTrue(DeviceProfiler.canUseOnDeviceAi(hardwareCapable = true, modelsAvailable = true))
    }
}
