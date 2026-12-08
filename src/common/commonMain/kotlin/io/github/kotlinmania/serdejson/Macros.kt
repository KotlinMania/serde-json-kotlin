// port-lint: source macros.rs
package io.github.kotlinmania.serdejson

private const val JSON_TEMPLATE: String = "jsonInternal(\$(\$json) +)"

private const val JSON_INTERNAL_TEMPLATE: String = "vec[\$(\$elems,) *]"

private const val JSON_INTERNAL_TEMPLATE_1: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal(nullVal)] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_2: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal(trueVal)] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_3: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal(falseVal)] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_4: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal([\$(\$array) *])] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_5: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal({ \$(\$map) * })] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_6: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal(\$next),] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_7: String = "jsonInternal(@array[\$(\$elems,) * jsonInternal(\$last)])"

private const val JSON_INTERNAL_TEMPLATE_8: String = "jsonInternal(@array[\$(\$elems,) *] \$(\$rest) *)"

private const val JSON_INTERNAL_TEMPLATE_9: String = "jsonUnexpected(\$unexpected)"

private const val JSON_INTERNAL_TEMPLATE_11: String = "val unused = \$obj.insert((\$(\$key) +).into(), \$value); jsonInternal(@obj \$obj()(\$(\$rest) *)(\$(\$rest) *));"

private const val JSON_INTERNAL_TEMPLATE_12: String = "jsonUnexpected(\$unexpected);"

private const val JSON_INTERNAL_TEMPLATE_13: String = "val unused = \$obj.insert((\$(\$key) +).into(), \$value);"

private const val JSON_INTERNAL_TEMPLATE_14: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal(nullVal)) \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_15: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal(trueVal)) \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_16: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal(falseVal)) \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_17: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal([\$(\$array) *])) \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_18: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal({ \$(\$map) * })) \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_19: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal(\$value)), \$(\$rest) *);"

private const val JSON_INTERNAL_TEMPLATE_20: String = "jsonInternal(@obj \$obj[\$(\$key) +](jsonInternal(\$value)));"

private const val JSON_INTERNAL_TEMPLATE_21: String = "jsonInternal();"

private const val JSON_INTERNAL_TEMPLATE_22: String = "jsonUnexpected(\$colon);"

private const val JSON_INTERNAL_TEMPLATE_23: String = "jsonUnexpected(\$comma);"

private const val JSON_INTERNAL_TEMPLATE_24: String = "jsonInternal(@obj \$obj(\$key)(: \$(\$rest) *)(: \$(\$rest) *));"

private const val JSON_INTERNAL_TEMPLATE_25: String = "jsonExpectExprComma(\$(\$unexpected) +);"

private const val JSON_INTERNAL_TEMPLATE_26: String = "jsonInternal(@obj \$obj(\$(\$key) * \$tt)(\$(\$rest) *)(\$(\$rest) *));"

private const val JSON_INTERNAL_TEMPLATE_27: String = "Value.Null"

private const val JSON_INTERNAL_TEMPLATE_28: String = "Value.Bool(trueVal)"

private const val JSON_INTERNAL_TEMPLATE_29: String = "Value.Bool(falseVal)"

private const val JSON_INTERNAL_TEMPLATE_30: String = "Value.Array(vec[])"

private const val JSON_INTERNAL_TEMPLATE_31: String = "Value.Array(jsonInternal(@array[] \$(\$tt) +))"

private const val JSON_INTERNAL_TEMPLATE_32: String = "toValue(\$other).unwrap()"

private const val JSON_INTERNAL_VEC_TEMPLATE: String = "vec[\$(\$content) *]"

/**
 * Construct a `serdeJson.Value` from a JSON literal.
 *
 * ```kotlin
 * val value = json("code", 200, "success", true, "payload", "features", "serde", "json", "homepage", nullVal)
 * ```
 *
 * Variables or expressions can be interpolated into the JSON literal. Any type
 * interpolated into an array element or object value must implement Serde's
 * `Serialize` trait, while any type interpolated into an object key must
 * implement `Into<String>`. If the `Serialize` implementation of the
 * interpolated type decides to fail, or if the interpolated type contains a
 * map with non-string keys, the `json` macro will panic.
 *
 * ```kotlin
 * val code = 200
 * val features = Vec.from(listOf("serde", "json"))
 * val value = json("code", code, "success", code, 200, "payload", features, 0, features, 1)
 * ```
 *
 * Trailing commas are allowed inside both arrays and objects.
 *
 * ```kotlin
 * val value = json(listOf("notice", "the", "trailing", "comma -->"))
 * ```
 */

public fun json(json: String = ""): String =
    JSON_TEMPLATE.replace("\$json", json)

public fun jsonInternal(elems: String = "", rest: String = "", array: String = "", map: String = "", next: String = "", last: String = "", unexpected: String = "", obj: String = "", key: String = "", value: String = "", copy: String = "", colon: String = "", comma: String = "", tt: String = "", other: String = "", clause: String = ""): String =
    when {
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && value.isNotEmpty() && unexpected.isNotEmpty() && rest.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_12.replace("\$unexpected", unexpected)
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && array.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$array" to array, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_17) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && map.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$map" to map, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_18) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && value.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$value" to value, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_19) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && rest.isNotEmpty() && comma.isNotEmpty() && copy.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_23.replace("\$comma", comma)
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && tt.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$tt" to tt, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_26) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && value.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$value" to value, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_11) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj nullVal" && obj.isNotEmpty() && key.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_14) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj trueVal" && obj.isNotEmpty() && key.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_15) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj falseVal" && obj.isNotEmpty() && key.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_16) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && value.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$value" to value).fold(JSON_INTERNAL_TEMPLATE_20) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && rest.isNotEmpty() && colon.isNotEmpty() && copy.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_22.replace("\$colon", colon)
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && rest.isNotEmpty() && copy.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_24) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && unexpected.isNotEmpty() && copy.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_25.replace("\$unexpected", unexpected)
        clause == "@array" && elems.isNotEmpty() && array.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$array" to array, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_4) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() && map.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$map" to map, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_5) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() && next.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$next" to next, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_6) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() && unexpected.isNotEmpty() && rest.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_9.replace("\$unexpected", unexpected)
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && value.isNotEmpty() -> arrayOf("\$obj" to obj, "\$key" to key, "\$value" to value).fold(JSON_INTERNAL_TEMPLATE_13) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@obj" && obj.isNotEmpty() && key.isNotEmpty() && copy.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_21
        clause == "@array nullVal" && elems.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_1) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array trueVal" && elems.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_2) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array falseVal" && elems.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_3) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() && last.isNotEmpty() -> arrayOf("\$elems" to elems, "\$last" to last).fold(JSON_INTERNAL_TEMPLATE_7) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() && rest.isNotEmpty() -> arrayOf("\$elems" to elems, "\$rest" to rest).fold(JSON_INTERNAL_TEMPLATE_8) { acc0, (k0, v0) -> acc0.replace(k0, v0) }
        clause == "@array" && elems.isNotEmpty() -> JSON_INTERNAL_TEMPLATE.replace("\$elems", elems)
        clause == "@obj" && obj.isNotEmpty() -> ""
        clause == "nullVal" -> JSON_INTERNAL_TEMPLATE_27
        clause == "trueVal" -> JSON_INTERNAL_TEMPLATE_28
        clause == "falseVal" -> JSON_INTERNAL_TEMPLATE_29
        tt.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_31.replace("\$tt", tt)
        other.isNotEmpty() -> JSON_INTERNAL_TEMPLATE_32.replace("\$other", other)
        else -> JSON_INTERNAL_TEMPLATE_30
    }

public fun jsonInternalVec(content: String = ""): String =
    JSON_INTERNAL_VEC_TEMPLATE.replace("\$content", content)

public const val JSON_UNEXPECTED: String = ""

public fun jsonExpectExprComma(e: String = "", tt: String = ""): String =
    if (e.isEmpty() && tt.isEmpty()) {
        ""
    } else {
        ""
    }
