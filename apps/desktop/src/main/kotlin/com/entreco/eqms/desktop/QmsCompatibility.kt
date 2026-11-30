package com.entreco.eqms.desktop

import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Detects a `qms` executable older than this desktop build, instead of showing raw argument errors. */
internal object QmsCompatibility {
    val required = listOf("document.render.style", "document.render-buffer.project", "document.revise")

    /** Returns an actionable message when [required] features are missing; null when compatible or unknown. */
    fun outdatedMessage(executable: String, run: (List<String>) -> ProcessResult): String? {
        val result = try {
            run(listOf("--version", "--json"))
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
        val advertised = try {
            val data = Json.parseToJsonElement(result.output.trim()).jsonObject["data"] as? JsonObject
            (data?.get("capabilities") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
        val missing = required - advertised.toSet()
        if (missing.isEmpty()) return null
        return "The qms executable ($executable) is out of date and lacks: ${missing.joinToString()}. " +
            "Rebuild it with 'cargo build --release -p eqms-cli' or set EQMS_QMS_PATH to a current build, then retry."
    }
}
