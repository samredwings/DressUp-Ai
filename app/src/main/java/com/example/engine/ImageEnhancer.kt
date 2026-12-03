package com.example.engine

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Conservative post-processing for virtual try-on results.
 *
 * The previous global color correction and radial feathering operations
 * altered the whole frame without knowing the garment mask. In particular,
 * they could replace generated clothing with the original photograph.
 *
 * Until a reliable person/skin segmentation mask is available, this class
 * only restores pixels that look like exposed skin in the source photograph.
 * All other generated pixels are kept unchanged.
 */
class ImageEnhancer {

    suspend fun enhanceTryOnResult(
        generated: Bitmap,
        original: Bitmap
    ): Bitmap = withContext(Dispatchers.Default) {
        preserveSkinTone(generated, original)
    }

    /**
     * Restores likely exposed-skin pixels from the source onto the generated
     * result. It does not use DST_IN: that would erase every generated pixel
     * outside the mask instead of preserving it.
     *
     * If the generated image has a different resolution, the source is
     * aligned to the generated dimensions before the pixel composite.
     */
    private fun preserveSkinTone(generated: Bitmap, original: Bitmap): Bitmap {
        val sourceCopy = original.copy(Bitmap.Config.ARGB_8888, false)
            ?: throw IllegalStateException("Could not prepare the source image for skin preservation")

        val alignedSource = if (
            sourceCopy.width != generated.width || sourceCopy.height != generated.height
        ) {
            Bitmap.createScaledBitmap(sourceCopy, generated.width, generated.height, true)
        } else {
            sourceCopy
        }

        val output = generated.copy(Bitmap.Config.ARGB_8888, true)
            ?: throw IllegalStateException("Could not copy the generated image")

        try {
            val pixelCount = generated.width * generated.height
            val sourcePixels = IntArray(pixelCount)
            val outputPixels = IntArray(pixelCount)

            alignedSource.getPixels(
                sourcePixels, 0, generated.width,
                0, 0, generated.width, generated.height
            )
            output.getPixels(
                outputPixels, 0, generated.width,
                0, 0, generated.width, generated.height
            )

            for (index in outputPixels.indices) {
                if (isLikelySkinPixel(sourcePixels[index])) {
                    outputPixels[index] = sourcePixels[index]
                }
            }

            output.setPixels(
                outputPixels, 0, generated.width,
                0, 0, generated.width, generated.height
            )
            return output
        } catch (error: Exception) {
            output.recycle()
            throw error
        } finally {
            if (alignedSource !== sourceCopy) {
                alignedSource.recycle()
            }
            sourceCopy.recycle()
        }
    }

    /**
     * Approximate YCbCr skin-color test covering a wider range of skin tones
     * than a fixed red-channel threshold. This is deliberately conservative,
     * but it is not a replacement for a trained semantic segmentation model.
     */
    private fun isLikelySkinPixel(pixel: Int): Boolean {
        val alpha = android.graphics.Color.alpha(pixel)
        if (alpha < 160) return false

        val red = android.graphics.Color.red(pixel).toDouble()
        val green = android.graphics.Color.green(pixel).toDouble()
        val blue = android.graphics.Color.blue(pixel).toDouble()

        if (red < 35.0 || green < 15.0 || blue < 8.0) return false

        val cb = 128.0 - 0.168736 * red - 0.331264 * green + 0.5 * blue
        val cr = 128.0 + 0.5 * red - 0.418688 * green - 0.081312 * blue

        return cb in 70.0..135.0 &&
            cr in 125.0..180.0 &&
            red >= green * 0.70 &&
            green >= blue * 0.45
    }
}
