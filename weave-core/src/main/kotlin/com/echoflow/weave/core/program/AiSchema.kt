package com.echoflow.weave.core.program

import com.echoflow.weave.core.eval.Coercion
import com.echoflow.weave.core.eval.Formatter
import com.echoflow.weave.core.eval.WBool
import com.echoflow.weave.core.eval.WList
import com.echoflow.weave.core.eval.WNull
import com.echoflow.weave.core.eval.WNum
import com.echoflow.weave.core.eval.WRec
import com.echoflow.weave.core.eval.WStr
import com.echoflow.weave.core.eval.WSym
import com.echoflow.weave.core.eval.WValue
import com.echoflow.weave.core.eval.truthy
import com.echoflow.weave.core.json.TolerantJson

/**
 * Schema description and tolerant JSON parsing for `!ai(..., schema: ...)` responses.
 * Pure Kotlin/JVM so apps can rely on deterministic structured AI outputs without throwing.
 */
object AiSchema {

    /** Turns a Weave `schema` record/list into a concise JSON instruction for the model. */
    fun describe(schema: WValue?): String = when (schema) {
        null, WNull -> ""
        is WRec -> schema.fields.entries.joinToString(", ", "{", "}") { (k, v) -> "\"$k\": ${describeType(v)}" }
        is WList -> "[${schema.items.firstOrNull()?.let { describe(it) } ?: "\"string\""}]"
        else -> describeType(schema)
    }

    private fun describeType(v: WValue): String = when (v) {
        is WStr -> typeHint(v.v)
        is WSym -> typeHint(v.name)
        is WRec -> describe(v)
        is WList -> describe(v)
        else -> "\"string\""
    }

    private fun typeHint(name: String): String = when (name.lowercase()) {
        "num", "number", "int", "float", "double" -> "0"
        "bool", "boolean" -> "true"
        "list", "array" -> "[]"
        "rec", "object", "map" -> "{}"
        else -> "\"string\""
    }

    /** Extracts a JSON object or array from a raw completion (fenced or inline). */
    fun extractJson(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val fence = Regex("""(?s)```(?:json|JSON)?\s*\n(.*?)\n?```""").find(trimmed)?.groupValues?.get(1)?.trim()
        val candidate = fence ?: trimmed
        val start = candidate.indexOfFirst { it == '{' || it == '[' }
        if (start < 0) return null
        val open = candidate[start]
        val close = if (open == '{') '}' else ']'
        var depth = 0
        var inStr = false
        var esc = false
        for (i in start until candidate.length) {
            val c = candidate[i]
            when {
                inStr -> {
                    if (esc) esc = false
                    else if (c == '\\') esc = true
                    else if (c == '"') inStr = false
                }
                c == '"' -> inStr = true
                c == open -> depth++
                c == close -> {
                    depth--
                    if (depth == 0) return candidate.substring(start, i + 1)
                }
            }
        }
        return candidate.substring(start)
    }

    /** Result of structured schema parsing: `error` is non-null when a requested schema could not be parsed. */
    data class ParseResult(val value: WValue, val error: String? = null)

    fun parseChecked(raw: String, schema: WValue?, formatter: Formatter = Formatter()): ParseResult {
        if (schema == null || schema == WNull) return ParseResult(WStr(raw.trim()))
        val jsonText = extractJson(raw) ?: return ParseResult(WNull, "Structured response did not contain JSON")
        val parsed = TolerantJson.parse(jsonText)?.let { toWValue(it) }
            ?: return ParseResult(WNull, "Structured response JSON could not be parsed")
        return ParseResult(coerceToSchema(parsed, schema, Coercion(formatter)))
    }

    /**
     * Parses [raw] according to [schema]. Without a schema returns `WStr(raw.trim())`.
     * With a schema, extracts and parses JSON and coerces matching fields; falls back to
     * `WStr(raw.trim())` if no JSON can be recovered so callers that ignore errors never crash.
     */
    fun parseResponse(raw: String, schema: WValue?, formatter: Formatter = Formatter()): WValue {
        val res = parseChecked(raw, schema, formatter)
        return if (res.error == null) res.value else WStr(raw.trim())
    }

    private fun toWValue(j: TolerantJson.J): WValue = when (j) {
        TolerantJson.JNull -> WNull
        is TolerantJson.JBool -> WBool.of(j.v)
        is TolerantJson.JNum -> WNum.of(j.v)
        is TolerantJson.JStr -> WStr(j.v)
        is TolerantJson.JArr -> WList(j.items.map { toWValue(it) })
        is TolerantJson.JObj -> WRec(LinkedHashMap<String, WValue>().apply {
            j.fields.forEach { (k, v) -> put(k, toWValue(v)) }
        })
    }

    private fun coerceToSchema(value: WValue, schema: WValue, c: Coercion): WValue {
        return when (schema) {
            is WRec -> {
                val rec = value as? WRec ?: return value
                val out = LinkedHashMap<String, WValue>(rec.fields)
                for ((k, spec) in schema.fields) {
                    val cur = rec.fields[k] ?: WNull
                    out[k] = coerceToSchema(cur, spec, c)
                }
                WRec(out)
            }
            is WList -> {
                val itemSpec = schema.items.firstOrNull() ?: return value
                val list = when (value) {
                    is WList -> value.items
                    WNull -> emptyList()
                    else -> listOf(value)
                }
                WList(list.map { coerceToSchema(it, itemSpec, c) })
            }
            is WStr -> coercePrimitive(value, schema.v, c)
            is WSym -> coercePrimitive(value, schema.name, c)
            else -> value
        }
    }

    private fun coercePrimitive(v: WValue, typeName: String, c: Coercion): WValue = when (typeName.lowercase()) {
        "num", "number", "int", "float", "double" -> if (v == WNull) WNull else c.num(v).let { if (it.ok) it.value else v }
        "bool", "boolean" -> if (v == WNull) WBool.FALSE else WBool.of(v.truthy())
        "str", "string" -> if (v == WNull) WStr("") else c.str(v).value
        "list", "array" -> if (v is WList) v else if (v == WNull) WList.EMPTY else WList(listOf(v))
        "rec", "object", "map" -> if (v is WRec) v else WRec(LinkedHashMap())
        else -> v
    }
}
