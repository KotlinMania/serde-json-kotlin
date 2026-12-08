// port-lint: source map.rs
package io.github.kotlinmania.serdejson.map

import io.github.kotlinmania.btree.BTreeMap
import io.github.kotlinmania.indexmap.IndexMap
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.fmt.fmt
import io.github.kotlinmania.rustlang.core.hash.Hasher
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.getMut
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdecore.de.Deserializer
import io.github.kotlinmania.serdecore.de.MapAccess
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdecore.ser.SerializeMap
import io.github.kotlinmania.serdecore.ser.Serializer
import io.github.kotlinmania.serdejson.de.deserializeMap
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.ser.serializeMap
import io.github.kotlinmania.rustlang.alloc.collections.btreemap.Entry as EntryImpl

// A map of String to serdeJson.Value.
//
// By default the map is backed by a [BTreeMap]. Enable the `preserveOrder`
// feature of serdeJson to use [IndexMap] instead.
//
// [IndexMap]: indexmap.IndexMap

public typealias Value = Map<RustAllocString, Value>

/**
 * Represents a JSON key/value type.
 */
public open class Map<K, V>(
    public var map: MapImpl<K, V>,
) {
    public companion object
}

public typealias MapImpl<K, V> = BTreeMap<K, V>

/**
 * Makes a new empty Map.
 */
public fun new(): Map<RustAllocString, Value> = Map(map = MapImpl.new())

/**
 * Makes a new empty Map with the given initial capacity.
 */
public fun withCapacity(capacity: Int): Map<RustAllocString, Value> =
    Map(map = run {
        // does not support withCapacity
        BTreeMap.new()
    })

/**
 * Clears the map, removing all values.
 */
public fun Map<RustAllocString, Value>.clear() {
    this.map.clear()
}

/**
 * Returns a reference to the value corresponding to the key.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 */
public fun <Q> Map<RustAllocString, Value>.get(key: Q): Value? = this.map.get(key)

/**
 * Returns true if the map contains a value for the specified key.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 */
public fun <Q> Map<RustAllocString, Value>.containsKey(key: Q): Boolean = this.map.containsKey(key)

/**
 * Returns a mutable reference to the value corresponding to the key.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 */
public fun <Q> Map<RustAllocString, Value>.getMut(key: Q): Value? = this.map.getMut(key)

/**
 * Returns the key-value pair matching the given key.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 */
public fun <Q> Map<RustAllocString, Value>.getKeyValue(key: Q): Pair<RustAllocString, Value>? = this.map.getKeyValue(key)

/**
 * Inserts a key-value pair into the map.
 *
 * If the map did not have this key present, `None` is returned.
 *
 * If the map did have this key present, the value is updated, and the old
 * value is returned.
 */
public fun Map<RustAllocString, Value>.insert(k: RustAllocString, v: Value): Value? = this.map.insert(k, v)

/**
 * Insert a key-value pair in the map at the given index.
 *
 * If the map did not have this key present, `None` is returned.
 *
 * If the map did have this key present, the key is moved to the new
 * position, the value is updated, and the old value is returned.
 */
public fun Map<RustAllocString, Value>.shiftInsert(index: Int, k: RustAllocString, v: Value): Value? = this.map.shiftInsert(index, k, v)

/**
 * Removes a key from the map, returning the value at the key if the key
 * was previously in the map.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 *
 * If serdeJson's "preserveOrder" is enabled, `.remove(key)` is
 * equivalent to [`swapRemove`][Self.swapRemove], replacing this
 * entry's position with the last element. If you need to preserve the
 * relative order of the keys in the map, use
 * [`shiftRemove`][Self.shiftRemove] instead.
 */
public fun <Q> Map<RustAllocString, Value>.remove(key: Q): Value? = this.swapRemove(key)

/**
 * Removes a key from the map, returning the stored key and value if the
 * key was previously in the map.
 *
 * The key may be any borrowed form of the map's key type, but the ordering
 * on the borrowed form *must* match the ordering on the key type.
 *
 * If serdeJson's "preserveOrder" is enabled, `.removeEntry(key)` is
 * equivalent to [`swapRemoveEntry`][Self.swapRemoveEntry],
 * replacing this entry's position with the last element. If you need to
 * preserve the relative order of the keys in the map, use
 * [`shiftRemoveEntry`][Self.shiftRemoveEntry] instead.
 */
public fun <Q> Map<RustAllocString, Value>.removeEntry(key: Q): Pair<RustAllocString, Value>? = this.swapRemoveEntry(key)

/**
 * Removes and returns the value corresponding to the key from the map.
 *
 * Like [Vec.swapRemove], the entry is removed by swapping it with the
 * last element of the map and popping it off. This perturbs the position
 * of what used to be the last element!
 */
public fun <Q> Map<RustAllocString, Value>.swapRemove(key: Q): Value? = this.map.swapRemove(key)

/**
 * Remove and return the key-value pair.
 *
 * Like [Vec.swapRemove], the entry is removed by swapping it with the
 * last element of the map and popping it off. This perturbs the position
 * of what used to be the last element!
 */
public fun <Q> Map<RustAllocString, Value>.swapRemoveEntry(key: Q): Pair<RustAllocString, Value>? = this.map.swapRemoveEntry(key)

/**
 * Removes and returns the value corresponding to the key from the map.
 *
 * Like [Vec.remove], the entry is removed by shifting all of the
 * elements that follow it, preserving their relative order. This perturbs
 * the index of all of those elements!
 */
public fun <Q> Map<RustAllocString, Value>.shiftRemove(key: Q): Value? = this.map.shiftRemove(key)

/**
 * Remove and return the key-value pair.
 *
 * Like [Vec.remove], the entry is removed by shifting all of the
 * elements that follow it, preserving their relative order. This perturbs
 * the index of all of those elements!
 */
public fun <Q> Map<RustAllocString, Value>.shiftRemoveEntry(key: Q): Pair<RustAllocString, Value>? = this.map.shiftRemoveEntry(key)

/**
 * Moves all elements from other into self, leaving other empty.
 */
public fun Map<RustAllocString, Value>.append(other: Map<RustAllocString, Value>) {
    this.map.extend((other.map).also { other.map = MapImpl.default() })
}

/**
 * Gets the given key's corresponding entry in the map for in-place
 * manipulation.
 */
public fun Map<RustAllocString, Value>.entry(key: RustAllocString): Entry =
    when (val matchVal = this.map.entry(key)) {
        is EntryImpl.Vacant -> {
            val (vacant) = matchVal
            Entry.Vacant(VacantEntry(vacant = vacant))
        }
        is EntryImpl.Occupied -> {
            val (occupied) = matchVal
            Entry.Occupied(OccupiedEntry(occupied = occupied))
        }
    }

/**
 * Returns the number of elements in the map.
 */
public fun Map<RustAllocString, Value>.len(): Int = this.map.len()

/**
 * Returns true if the map contains no elements.
 */
public fun Map<RustAllocString, Value>.isEmpty(): Boolean = this.map.isEmpty()

/**
 * Gets an iterator over the entries of the map.
 */
public fun Map<RustAllocString, Value>.iter(): Iter = Iter(iter = this.map.iter())

/**
 * Gets a mutable iterator over the entries of the map.
 */
public fun Map<RustAllocString, Value>.iterMut(): IterMut = IterMut(iter = this.map.iterMut())

/**
 * Gets an iterator over the keys of the map.
 */
public fun Map<RustAllocString, Value>.keys(): Keys = Keys(iter = this.map.keys())

/**
 * Gets an iterator over the values of the map.
 */
public fun Map<RustAllocString, Value>.values(): Values = Values(iter = this.map.values())

/**
 * Gets an iterator over mutable values of the map.
 */
public fun Map<RustAllocString, Value>.valuesMut(): ValuesMut = ValuesMut(iter = this.map.valuesMut())

/**
 * Gets an iterator over the values of the map.
 */
public fun Map<RustAllocString, Value>.intoValues(): IntoValues = IntoValues(iter = this.map.intoValues())

/**
 * Retains only the elements specified by the predicate.
 *
 * In other words, remove all pairs `(k, v)` such that `f(k, v)`
 * returns `false`.
 */
public fun Map<RustAllocString, Value>.retain(f: (RustAllocString, Value) -> Boolean) {
    this.map.retain(f)
}

/**
 * Sorts this map's entries in-place using `String`s usual ordering.
 *
 * If serdeJson's "preserveOrder" feature is not enabled, this method
 * does no work because all JSON maps are always kept in a sorted state.
 *
 * If serdeJson's "preserveOrder" feature is enabled, this method
 * destroys the original source order or insertion order of this map in
 * favor of an alphanumerical order that matches how a BTreeMap with the
 * same contents would be ordered. This takes **O(n log n + c)** time where
 * _n_ is the length of the map and _c_ is the capacity.
 *
 * Other maps nested within the values of this map are not sorted. If you
 * need the entire data structure to be sorted at all levels, you must also
 * call
 * <code>map.[valuesMut]\().forEach([Value.sortAllObjects])</code>.
 *
 * [valuesMut]: Map.valuesMut
 */
public fun Map<RustAllocString, Value>.sortKeys() {
    this.map.sortUnstableKeys()
}

// clippy bug: https://github.com/rust-lang/rust-clippy/issues/7655
public fun defaultMapStringValue(): Map<RustAllocString, Value> = Map(map = MapImpl.new())

public fun Map<RustAllocString, Value>.clone(): Map<RustAllocString, Value> = Map(map = this.map.clone())

public fun Map<RustAllocString, Value>.cloneFrom(source: Map<RustAllocString, Value>) {
    this.map = source.map
}

public fun Map<RustAllocString, Value>.eq(other: Map<RustAllocString, Value>): Boolean = this.map.eq(other.map)

public fun <H : Hasher> Map<RustAllocString, Value>.hash(state: H) {
    run {
        val kv = Vec.fromIter(this.map)
        kv.sortUnstableBy({ a, b -> a.first.cmp(b.first) })
        (kv).hashCode()
    }
}

/**
 * Access an element of this map. Panics if the given key is not present in the
 * map.
 *
 * ```kotlin
 * when (value) {
 *     is Value.String -> {
 *         val (s) = value as Value.String
 *         s
 *     }
 *     is Value.Array -> {
 *         val (arr) = value as Value.Array
 *         arr[0]
 *     }
 *     is Value.Object -> {
 *         val (map) = value as Value.Object
 *         map["type"]
 *     }
 *     else -> null
 * }
 * ```
 */
public fun <Q> Map<RustAllocString, Value>.index(index: Q): Value = this.map.index(index)

/**
 * Mutably access an element of this map. Panics if the given key is not
 * present in the map.
 *
 * ```kotlin
 * map["key"] = json("value")
 * ```
 */
public fun <Q> Map<RustAllocString, Value>.indexMut(index: Q): Value = (this.map.getMut(index) ?: error("no entry found for key"))

public fun Map<RustAllocString, Value>.fmt(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = this.map.fmt(formatter)

public fun <S> Map<RustAllocString, Value>.serialize(serializer: S): Result<Ok, Error> where S : Serializer {
    var map =
        run {
            val matchVal = serializer.serializeMap(this.size)
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    for ((k, v) in this) {
        run {
            val matchVal1 = map.serializeEntry(k, v)
            when (matchVal1) { is Result.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is Result.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }
    }
    return map.end()
}

public fun <D> deserializeMapStringValue(deserializer: D): Result<Map<RustAllocString, Value>, Error> where D : Deserializer {
    open class Visitor {
        public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("a map"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

        public open fun <E> visitUnit(): Result<Map<RustAllocString, Value>, E> where E : io.github.kotlinmania.serdecore.de.Error = Result.Ok<Map<RustAllocString, Value>, E>(Map.new())

        public open fun <V> visitMap(visitor: V): Result<Map<RustAllocString, Value>, Error> where V : MapAccess {
            val values: Map<RustAllocString, Value> = Map.new()
            while (true) {
                val matchVal1 = run {
                    val matchVal = visitor.nextEntry()
                    when (matchVal) { is Result.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is Result.Err -> {
                        val err = matchVal.errValue()
                        return Result.Result.Err(err)
                    } }
                }
                if (matchVal1 == null) break
                val key = matchVal1.first
                val value1 = matchVal1.second
                values.put(key, value1)
            }
            return Result.Ok<Map<RustAllocString, Value>, Error>(values)
        }
    }
    return deserializer.deserializeMap(Visitor())
}

public fun <T> fromIteratorFromIterMapStringValue(iter: T): Map<RustAllocString, Value> where T : Iterable<Pair<RustAllocString, Value>> = Map(map = FromIterator.fromIter(iter))

public fun <T> Map<RustAllocString, Value>.extend(iter: T) where T : Iterable<Pair<RustAllocString, Value>> {
    this.map.extend(iter)
}

public fun Map<RustAllocString, Value>.intoDeserializer(): Map<RustAllocString, Value> = this

public fun Map<RustAllocString, Value>.intoDeserializerError(): Map<RustAllocString, Value> = this

// /////////////////////////////////////////////////////////////////////////

/**
 * A view into a single entry in a map, which may either be vacant or occupied.
 * This enum is constructed from the [entry] method on [Map].
 *
 * [entry]: Map.entry
 */
public sealed class Entry {
    /**
     * A vacant Entry.
     */
    public data class Vacant(public var value: VacantEntry) : Entry()
    /**
     * An occupied Entry.
     */
    public data class Occupied(public var value: OccupiedEntry) : Entry()

    /**
     * Returns a reference to this entry's key.
     *
     * # Examples
     *
     * ```kotlin
     * import serdejson.Map
     *
     * var map = Map.new()
     * check(map.entry("serde").key() == "serde")
     * ```
     */
    public open fun key(): RustAllocString =
        when (this) {
            is Entry.Vacant -> {
                val (e) = this
                e.key()
            }
            is Entry.Occupied -> {
                val (e1) = this
                e1.key()
            }
        }

    /**
     * Ensures a value is in the entry by inserting the default if empty, and
     * returns a mutable reference to the value in the entry.
     *
     * # Examples
     *
     * ```kotlin
     * import serdejson.Map
     *
     * var map = Map.new()
     * map.entry("serde").orInsert(json(12))
     * check(map["serde"] == 12)
     * ```
     */
    public open fun orInsert(default: Value): Value =
        when (this) {
            is Entry.Vacant -> {
                var (entry) = this
                try {
                    entry.insert(default)
                } finally {
                                    this.value = entry
                }
            }
            is Entry.Occupied -> {
                val (entry1) = this
                entry1.intoMut()
            }
        }

    /**
     * Ensures a value is in the entry by inserting the result of the default
     * function if empty, and returns a mutable reference to the value in the
     * entry.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     *
     * var map = Map.new()
     * map.entry("serde").orInsertWith({ json("hoho") })
     * check(map["serde"] == RustAllocString.from("hoho"))
     * ```
     */
    public open fun orInsertWith(default: () -> Value): Value =
        when (this) {
            is Entry.Vacant -> {
                var (entry) = this
                try {
                    entry.insert(default())
                } finally {
                                    this.value = entry
                }
            }
            is Entry.Occupied -> {
                val (entry1) = this
                entry1.intoMut()
            }
        }

    /**
     * Provides in-place mutable access to an occupied entry before any
     * potential inserts into the map.
     *
     * # Examples
     *
     * ```kotlin
     * import serdejson.Map
     *
     * var map = Map.new()
     * map.entry("serde").andModify({ e -> e = json("rust") }).orInsert(json("cpp"))
     * check(map["serde"] == "cpp")
     * map.entry("serde").andModify({ e -> e = json("rust") }).orInsert(json("cpp"))
     * check(map["serde"] == "rust")
     * ```
     */
    public open fun andModify(f: (Value) -> Unit): Entry =
        when (this) {
            is Entry.Occupied -> {
                val (entry) = this
                f(entry.getMut())
                Entry.Occupied(entry)
            }
            is Entry.Vacant -> {
                val (entry1) = this
                Entry.Vacant(entry1)
            }
        }
}

/**
 * A vacant Entry. It is part of the [Entry] enum.
 */
public open class VacantEntry(
    public var vacant: VacantEntryImpl,
) {
    /**
     * Gets a reference to the key that would be used when inserting a value
     * through the VacantEntry.
     *
     * # Examples
     *
     * ```kotlin
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Vacant -> {
     *         val (vacant) = matchVal
     *         check(vacant.key() == "serde")
     *     }
     *     is Entry.Occupied -> error("unsupported")
     * }
     * ```
     */
    public open fun key(): RustAllocString = this.vacant.key()

    /**
     * Sets the value of the entry with the VacantEntry's key, and returns a
     * mutable reference to it.
     *
     * # Examples
     *
     * ```kotlin
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Vacant -> {
     *         var (vacant) = matchVal
     *         try {
     *             vacant.insert(json("hoho"))
     *         } finally {
     *                         matchVal.value = vacant
     *         }
     *     }
     *     is Entry.Occupied -> error("unsupported")
     * }
     * ```
     */
    public open fun insert(value: Value): Value = this.vacant.insert(value)

    public companion object
}

/**
 * An occupied Entry. It is part of the [Entry] enum.
 */
public open class OccupiedEntry(
    public var occupied: OccupiedEntryImpl,
) {
    /**
     * Gets a reference to the key in the entry.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(12))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         check(occupied.key() == "serde")
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * ```
     */
    public open fun key(): RustAllocString = this.occupied.key()

    /**
     * Gets a reference to the value in the entry.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(12))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         check(occupied.get() == 12)
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * ```
     */
    public open fun get(): Value = this.occupied.get()

    /**
     * Gets a mutable reference to the value in the entry.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(listOf(1, 2, 3)))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         occupied.getMut().asArrayMut().unwrap().push(json(4))
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * check(map["serde"].asArray()!!.len() == 4)
     * ```
     */
    public open fun getMut(): Value = this.occupied.getMut()

    /**
     * Converts the entry into a mutable reference to its value.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(listOf(1, 2, 3)))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         occupied.intoMut().asArrayMut().unwrap().push(json(4))
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * check(map["serde"].asArray()!!.len() == 4)
     * ```
     */
    public open fun intoMut(): Value = this.occupied.intoMut()

    /**
     * Sets the value of the entry with the `OccupiedEntry`s key, and returns
     * the entry's old value.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(12))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         check(occupied.insert(json(13)) == 12)
     *         check(occupied.get() == 13)
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * ```
     */
    public open fun insert(value: Value): Value = this.occupied.insert(value)

    /**
     * Takes the value of the entry out of the map, and returns it.
     *
     * If serdeJson's "preserveOrder" is enabled, `.remove()` is
     * equivalent to [`swapRemove`][Self.swapRemove], replacing this
     * entry's position with the last element. If you need to preserve the
     * relative order of the keys in the map, use
     * [`shiftRemove`][Self.shiftRemove] instead.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(12))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         check(occupied.remove() == 12)
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * ```
     */
    public open fun remove(): Value = this.swapRemove()

    /**
     * Takes the value of the entry out of the map, and returns it.
     *
     * Like [Vec.swapRemove], the entry is removed by swapping it with the
     * last element of the map and popping it off. This perturbs the position
     * of what used to be the last element!
     */
    public open fun swapRemove(): Value = this.occupied.swapRemove()

    /**
     * Takes the value of the entry out of the map, and returns it.
     *
     * Like [Vec.remove], the entry is removed by shifting all of the
     * elements that follow it, preserving their relative order. This perturbs
     * the index of all of those elements!
     */
    public open fun shiftRemove(): Value = this.occupied.shiftRemove()

    /**
     * Removes the entry from the map, returning the stored key and value.
     *
     * If serdeJson's "preserveOrder" is enabled, `.removeEntry()` is
     * equivalent to [`swapRemoveEntry`][Self.swapRemoveEntry],
     * replacing this entry's position with the last element. If you need to
     * preserve the relative order of the keys in the map, use
     * [`shiftRemoveEntry`][Self.shiftRemoveEntry] instead.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     * import serdejson.Map
     * import serdejson.map.Entry
     *
     * var map = Map.new()
     * map.insert(RustAllocString.from("serde"), json(12))
     * when (val matchVal = map.entry("serde")) {
     *     is Entry.Occupied -> {
     *         val (occupied) = matchVal
     *         val (key, value) = occupied.removeEntry()
     *         check(key == "serde")
     *         check(value == 12)
     *     }
     *     is Entry.Vacant -> error("unsupported")
     * }
     * ```
     */
    public open fun removeEntry(): Pair<RustAllocString, Value> = this.swapRemoveEntry()

    /**
     * Removes the entry from the map, returning the stored key and value.
     *
     * Like [Vec.swapRemove], the entry is removed by swapping it with the
     * last element of the map and popping it off. This perturbs the position
     * of what used to be the last element!
     */
    public open fun swapRemoveEntry(): Pair<RustAllocString, Value> = this.occupied.swapRemoveEntry()

    /**
     * Removes the entry from the map, returning the stored key and value.
     *
     * Like [Vec.remove], the entry is removed by shifting all of the
     * elements that follow it, preserving their relative order. This perturbs
     * the index of all of those elements!
     */
    public open fun shiftRemoveEntry(): Pair<RustAllocString, Value> = this.occupied.shiftRemoveEntry()

    public companion object
}

public typealias VacantEntryImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.VacantEntry<RustAllocString, Value>

public typealias OccupiedEntryImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.OccupiedEntry<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////
public fun Map<RustAllocString, Value>.intoIter(): Iter = Iter(iter = this.map.iter())

/**
 * An iterator over a serdeJson.Map's entries.
 */
public open class Iter(
    public var iter: IterImpl,
) : Iterable<Pair<RustAllocString, Value>> {
    override fun iterator(): Iterator<Pair<RustAllocString, Value>> = object : AbstractIterator<Pair<RustAllocString, Value>>() {
        override fun computeNext() {
            when (val v = this@Iter.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun clone(): Iter = Iter(iter)

    public open fun next(): Pair<RustAllocString, Value>? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Pair<RustAllocString, Value>? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object
}

public typealias IterImpl = io.github.kotlinmania.rustlang.alloc.collections.vecdeque.iter.Iter<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * A mutable iterator over a serdeJson.Map's entries.
 */
public open class IterMut(
    public var iter: IterMutImpl,
) : Iterable<Pair<RustAllocString, Value>> {
    override fun iterator(): Iterator<Pair<RustAllocString, Value>> = object : AbstractIterator<Pair<RustAllocString, Value>>() {
        override fun computeNext() {
            when (val v = this@IterMut.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun next(): Pair<RustAllocString, Value>? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Pair<RustAllocString, Value>? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object
}

public typealias IterMutImpl = io.github.kotlinmania.rustlang.alloc.collections.vecdeque.itermut.IterMut<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * An owning iterator over a serdeJson.Map's entries.
 */
public open class IntoIter internal constructor(
    iterCtorArg: IntoIterImpl,
) : Iterable<Pair<RustAllocString, Value>> {
    public var iter: IntoIterImpl = iterCtorArg
        internal set

    override fun iterator(): Iterator<Pair<RustAllocString, Value>> = object : AbstractIterator<Pair<RustAllocString, Value>>() {
        override fun computeNext() {
            when (val v = this@IntoIter.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun next(): Pair<RustAllocString, Value>? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Pair<RustAllocString, Value>? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object {
        public operator fun invoke(
            iter: IntoIterImpl,
        ): IntoIter = IntoIter(
            iterCtorArg = iter,
        )
    }
}

public typealias IntoIterImpl = io.github.kotlinmania.rustlang.alloc.collections.vecdeque.intoiter.IntoIter<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * An iterator over a serdeJson.Map's keys.
 */
public open class Keys(
    public var iter: KeysImpl,
) : Iterable<RustAllocString> {
    override fun iterator(): Iterator<RustAllocString> = object : AbstractIterator<RustAllocString>() {
        override fun computeNext() {
            when (val v = this@Keys.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun clone(): Keys = Keys(iter)

    public open fun next(): RustAllocString? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): RustAllocString? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object
}

public typealias KeysImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.Keys<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * An iterator over a serdeJson.Map's values.
 */
public open class Values(
    public var iter: ValuesImpl,
) : Iterable<Value> {
    override fun iterator(): Iterator<Value> = object : AbstractIterator<Value>() {
        override fun computeNext() {
            when (val v = this@Values.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun clone(): Values = Values(iter)

    public open fun next(): Value? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Value? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object
}

public typealias ValuesImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.Values<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * A mutable iterator over a serdeJson.Map's values.
 */
public open class ValuesMut(
    public var iter: ValuesMutImpl,
) : Iterable<Value> {
    override fun iterator(): Iterator<Value> = object : AbstractIterator<Value>() {
        override fun computeNext() {
            when (val v = this@ValuesMut.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun next(): Value? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Value? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object
}

public typealias ValuesMutImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.ValuesMut<RustAllocString, Value>

// /////////////////////////////////////////////////////////////////////////

/**
 * An owning iterator over a serdeJson.Map's values.
 */
public open class IntoValues internal constructor(
    iterCtorArg: IntoValuesImpl,
) : Iterable<Value> {
    public var iter: IntoValuesImpl = iterCtorArg
        internal set

    override fun iterator(): Iterator<Value> = object : AbstractIterator<Value>() {
        override fun computeNext() {
            when (val v = this@IntoValues.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun next(): Value? = this.iter.next()

    public open fun sizeHint(): Pair<Int, Int?> = this.iter.sizeHint()

    public open fun nextBack(): Value? = this.iter.nextBack()

    public open fun len(): Int = this.iter.len()

    public companion object {
        public operator fun invoke(
            iter: IntoValuesImpl,
        ): IntoValues = IntoValues(
            iterCtorArg = iter,
        )
    }
}

public typealias IntoValuesImpl = io.github.kotlinmania.rustlang.alloc.collections.btreemap.IntoValues<RustAllocString, Value>
