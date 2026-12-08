package com.example.engine.autocolab

import com.example.data.GarmentCategory

/**
 * Maps app garment categories to the workflows actually exposed by the public
 * SM4LL-VTON Gradio Space. That Space only exposes top/dress (plus eyewear and
 * footwear) workflows; it cannot perform a separate lower-body replacement.
 */
internal object HuggingFaceWorkflowMapper {
    fun toWorkflow(category: GarmentCategory): String = when (category) {
        GarmentCategory.DRESS -> "dress"
        GarmentCategory.UPPER,
        GarmentCategory.OUTERWEAR,
        GarmentCategory.LINGERIE,
        GarmentCategory.SWIMWEAR -> "top"
        GarmentCategory.LOWER -> throw UnsupportedOperationException(
            "The public Hugging Face backend does not support lower-body-only try-on. " +
                "Connect Google Colab, Kaggle, or a compatible self-hosted backend for pants and skirts."
        )
        GarmentCategory.UNDEFINED -> throw IllegalArgumentException(
            "Choose a garment type before starting hosted try-on."
        )
    }
}
