package com.pafoid.skate.mcp

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.operations.OpAttachment
import com.pafoid.skate.engine.assets.serialization.lenientJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

internal fun toolResult(text: String, isError: Boolean, images: List<OpAttachment> = emptyList()) = buildJsonObject {
    putJsonArray("content") {
        add(buildJsonObject { put("type", "text"); put("text", text) })
        images.filter { it.mimeType.startsWith("image/") && it.file.isFile }.forEach { add(imageContent(it)) }
    }
    put("isError", isError)
}

private fun imageContent(image: OpAttachment) = buildJsonObject {
    val bytes = image.file.readBytes()
    val png = image.mimeType == OpAttachment.PNG
    put("type", "image")
    put("data", Base64.getEncoder().encodeToString(if (png) CaptureImages.preview(bytes, MAX_IMAGE_BYTES) else bytes))
    put("mimeType", image.mimeType)
}

internal fun rpcResult(id: JsonElement, result: JsonElement) = rpcReply(id) { put("result", result) }

internal fun rpcError(id: JsonElement, code: Int, message: String) = rpcReply(id) {
    putJsonObject("error") {
        put("code", code)
        put("message", message)
    }
}

private fun rpcReply(id: JsonElement, body: JsonObjectBuilder.() -> Unit): String {
    val reply = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        body()
    }
    return lenientJson.encodeToString(JsonElement.serializer(), reply)
}
