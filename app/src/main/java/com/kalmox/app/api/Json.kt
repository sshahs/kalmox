package com.kalmox.app.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** Lenient accessors: Proxmox mixes numbers, numeric strings and 0/1 booleans. */
val JsonElement?.obj: JsonObject get() = this as? JsonObject ?: JsonObject(emptyMap())
val JsonElement?.arr: List<JsonElement> get() = (this as? JsonArray) ?: emptyList()
val JsonElement?.objList: List<JsonObject> get() = arr.mapNotNull { it as? JsonObject }

val JsonElement?.asStr: String?
    get() = when (this) {
        null, JsonNull -> null
        is JsonPrimitive -> content
        else -> toString()
    }

fun JsonObject.s(key: String): String? = this[key].asStr
fun JsonObject.str(key: String, def: String = ""): String = s(key) ?: def

fun JsonObject.l(key: String): Long? {
    val p = this[key] as? JsonPrimitive ?: return null
    return p.longOrNull ?: p.doubleOrNull?.toLong() ?: p.content.toLongOrNull()
}

fun JsonObject.d(key: String): Double? {
    val p = this[key] as? JsonPrimitive ?: return null
    return p.doubleOrNull ?: p.content.toDoubleOrNull()
}

fun JsonObject.b(key: String): Boolean {
    val p = this[key] as? JsonPrimitive ?: return false
    p.booleanOrNull?.let { return it }
    return (p.longOrNull ?: p.content.toLongOrNull() ?: 0L) != 0L
}

fun JsonObject.o(key: String): JsonObject = this[key].obj
fun JsonObject.a(key: String): List<JsonElement> = this[key].arr
