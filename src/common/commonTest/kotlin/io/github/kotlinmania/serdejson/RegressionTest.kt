// port-lint: tests tests/regression.rs
// Upstream tests/compiletest.rs runs trybuild Rust `json!` macro compile-fail UI tests; no Rust proc-macro phase exists in Kotlin.
package io.github.kotlinmania.serdejson

import io.github.kotlinmania.serde.SerdeError
import io.github.kotlinmania.serde.SerdeResult
import io.github.kotlinmania.serdecore.de.BooleanDeserialize
import io.github.kotlinmania.serdecore.de.Deserialize
import io.github.kotlinmania.serdecore.de.Deserializer
import io.github.kotlinmania.serdecore.de.EnumAccess
import io.github.kotlinmania.serdecore.de.F32Deserialize
import io.github.kotlinmania.serdecore.de.I64Deserialize
import io.github.kotlinmania.serdecore.de.MapAccess
import io.github.kotlinmania.serdecore.de.StringDeserialize
import io.github.kotlinmania.serdecore.de.U8Deserialize
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdecore.ser.Serialize
import io.github.kotlinmania.serdecore.ser.Serializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private object IgnoredAnyDeserialize : Deserialize<Unit> {
    private val visitor =
        object : Visitor<Unit> {
            override fun expecting(): String = "any ignored value"

            override fun visitUnit(): SerdeResult<Unit> = SerdeResult.success(Unit)
        }

    override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<Unit> =
        deserializer.deserializeIgnoredAny(visitor)
}

private fun strSerialize(value: String): Serialize =
    object : Serialize {
        override fun <U> serialize(serializer: Serializer<U>): SerdeResult<U> = serializer.serializeStr(value)
    }

private fun f32Serialize(value: Float): Serialize =
    object : Serialize {
        override fun <U> serialize(serializer: Serializer<U>): SerdeResult<U> = serializer.serializeF32(value)
    }

class RegressionTest {
    // ── Upstream tests/regression/issue520.rs ──

    @Test
    fun testIssue520TaggedF32RoundTrip() {
        val tagged =
            object : Serialize {
                override fun <T> serialize(serializer: Serializer<T>): SerdeResult<T> {
                    val map = serializer.serializeMap(2).getOrElse { return SerdeResult.failure(it) }
                    map
                        .serializeEntry(strSerialize("type"), strSerialize("Float"))
                        .getOrElse { return SerdeResult.failure(it) }
                    map
                        .serializeEntry(strSerialize("data"), f32Serialize(159.1f))
                        .getOrElse { return SerdeResult.failure(it) }
                    return map.end()
                }
            }
        val value = toValue(tagged).getOrThrow()
        val dataField = value["data"]
        val roundTripped = fromValue(dataField, F32Deserialize).getOrThrow()
        assertEquals(159.1f, roundTripped)
    }

    // ── Upstream tests/regression/issue795.rs ──

    @Test
    fun testIssue795StructVariantUnconsumedFieldFails() {
        val enumDeserialize =
            object : Deserialize<UByte> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<UByte> {
                    val visitor =
                        object : Visitor<UByte> {
                            override fun expecting(): String = "enum Enum"

                            override fun <A : EnumAccess> visitEnum(access: A): SerdeResult<UByte> {
                                val (_, variant) =
                                    access.variant(IgnoredAnyDeserialize).getOrElse { return SerdeResult.failure(it) }
                                return variant.structVariant(listOf("x"), this)
                            }

                            override fun <A : MapAccess> visitMap(access: A): SerdeResult<UByte> {
                                var x: UByte = 0u
                                val nextKey =
                                    access.nextKey(IgnoredAnyDeserialize).getOrElse { return SerdeResult.failure(it) }
                                if (nextKey != null) {
                                    x = access.nextValue(U8Deserialize).getOrElse { return SerdeResult.failure(it) }
                                }
                                return SerdeResult.success(x)
                            }
                        }
                    return deserializer.deserializeEnum("Enum", listOf("Variant"), visitor)
                }
            }

        val s = """ {"Variant":{"x":0,"y":0}} """
        assertTrue(deserializeFromStr(s, enumDeserialize).isFailure)

        val inner = JsonMap()
        inner.insert("x", Value.Number(JsonNumber.from(0)))
        inner.insert("y", Value.Number(JsonNumber.from(0)))
        val outer = JsonMap()
        outer.insert("Variant", Value.Object(inner))
        assertTrue(fromValue(Value.Object(outer), enumDeserialize).isFailure)
    }

    // ── Upstream tests/regression/issue845.rs ──

    @Test
    fun testIssue845DeserializeIntegerOrString() {
        val intOrString =
            object : Deserialize<Long> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<Long> =
                    deserializer.deserializeAny(
                        object : Visitor<Long> {
                            override fun expecting(): String = "an integer or string"

                            override fun visitU64(v: ULong): SerdeResult<Long> =
                                if (v <= Long.MAX_VALUE.toULong()) {
                                    SerdeResult.success(v.toLong())
                                } else {
                                    SerdeResult.failure(SerdeError.custom("out of range"))
                                }

                            override fun visitI64(v: Long): SerdeResult<Long> = SerdeResult.success(v)

                            override fun visitStr(v: String): SerdeResult<Long> =
                                v.toLongOrNull()?.let { SerdeResult.success(it) }
                                    ?: SerdeResult.failure(SerdeError.custom("invalid integer"))
                        },
                    )
            }
        val structDeserialize =
            object : Deserialize<Long> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<Long> =
                    deserializer.deserializeStruct(
                        "Struct",
                        listOf("i"),
                        object : Visitor<Long> {
                            override fun expecting(): String = "struct Struct"

                            override fun <A : MapAccess> visitMap(access: A): SerdeResult<Long> {
                                var result: Long? = null
                                while (true) {
                                    val key =
                                        access.nextKey(StringDeserialize).getOrElse { return SerdeResult.failure(it) }
                                            ?: break
                                    if (key == "i") {
                                        result =
                                            access.nextValue(intOrString).getOrElse {
                                                return SerdeResult.failure(it)
                                            }
                                    } else {
                                        access.nextValue(IgnoredAnyDeserialize).getOrElse {
                                            return SerdeResult.failure(it)
                                        }
                                    }
                                }
                                return result?.let { SerdeResult.success(it) }
                                    ?: SerdeResult.failure(SerdeError.missingField("i"))
                            }
                        },
                    )
            }

        assertEquals(100L, deserializeFromStr(""" {"i":100} """, structDeserialize).getOrThrow())
        assertEquals(100L, deserializeFromStr(""" {"i":"100"} """, structDeserialize).getOrThrow())
    }

    // ── Upstream tests/regression/issue953.rs ──

    @Test
    fun testIssue953TrailingDotAfterLargeIntegerFails() {
        assertTrue(fromStr("18446744073709551615.").isFailure)
        assertTrue(fromStr("18446744073709551616.").isFailure)
    }

    // ── Upstream tests/regression/issue1004.rs ──
    // Note: without Rust's `arbitrary_precision` Cargo feature, f32 widens to f64 via Value;
    // verify `toValue(5.55f)` preserves the exact f32 bit-rounded finite number.

    @Test
    fun testIssue1004FloatToValueRoundTrip() {
        val f = 5.55f
        val value =
            toValue(
                object : Serialize {
                    override fun <T> serialize(serializer: Serializer<T>): SerdeResult<T> = serializer.serializeF32(f)
                },
            ).getOrThrow()
        assertEquals(f, fromValue(value, F32Deserialize).getOrThrow())
    }

    // ── Audit regression tests for Phase B fixes ──

    @Test
    fun testIgnoreValueMalformedContainersDoNotHang() {
        assertTrue(deserializeFromStr("[,]", IgnoredAnyDeserialize).isFailure)
        assertTrue(deserializeFromStr("[}", IgnoredAnyDeserialize).isFailure)
        assertTrue(deserializeFromStr("{]", IgnoredAnyDeserialize).isFailure)
        assertTrue(deserializeFromStr("[1}", IgnoredAnyDeserialize).isFailure)
        assertTrue(deserializeFromStr("""{"a":1]""", IgnoredAnyDeserialize).isFailure)
        assertTrue(deserializeFromStr("""{"a":[1,{"b":2}], "c":true}""", IgnoredAnyDeserialize).isSuccess)
    }

    @Test
    fun testJsonParserParseValueEnforcesRecursionLimit() {
        val deepArray = "[".repeat(130) + "]".repeat(130)
        val err = JsonParser(deepArray).parseValue().exceptionOrNull()!!
        assertTrue(err.message.contains("recursion limit exceeded"), "Unexpected error: ${err.message}")

        val deepObject = "{\"a\":".repeat(130) + "0" + "}".repeat(130)
        val objErr = JsonParser(deepObject).parseValue().exceptionOrNull()!!
        assertTrue(objErr.message.contains("recursion limit exceeded"), "Unexpected error: ${objErr.message}")
    }

    @Test
    fun testLine2ColumnNumbersAfterNewline() {
        val err = JsonError.custom(fromStr("{\n  \"a\": @\n}").error!!.message)
        assertEquals(2, err.line())
        assertEquals(8, err.column())

        val col1Err = JsonError.custom(fromStr("\n@").error!!.message)
        assertEquals(2, col1Err.line())
        assertEquals(1, col1Err.column())
    }

    @Test
    fun testMapKeyDeserializeBoolPreservesFirstCharAndEmptyKey() {
        val mapBoolDeserialize =
            object : Deserialize<Map<Boolean, Long>> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<Map<Boolean, Long>> =
                    deserializer.deserializeMap(
                        object : Visitor<Map<Boolean, Long>> {
                            override fun expecting(): String = "map with bool keys"

                            override fun <A : MapAccess> visitMap(access: A): SerdeResult<Map<Boolean, Long>> {
                                val out = LinkedHashMap<Boolean, Long>()
                                while (true) {
                                    val key =
                                        access.nextKey(BooleanDeserialize).getOrElse { return SerdeResult.failure(it) }
                                            ?: break
                                    val v =
                                        access.nextValue(I64Deserialize).getOrElse {
                                            return SerdeResult.failure(it)
                                        }
                                    out[key] = v
                                }
                                return SerdeResult.success(out)
                            }
                        },
                    )
            }

        val ok = deserializeFromStr("""{"true":1,"false":2}""", mapBoolDeserialize).getOrThrow()
        assertEquals(mapOf(true to 1L, false to 2L), ok)

        val badKey = deserializeFromStr("""{"xyz":1}""", mapBoolDeserialize).exceptionOrNull()!!
        assertTrue(badKey.message.contains("xyz"), "Expected full key 'xyz' in error: ${badKey.message}")

        val emptyKey = deserializeFromStr("""{"":1}""", mapBoolDeserialize).exceptionOrNull()!!
        assertTrue(emptyKey.message.contains("\"\""), "Expected empty string in error: ${emptyKey.message}")
    }

    @Test
    fun testI128AndU128RangeValidation() {
        val i128Capture =
            object : Deserialize<String> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<String> =
                    deserializer.deserializeI128(
                        object : Visitor<String> {
                            override fun expecting(): String = "i128"

                            override fun visitI128(v: String): SerdeResult<String> = SerdeResult.success(v)
                        },
                    )
            }
        val u128Capture =
            object : Deserialize<String> {
                override fun <D : Deserializer> deserialize(deserializer: D): SerdeResult<String> =
                    deserializer.deserializeU128(
                        object : Visitor<String> {
                            override fun expecting(): String = "u128"

                            override fun visitU128(v: String): SerdeResult<String> = SerdeResult.success(v)
                        },
                    )
            }

        assertEquals(
            "170141183460469231731687303715884105727",
            deserializeFromStr("170141183460469231731687303715884105727", i128Capture).getOrThrow(),
        )
        assertEquals(
            "-170141183460469231731687303715884105728",
            deserializeFromStr("-170141183460469231731687303715884105728", i128Capture).getOrThrow(),
        )
        assertTrue(deserializeFromStr("170141183460469231731687303715884105728", i128Capture).isFailure)
        assertTrue(deserializeFromStr("-170141183460469231731687303715884105729", i128Capture).isFailure)

        assertEquals(
            "340282366920938463463374607431768211455",
            deserializeFromStr("340282366920938463463374607431768211455", u128Capture).getOrThrow(),
        )
        assertTrue(deserializeFromStr("340282366920938463463374607431768211456", u128Capture).isFailure)
        assertTrue(deserializeFromStr("-1", u128Capture).isFailure)
    }

    @Test
    fun testJsonErrorCustomAndIoEquality() {
        assertEquals(JsonError.custom("boom"), JsonError.custom("boom"))
        assertNotEquals(JsonError.custom("boom"), JsonError.custom("other"))
        assertEquals(JsonError.io("disk full"), JsonError.io("disk full"))
        assertNotEquals(JsonError.io("disk full"), JsonError.io("other"))
    }

    @Test
    fun testNumberValueEmitterStrictGrammarAndNegativeZero() {
        fun serializeTokenNumber(raw: String): JsonValueOutcome =
            toValue(
                object : Serialize {
                    override fun <T> serialize(serializer: Serializer<T>): SerdeResult<T> {
                        val s = serializer.serializeStruct(NUMBER_TOKEN, 1).getOrElse { return SerdeResult.failure(it) }
                        s
                            .serializeField(NUMBER_TOKEN, strSerialize(raw))
                            .getOrElse { return SerdeResult.failure(it) }
                        return s.end()
                    }
                },
            )

        assertTrue(serializeTokenNumber("+1").isFailure)
        assertTrue(serializeTokenNumber(" 1 ").isFailure)
        assertTrue(serializeTokenNumber("1.0f").isFailure)
        assertTrue(serializeTokenNumber("1.0d").isFailure)
        assertTrue(serializeTokenNumber("01").isFailure)
        assertTrue(serializeTokenNumber("").isFailure)

        val negZero = serializeTokenNumber("-0").getOrThrow()
        assertTrue(negZero is Value.Number)
        assertFalse(negZero.value.isU64())
        assertTrue(negZero.value.isF64())
        assertEquals("-0.0", negZero.value.toString())
        assertEquals("-0.0", JsonNumber.fromF64(-0.0)!!.toString())
    }
}
