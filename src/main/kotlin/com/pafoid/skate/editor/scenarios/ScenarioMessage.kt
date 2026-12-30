package com.pafoid.skate.editor.scenarios

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal sealed interface ScenarioMessage {
    data class Started(val path: String) : ScenarioMessage

    data class Finished(val path: String, val result: OpResult) : ScenarioMessage

    data class Log(val message: String, val level: LogLevel, val source: String) : ScenarioMessage

    data class NotOpened(val reason: String) : ScenarioMessage

    fun toLine(): String {
        val message = this
        val json = buildJsonObject {
            when (message) {
                is Started -> put("started", message.path)
                is Finished -> {
                    put("finished", message.path)
                    when (val result = message.result) {
                        is OpResult.Ok -> put("data", result.data)
                        is OpResult.Failed -> put("error", result.message)
                    }
                }
                is Log -> {
                    put("log", message.message)
                    put("level", message.level.name)
                    put("source", message.source)
                }
                is NotOpened -> put("notOpened", message.reason)
            }
        }
        return PREFIX + ascii(json.toString())
    }

    companion object {
        private const val PREFIX = "@skate-tests "
        private const val LAST_ASCII = '~'

        fun parse(line: String): ScenarioMessage? {
            if (!line.startsWith(PREFIX)) return null
            val parsed = runCatching { Json.parseToJsonElement(line.removePrefix(PREFIX)) }.getOrNull()
            return (parsed as? JsonObject)?.let { json ->
                json.string("started")?.let(::Started)
                    ?: json.string("notOpened")?.let(::NotOpened)
                    ?: json.string("log")?.let { Log(it, level(json), json.string("source").orEmpty()) }
                    ?: json.string("finished")?.let { Finished(it, result(json)) }
            }
        }

        private fun level(json: JsonObject) =
            LogLevel.entries.firstOrNull { it.name == json.string("level") } ?: LogLevel.INFO

        private fun result(json: JsonObject) =
            json.obj("data")?.let { OpResult.Ok(it) } ?: OpResult.Failed(json.string("error").orEmpty())

        private fun ascii(text: String) = buildString(text.length) {
            text.forEach { c -> if (c > LAST_ASCII) append("\\u%04x".format(c.code)) else append(c) }
        }
    }
}
