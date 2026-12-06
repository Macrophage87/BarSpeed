package com.macrophage.barspeed.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Export 1.28, a further entry before it ships: from v0.2.3 an explosive pull
 * the sensor counts -- an explosive lift that starts with its concentric
 * ([ExerciseDef.isExplosivePull]) -- is counted live by the drive-impulse
 * detector (`LiveCounterPolicy`'s explosive-pull row), not the full-cycle
 * one, which called nothing on the owner's 2026-12-04 clean pulls. No key
 * moves; the descriptions a reader weighs `sensor` counts by do, in the
 * published schema and in `PLAN_PROMPT`.
 *
 * WHERE 3, 3, 2, 3 AND 3 COME FROM: the owner's 2026-12-04 capture replayed
 * through v0.2.3's counter on the analysed unit. That was done outside the
 * repository when this entry was written; the capture was enrolled after
 * v0.2.3 was cut, and `CleanPullFieldTest` pins the figure as the analysed unit's
 * own count (role b alone). This pins the prose.
 */
class SchemaExplosivePullCountContractTest {
    private val schema: JsonObject = Json.parseToJsonElement(
        javaClass.getResourceAsStream("/session-export.schema.json")!!.readBytes().decodeToString(),
    ).jsonObject

    private fun setKey(key: String) = schema.getValue("\$defs").jsonObject.getValue("set").jsonObject
        .getValue("properties").jsonObject.getValue(key).jsonObject
        .getValue("description").jsonPrimitive.content

    private val prompt: String =
        checkNotNull(
            javaClass.getResourceAsStream("/kotlin/com/macrophage/barspeed/ui/screens/GuideScreen.kt"),
        ) { "GuideScreen.kt is not on the test classpath - see the include filter in core/model/build.gradle.kts" }
            .readBytes().decodeToString()

    @Test
    fun `the 1_28 entry states the explosive pull's detector`() {
        val log = schema.getValue("properties").jsonObject.getValue("schemaVersion").jsonObject
            .getValue("description").jsonPrimitive.content
        val entry = log.substringAfter("1.28 (squat lockout count)")
        listOf(
            "an EXPLOSIVE PULL by a DRIVE-IMPULSE detector",
            "starts with its concentric",
            "called nothing on the owner's 2026-12-04 clean pulls",
            "3, 3, 2, 3 and 3",
        ).forEach { assertTrue(it in entry, "the 1.28 entry does not state: $it") }
    }

    /** repsSource and the prompt's copy both say an explosive pull is counted on impulse, and since when. */
    @Test
    fun `both copies of the reading key say an explosive pull is counted on impulse from v0_2_3`() {
        mapOf("the published schema" to setKey("repsSource"), "the plan prompt" to prompt).forEach { (name, text) ->
            listOf(
                "explosive pull",
                "v0.2.3",
                "drive-impulse detector",
                "starts with its concentric",
                "at the brake straight after the pull",
                "every other lift but an explosive pull",
                "3, 3, 2, 3 and 3",
                "three a set",
                "missed one pull of set 3",
            ).forEach { assertTrue(it.lowercase() in text.lowercase(), "$name does not state: $it") }
        }
    }

    /** liveReps and countTrusted name the explosive pull's detector beside the others. */
    @Test
    fun `liveReps and countTrusted name the explosive pull's detector`() {
        assertTrue("An EXPLOSIVE PULL recorded by v0.2.3 or later" in setKey("liveReps"), "liveReps")
        assertTrue(
            "on an explosive pull the drive-impulse detector again from v0.2.3" in setKey("countTrusted"),
            "countTrusted",
        )
        assertTrue("on my explosive pulls the drive-impulse detector again from v0.2.3" in prompt, "the prompt")
    }
}
