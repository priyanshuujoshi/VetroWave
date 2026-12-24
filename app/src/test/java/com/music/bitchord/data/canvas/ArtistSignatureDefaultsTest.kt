package com.music.bitchord.data.canvas

import com.music.bitchord.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistSignatureDefaultsTest {

    @Test
    fun `artist signatures enabled by default with velixir endpoint`() {
        assertTrue(AppSettings.signatureApiEnabled.value)
        assertEquals("https://artistsignature.velixir.run", AppSettings.DEFAULT_SIGNATURE_API_URL)
        assertEquals(
            "https://artistsignature.velixir.run",
            AppSettings.signatureApiUrl.value,
        )
        assertEquals(
            "https://artistsignature.velixir.run",
            ArtistSignatureRepository.effectiveBaseUrl(
                enabled = AppSettings.signatureApiEnabled.value,
                baseUrl = AppSettings.signatureApiUrl.value,
            ),
        )
    }

    @Test
    fun `unset preference resolves default url while explicit removal stays blank`() {
        assertEquals(
            "https://artistsignature.velixir.run",
            AppSettings.resolveSignatureApiUrl(hasStoredUrl = false, storedUrl = null),
        )
        assertEquals(
            "",
            AppSettings.resolveSignatureApiUrl(hasStoredUrl = true, storedUrl = ""),
        )
        assertEquals(
            "https://custom.example.com",
            AppSettings.resolveSignatureApiUrl(hasStoredUrl = true, storedUrl = "https://custom.example.com/"),
        )
    }
}
