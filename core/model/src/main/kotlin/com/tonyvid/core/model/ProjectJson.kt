package com.tonyvid.core.model

import kotlinx.serialization.json.Json

/** Reads and writes project files. Unknown fields are ignored so older app versions can open newer files. */
object ProjectJson {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun encode(project: Project): String = json.encodeToString(Project.serializer(), project)

    fun decode(text: String): Project = json.decodeFromString(Project.serializer(), text)
}
