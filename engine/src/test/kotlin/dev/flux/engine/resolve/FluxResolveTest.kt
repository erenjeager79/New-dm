package dev.flux.engine.resolve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FluxResolveTest {

    @Test
    fun parsesValidContentRangeAndRejectsInvalid() {
        val valid = FluxResolve.parseContentRange("bytes 0-1023/4096")
        assertNotNull(valid)
        assertEquals(0L, valid!!.startInclusive)
        assertEquals(1024L, valid.endExclusive)
        assertEquals(4096L, valid.totalLength)

        assertNull(FluxResolve.parseContentRange("bytes 100-50/200"))
        assertNull(FluxResolve.parseContentRange("bytes 0-200/200"))
        assertNull(FluxResolve.parseContentRange("invalid"))
    }

    @Test
    fun extractsRfc5987AndQuotedFilenames() {
        val star = FluxResolve.extractFileName(
            contentDisposition = "attachment; filename*=UTF-8''release%20notes%20v5.pdf",
            url = "https://example.com/dl?id=1",
            contentType = "application/pdf"
        )
        assertEquals("release notes v5.pdf", star)

        val quoted = FluxResolve.extractFileName(
            contentDisposition = "attachment; filename=\"flux-engine.apk\"",
            url = "https://example.com/dl",
            contentType = "application/vnd.android.package-archive"
        )
        assertEquals("flux-engine.apk", quoted)
    }

    @Test
    fun sanitizesTraversalAndResolvesConflicts() {
        assertEquals("evil.apk", FluxResolve.sanitizeFileName("../../evil.apk"))
        assertEquals(
            "archive (2).zip",
            FluxResolve.resolveConflict("archive.zip", setOf("archive.zip", "archive (1).zip"))
        )
    }

    @Test
    fun detectsHtmlErrorResponses() {
        assertTrue(FluxResolve.isLikelyHtmlPage("text/html; charset=utf-8", null, "https://example.com/file.zip"))
        assertFalse(FluxResolve.isLikelyHtmlPage("application/octet-stream", null, "https://example.com/file.zip"))
        assertFalse(FluxResolve.isLikelyHtmlPage("text/html", "attachment; filename=\"page.html\"", "https://example.com/dl"))
    }

    @Test
    fun redactsSensitiveQueryParameters() {
        val redacted = FluxResolve.redactUrl("https://cdn.example.com/file.bin?X-Amz-Signature=secret123&token=abc&v=1")
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("abc"))
        assertTrue(redacted.contains("X-Amz-Signature=[REDACTED]"))
        assertTrue(redacted.contains("token=[REDACTED]"))
    }
}
