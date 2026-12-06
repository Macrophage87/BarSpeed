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
 * Export 1.28's further entry: an explosive pull's live peaks, published as
 * `livePeaks` and said after each rep call (owner, 2026-12-04). Pins what
 * the key says, the version log's entry and the cue track's description of
 * the spoken row; `SchemaExportKeySetContractTest` pins the item keys against
 * [LivePeakExport]'s wire names.
 */
class SchemaLivePeaksContractTest {
    private val schema: JsonObject = Json.parseToJsonElement(
        javaClass.getResourceAsStream("/session-export.schema.json")!!.readBytes().decodeToString(),
    ).jsonObject

    private fun setProperty(key: String) = schema.getValue("\$defs").jsonObject.getValue("set").jsonObject
        .getValue("properties").jsonObject.getValue(key).jsonObject

    @Test
    fun `every livePeaks entry carries its rep, its velocity and its unit count`() {
        val items = setProperty("livePeaks").getValue("items").jsonObject
        val required = items.getValue("required").jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(setOf("rep", "peakVel_mps", "units"), required, "the keys every entry carries")
    }

    @Test
    fun `livePeaks says it is a second measurement beside repMetrics, not a copy`() {
        val text = setProperty("livePeaks").getValue("description").jsonPrimitive.content
        listOf(
            "SECOND MEASUREMENT",
            "nothing here reconciles them",
            "under-states the bar's peak",
            "Detailed export only",
            "every set recorded before v0.2.3",
        ).forEach { assertTrue(it in text, "livePeaks does not state: $it") }
    }

    @Test
    fun `the version log carries the further 1_28 entry`() {
        val log = schema.getValue("properties").jsonObject.getValue("schemaVersion").jsonObject
            .getValue("description").jsonPrimitive.content
        val entry = log.substringAfter("FURTHER 1.28 ENTRY (explosive pull live peaks)", missingDelimiterValue = "")
        listOf(
            "livePeaks is ADDED",
            "1.28 is unreleased",
            "DATABASE_VERSION does NOT move",
            "'1150 watts'",
        ).forEach { assertTrue(it in entry, "the further 1.28 entry does not state: $it") }
        assertTrue(
            log.indexOf("FURTHER 1.28 ENTRY") < log.indexOf("1.29 (explosive pull, both sensors)"),
            "a further 1.28 entry, filed before the 1.29 mint",
        )
    }

    @Test
    fun `the cue track names the spoken power row`() {
        val text = setProperty("voiceCues").getValue("description").jsonPrimitive.content
        assertTrue("'1150 watts'" in text && "never a bare number" in text, "voiceCues does not name the power row")
    }
}
