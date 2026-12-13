package com.openjarvis.graphify

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openjarvis.graphify.nodes.ContactNode
import com.openjarvis.graphify.nodes.PatternNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnalysisEngineTest {

    private fun testContext(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `repeated task sequences create PatternNode with confidence greater than 0`() = runTest {
        val context = testContext()
        val engine = AnalysisEngine(context)
        val repo = GraphifyRepository(context)
        val now = System.currentTimeMillis()

        repo.logTask("open whatsapp", "success", "groq", 500)
        repo.logTask("call john", "success", "groq", 500)
        repo.logTask("open whatsapp", "success", "groq", 500)
        repo.logTask("call john", "success", "groq", 500)
        repo.logTask("open whatsapp", "success", "groq", 500)
        repo.logTask("call john", "success", "groq", 500)

        engine.analyzeLastTask()

        val patterns = repo.getActivePatterns(now - 7 * 24 * 60 * 60 * 1000L, 0.2f)
        assertTrue("Should have detected at least one pattern", patterns.isNotEmpty())
        assertTrue("Pattern confidence should be > 0", patterns.any { it.confidence > 0f })
    }

    @Test
    fun `confidence decays after 7 days stale`() = runTest {
        val context = testContext()
        val engine = AnalysisEngine(context)
        val repo = GraphifyRepository(context)
        val staleTimestamp = System.currentTimeMillis() - 10 * 24 * 60 * 60 * 1000L

        repo.insertPattern(
            PatternNode(
                sequenceHash = "abc123",
                sequenceString = "test seq",
                occurrenceCount = 3,
                lastSeen = staleTimestamp,
                confidence = 0.9f,
                timeOfDayMask = 0,
                dayOfWeekMask = 0
            )
        )

        engine.decayAllPatterns()

        val patterns = repo.getAllPatterns()
        val decayedPattern = patterns.find { it.sequenceHash == "abc123" }
        assertNotNull("Pattern should still exist after decay", decayedPattern)
        assertTrue("Confidence should decay after 7 days", decayedPattern!!.confidence < 0.9f)
    }

    @Test
    fun `contact lookup by name and phone works`() = runTest {
        val context = testContext()
        val repo = GraphifyRepository(context)

        repo.insertContact(
            ContactNode(
                name = "Ahmed",
                phoneNumber = "+201001234567",
                lastContacted = System.currentTimeMillis(),
                contactCount = 5
            )
        )

        val exactMatch = repo.findContactByName("Ahmed")
        assertNotNull("Exact name match should work", exactMatch)

        val phoneMatch = repo.findContactByName("1234567")
        assertNotNull("Phone number match should work", phoneMatch)
    }
}