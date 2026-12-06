package com.macrophage.barspeed.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Export 1.29, minted here: from v0.2.4 an explosive pull the sensor counts,
 * on a bar carrying two sensors with no inversion declared, is counted live
 * from both (`LiveCounterPolicy.countsBothUnits`, `ExplosivePullCounter`).
 * No key moves; the descriptions a reader weighs `sensor` counts by do, in
 * the published schema and in `PLAN_PROMPT`.
 *
 * Holds the tip literal, which moves at every mint, and the example's
 * version. WHERE THE FIGURES COME FROM, because `:core:model` cannot see
 * `:core:dsp`'s corpus: 3, 3, 3, 3 and 3, 3, 3, 2, 3 and 3 and 3, 3, 3, 2
 * and 1 are `CleanPullFieldTest`'s.
 */
class SchemaTwoSensorPullContractTest {
    private fun document(name: String): JsonObject = Json.parseToJsonElement(
        javaClass.getResourceAsStream("/$name")!!.readBytes().decodeToString(),
    ).jsonObject

    private val schema = document("session-export.schema.json")

    private fun properties() = schema.getValue("properties").jsonObject

    private fun setKey(key: String) = schema.getValue("\$defs").jsonObject.getValue("set").jsonObject
        .getValue("properties").jsonObject.getValue(key).jsonObject
        .getValue("description").jsonPrimitive.content

    private val prompt: String =
        checkNotNull(
            javaClass.getResourceAsStream("/kotlin/com/macrophage/barspeed/ui/screens/GuideScreen.kt"),
        ) { "GuideScreen.kt is not on the test classpath - see the include filter in core/model/build.gradle.kts" }
            .readBytes().decodeToString()
            .substringAfter("val PLAN_PROMPT =", missingDelimiterValue = "")
            .substringBefore("\"\"\".trimIndent()", missingDelimiterValue = "")
            .also { check(it.isNotBlank()) { "the PLAN_PROMPT literal was not found in GuideScreen.kt" } }

    @Test
    fun `the exporter writes 1_29, which the schema and the example carry, and 1_28 is still readable`() {
        val enum = properties().getValue("schemaVersion").jsonObject.getValue("enum").jsonArray
            .map { it.jsonPrimitive.content }
        assertEquals("1.29", SessionExport.SCHEMA_VERSION, "the version the exporter writes")
        assertTrue("1.29" in enum, "the published schema rejects the version the exporter writes")
        assertTrue("1.28" in SessionExport.SUPPORTED_SCHEMA_VERSIONS, "1.28, shipped in v0.2.3, left the accepted set")
        assertEquals(SessionExport.SUPPORTED_SCHEMA_VERSIONS, enum.toSet(), "the accepted versions drifted")
        assertEquals(
            "1.29",
            document("examples/session-export.example.json").getValue("schemaVersion").jsonPrimitive.content,
            "the example declares a version other than the tip",
        )
    }

    @Test
    fun `the version log files 1_29 once and states what moved and what did not`() {
        val log = properties().getValue("schemaVersion").jsonObject.getValue("description").jsonPrimitive.content
        val marker = "1.29 (explosive pull, both sensors)"
        assertEquals(1, Regex(Regex.escape(marker)).findAll(log).count(), "the 1.29 entry is not filed once")
        assertTrue(log.indexOf("FURTHER 1.28 ENTRY") < log.indexOf(marker), "filed after every 1.28 entry")
        val entry = log.substringAfter(marker)
        listOf(
            "MINTS NO KEY",
            "from BOTH",
            "within 1 s",
            "3, 3, 3, 3 and 3",
            "3, 3, 2, 3 and 3",
            "3, 3, 3, 2 and 1",
            "A MINT AND NOT A FURTHER 1.28 ENTRY",
            "NOT RETROACTIVE",
            "DATABASE_VERSION does NOT move",
            "within 0.65 s of the bar's free fall",
            "3, 5, 4, 4 and 4",
            "a barbell's explosive pull",
            "kettlebell, kb, dumbbell or db",
            "counted as in 1.28, from one sensor with no landing rule",
        ).forEach { assertTrue(it in entry, "the 1.29 entry does not state: $it") }
    }

    /** repsSource and the prompt's copy both say an explosive pull is counted from both sensors, and since when. */
    @Test
    fun `both copies of the reading key say an explosive pull counts from both sensors from v0_2_4`() {
        mapOf("the published schema" to setKey("repsSource"), "the plan prompt" to prompt).forEach { (name, text) ->
            listOf(
                "v0.2.4",
                "1.29",
                "two sensors",
                "no inversion",
                "runs on BOTH",
                "within 1 s",
                "3 on all five sets",
                "3, 3, 2, 3 and 3",
                "3, 3, 3, 2 and 1",
                "A spurious call on either sensor is a spurious rep",
                "A LANDING IS NOT A REP",
                "within 0.65 s of the bar's free fall",
                "3, 5, 4, 4 and 4",
                "on a barbell's pull",
                "kettlebell, kb, dumbbell or db",
                "counted as in 1.28, from one sensor with no landing rule",
            ).forEach { assertTrue(it.lowercase() in text.lowercase(), "$name does not state: $it") }
        }
    }

    @Test
    fun `liveReps says an explosive pull counts on both sensors from v0_2_4`() {
        assertTrue("from v0.2.4 (1.29), with two sensors on the bar" in setKey("liveReps"), "liveReps")
        assertTrue("a barbell's pull only" in setKey("liveReps"), "liveReps: other pulls on one sensor")
    }
}
