package com.nuvio.tv.ui.screens.player.autosync

import com.nuvio.tv.ui.screens.player.SubtitleSyncCue
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The Mentalist S3E7: the Spanish file's offset steps at two act breaks and the reference is SDH. */
class MentalistStepOffsetsTest {
    private val data = javaClass.getResourceAsStream("/autosync/mentalist-s3e07-timings.txt")!!.bufferedReader()
        .readLines().filter { it.isNotBlank() }.associate { line ->
            val (name, cues) = line.split('\t', limit = 2)
            name to cues.split(',').map { c -> c.split('-').let { it[0].toLong() to it[1].toLong() } }
        }

    private fun cues(name: String) = data.getValue(name).map { SubtitleSyncCue(it.first, it.second, "") }

    private val result = AutoSyncStepOffsets.apply(
        AutoSyncTimelineRetimer.retime(
            reference = cues("s3e07-ref"),
            target = cues("s3e07-1953278136"),
            coarseScale = 1.0,
            coarseInterceptMs = 0.0,
            discoverAlignment = true,
            allowAmbiguousDelayOnlyMargin = true,
        )!!.also { assertTrue("the matcher must accept this file", it.confident) },
        cues("s3e07-ref").map { it.startTimeMs },
    )

    private fun assertLine(originalStart: Long, spokenAt: Long) {
        val cue = result.cues.minBy { abs(it.originalStartTimeMs - originalStart) }
        assertTrue("line at $originalStart -> ${cue.startTimeMs}, spoken at $spokenAt", abs(cue.startTimeMs - spokenAt) <= 300)
    }

    @Test
    fun linesLandOnTheirOwnDialogue() {
        assertLine(80_690, 81_820) // "así que su jefe": was held back 1.8 s
        assertLine(670_740, 673_240) // "Señora, tiene una casa": was put on [footsteps approaching] at 671.1
    }

    @Test
    fun sequentialLinesNeverOverlap() {
        val overlaps = result.cues.zipWithNext().filter { (a, b) ->
            a.originalEndTimeMs <= b.originalStartTimeMs && a.endTimeMs > b.startTimeMs
        }
        assertTrue("$overlaps", overlaps.isEmpty())
        assertTrue(result.cues.zipWithNext().none { (a, b) -> a.startTimeMs == b.startTimeMs })
    }

    /** The file parsed at display time can hold other cues than the matched one; they must follow the steps too. */
    @Test
    fun cuesParsedDifferentlyFollowTheSteps() {
        val matched = result.cues.drop(1)
        val bounds = retimedBounds(
            matched.map { SubtitleSyncCue(it.originalStartTimeMs, it.originalEndTimeMs, "") }, result,
        )
        matched.zip(bounds).forEach { (cue, bound) ->
            assertTrue("$cue -> $bound", abs(bound.first - cue.startTimeMs) <= 100)
        }
    }

    @Test
    fun toleranceSeesTheLargestStep() {
        assertTrue("${result.maxAlignmentShiftMs()}", result.maxAlignmentShiftMs() >= 3_500.0)
    }
}
