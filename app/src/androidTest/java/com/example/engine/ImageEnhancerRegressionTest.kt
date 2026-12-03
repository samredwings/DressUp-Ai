package com.example.engine

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageEnhancerRegressionTest {

    @Test
    fun skinPreservationKeepsOriginalSkinAndGeneratedGarmentPixels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, 0xFFC08060.toInt()) // Skin region
            setPixel(1, 0, 0xFF2040C0.toInt()) // Non-skin region
        }
        val generated = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888).apply {
            setPixel(0, 0, 0xFF40D080.toInt())
            setPixel(1, 0, 0xFF40D080.toInt()) // Generated garment must remain visible
        }

        val enhancer = ImageEnhancer(context)
        val method = ImageEnhancer::class.java.getDeclaredMethod(
            "preserveSkinTone",
            Bitmap::class.java,
            Bitmap::class.java
        ).apply { isAccessible = true }

        val result = method.invoke(enhancer, generated, original) as Bitmap

        assertEquals(
            "The original skin pixel should be restored over the generated image",
            original.getPixel(0, 0),
            result.getPixel(0, 0)
        )
        assertEquals(
            "Non-skin pixels must retain the generated garment, not become transparent or revert",
            generated.getPixel(1, 0),
            result.getPixel(1, 0)
        )

        result.recycle()
        generated.recycle()
        original.recycle()
    }
}
