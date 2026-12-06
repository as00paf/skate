package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.Readout
import com.pafoid.skate.engine.net.LoopbackPredictionComponent
import com.pafoid.skate.engine.net.NET_STATE_SIZE
import com.pafoid.skate.engine.net.NetState
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.net.PredictionModel
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.engine.net.PredictionStep
import com.pafoid.skate.engine.net.SERVER_OWNER
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import com.pafoid.skate.engine.ecs.GameObject

/** NET-09: network component inspector fields (runtime readouts, model and object pickers, ranges, translations). */
class NetworkInspectorFieldsTest {

    private fun field(c: Class<*>, f: String) = c.getDeclaredField(f)

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    @Test
    fun RuntimeState_IsReadOnlyReadout() {
        val readouts = listOf(
            NetworkIdentity::class.java to "netId", NetworkIdentity::class.java to "ownerClientId",
            NetState::class.java to "values",
            LoopbackPredictionComponent::class.java to "predictionError", LoopbackPredictionComponent::class.java to "interpolationLag",
        )
        for ((c, f) in readouts) assertTrue(Readouts.isReadout(field(c, f)), "${c.simpleName}.$f")
        assertFalse(field(NetworkIdentity::class.java, "prefabId").isAnnotationPresent(Readout::class.java))
        assertFalse(Readouts.isReadout(field(LoopbackPredictionComponent::class.java, "latencyMs")))
    }

    @Test
    fun RuntimeState_IsNotSavedButPrefabIdIs() {
        val json = Json { encodeDefaults = true }
        val identity = NetworkIdentity(netId = 7, ownerClientId = 3, prefabId = "player")
        val text = json.encodeToString(NetworkIdentity.serializer(), identity)
        assertFalse(text.contains("netId"), text)
        assertFalse(text.contains("ownerClientId"), text)
        val back = json.decodeFromString(NetworkIdentity.serializer(), text)
        assertEquals(0, back.netId)
        assertEquals(SERVER_OWNER, back.ownerClientId)
        assertEquals("player", back.prefabId)

        val state = NetState().also { it.values[0] = 5 }
        val stateText = json.encodeToString(NetState.serializer(), state)
        assertFalse(stateText.contains("values"), stateText)
        assertEquals(NET_STATE_SIZE, json.decodeFromString(NetState.serializer(), stateText).values.size)
    }

    @Test
    fun Readouts_FormatFloatsAndArrays() {
        assertEquals("0.125", Readouts.format(0.125f))
        assertEquals("1, 0, 7", Readouts.format(intArrayOf(1, 0, 7)))
        assertEquals("42", Readouts.format(42))
        assertEquals("-", Readouts.format(null))
    }

    @Test
    fun Loopback_ViewsAreObjectPickersAndModelIdIsAModelPicker() {
        val c = LoopbackPredictionComponent::class.java
        for (f in listOf("serverView", "predictedView", "interpolatedView")) {
            assertTrue(field(c, f).isAnnotationPresent(GameObjectRef::class.java), f)
        }
        assertTrue(PredictionModelRefs.isPredictionModelRef(field(c, "modelId")))
        assertFalse(PredictionModelRefs.isPredictionModelRef(field(c, "serverView")))
    }

    @Test
    fun ModelRef_FlagsOnlyUnregisteredIds() {
        val model = object : PredictionModel {
            override val step = PredictionStep { _, _, _ -> }
            override fun demoInput(view: GameObject, tick: Int) = byteArrayOf()
        }
        PredictionModels.register("net09-b", model)
        PredictionModels.register("net09-a", model)
        val ids = PredictionModels.ids()
        assertTrue(ids.indexOf("net09-a") in 0 until ids.indexOf("net09-b"), "sorted: $ids")
        assertFalse(PredictionModelRefs.isUnknown("net09-a", ids))
        assertFalse(PredictionModelRefs.isUnknown("", ids))
        assertFalse(PredictionModelRefs.isUnknown(null, ids))
        assertTrue(PredictionModelRefs.isUnknown("missing", ids))
    }

    @Test
    fun Loopback_LatencyAndLossAreClampedToTheSessionBounds() {
        val c = LoopbackPredictionComponent::class.java
        val latency = FieldRange.of(field(c, "latencyMs"))
        assertEquals(0, latency.clamp(-5))
        assertEquals(1000, latency.clamp(5000))
        val loss = FieldRange.of(field(c, "lossPercent"))
        assertEquals(0, loss.clamp(-1))
        assertEquals(90, loss.clamp(100))
    }

    @Test
    fun Fields_HaveFrenchLabelsAndTooltips() {
        val en = strings("en")
        val fr = strings("fr")
        val fields = listOf(
            "NetworkIdentity" to listOf("netId", "ownerClientId", "prefabId"),
            "NetState" to listOf("values"),
            "LoopbackPredictionComponent" to listOf("modelId", "latencyMs", "lossPercent", "serverView", "predictedView", "interpolatedView", "predictionError", "interpolationLag"),
        )
        val keys = fields.flatMap { (type, names) -> names.flatMap { n -> listOf("component.$type.$n", "component.$type.$n.tooltip") } } +
            listOf("inspector.readout.readonly", "inspector.prediction_model_ref.pick", "inspector.prediction_model_ref.none",
                "inspector.prediction_model_ref.empty", "inspector.prediction_model_ref.unknown")
        for (key in keys) {
            val e = en.getString(key)
            val f = fr.getString(key)
            assertFalse(e.startsWith("!!"), key)
            assertFalse(f.startsWith("!!"), key)
            if (key.endsWith(".tooltip") || key.startsWith("inspector.")) assertTrue(e != f, "$key is not translated")
        }
    }
}
