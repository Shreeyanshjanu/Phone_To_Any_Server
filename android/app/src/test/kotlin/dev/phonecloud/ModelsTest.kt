package dev.phonecloud

import dev.phonecloud.data.ProjectKind
import dev.phonecloud.data.formatDurationRemaining
import dev.phonecloud.data.formatServerUrls
import dev.phonecloud.data.parseInspectionResult
import dev.phonecloud.data.sanitizeRelativePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelsTest {

    @Test
    fun parseInspectionResult_parsesAllProjectKinds() {
        assertEquals(ProjectKind.FAST_API to "main.py:app", parseInspectionResult("FastAPI|main.py:app"))
        assertEquals(ProjectKind.STATIC to "index.html", parseInspectionResult("Static|index.html"))
        assertEquals(ProjectKind.PYTHON to "script.py", parseInspectionResult("Python|script.py"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun parseInspectionResult_rejectsMalformedInput() {
        parseInspectionResult("FastAPI")
    }

    @Test
    fun sanitizeRelativePath_normalizesAndAcceptsNestedPaths() {
        assertEquals("sub/app.py", sanitizeRelativePath("/sub\\app.py"))
        assertEquals("index.html", sanitizeRelativePath("index.html"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitizeRelativePath_rejectsTraversal() {
        sanitizeRelativePath("../secret.txt")
    }

    @Test(expected = IllegalArgumentException::class)
    fun sanitizeRelativePath_rejectsDriveColon() {
        sanitizeRelativePath("C:/Windows/win.ini")
    }

    @Test
    fun formatDurationRemaining_formatsMinutesAndHours() {
        assertEquals("05:30", formatDurationRemaining(deadlineMs = 330_000L, nowMs = 0L))
        assertEquals("1:01:05", formatDurationRemaining(deadlineMs = 3_665_000L, nowMs = 0L))
        assertEquals("00:00", formatDurationRemaining(deadlineMs = 1000L, nowMs = 5000L))
    }

    @Test
    fun formatServerUrls_handlesLoopbackAndLan() {
        val (localOnly, lanNull) = formatServerUrls("127.0.0.1", 8080, "192.168.1.10")
        assertEquals("http://127.0.0.1:8080", localOnly)
        assertNull(lanNull)

        val (localBoth, lanUrl) = formatServerUrls("0.0.0.0", 9000, "192.168.1.10")
        assertEquals("http://127.0.0.1:9000", localBoth)
        assertEquals("http://192.168.1.10:9000", lanUrl)

        val (noPortLocal, noPortLan) = formatServerUrls("0.0.0.0", 0, "192.168.1.10")
        assertNull(noPortLocal)
        assertNull(noPortLan)
    }
}
