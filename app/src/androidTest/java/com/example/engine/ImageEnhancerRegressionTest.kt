package com.example.engine

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageEnhancerRegressionTest {

    @Test
    fun skinPreservationKeepsOriginalSkinAndGeneratedGarmentPixels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, 0xFFC08060.toInt()) // Light skin region
            setPixel(1, 0, 0xFF50382C.toInt()) // Deeper skin tone
            setPixel(2, 0, 0xFF2040C0.toInt()) // Non-skin region
        }
        val generated = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(0xFF40D080.toInt())
        }

        val enhancer = ImageEnhancer(context)
        val method = ImageEnhancer::class.java.getDeclaredMethod(
            "preserveSkinTone",
            Bitmap::class.java,
            Bitmap::class.java
        ).apply { isAccessible = true }

        val result = method.invoke(enhancer, generated, original) as Bitmap

        assertEquals("Light skin should be restored from the original", original.getPixel(0, 0), result.getPixel(0, 0))
        assertEquals("Deeper skin tones should also be preserved", original.getPixel(1, 0), result.getPixel(1, 0))
        assertEquals(
            "Non-skin pixels must retain the generated garment",
            generated.getPixel(2, 0),
            result.getPixel(2, 0)
        )

        result.recycle()
        generated.recycle()
        original.recycle()
    }

    @Test
    fun enhancerDoesNotReplaceGeneratedNonSkinPixelsWithOriginalPhoto() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.BLACK)
            setPixel(40, 40, android.graphics.Color.BLUE)
        }
        val generated = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.GREEN)
        }

        val result = ImageEnhancer(context).enhanceTryOnResult(generated, original)

        assertEquals(
            "The generated non-skin garment pixel should survive the entire enhancement pipeline",
            generated.getPixel(40, 40),
            result.getPixel(40, 40)
        )

        result.recycle()
        generated.recycle()
        original.recycle()
    }
}
