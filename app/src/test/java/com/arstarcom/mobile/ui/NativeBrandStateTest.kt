package com.arstarcom.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeBrandStateTest {
    @Test
    fun `brand transition never carries a previous brand composer or destinations`() {
        val old = NativeUiState(
            selectedBrandId = "old",
            draftTitle = "Old brand",
            draftCaption = "Old caption",
            draftHashtags = "old",
            draftMediaUrls = "https://example.test/old.png",
            savedDraftId = "old-id",
            selectedDestinationIds = setOf("old-account"),
            contentFilter = "draft"
        )
        val updated = old.resetForBrand("new")
        assertEquals("new", updated.selectedBrandId)
        assertTrue(updated.draftTitle.isEmpty())
        assertTrue(updated.draftCaption.isEmpty())
        assertTrue(updated.draftHashtags.isEmpty())
        assertTrue(updated.draftMediaUrls.isEmpty())
        assertNull(updated.savedDraftId)
        assertNull(updated.contentFilter)
        assertTrue(updated.selectedDestinationIds.isEmpty())
        assertNull(updated.snapshot)
        assertNull(updated.queueConfig)
    }
}
