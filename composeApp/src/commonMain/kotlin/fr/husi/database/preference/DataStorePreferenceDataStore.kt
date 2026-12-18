package fr.husi.database.preference

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

@Suppress("UNCHECKED_CAST")
class DataStorePreferenceDataStore private constructor(
    private val dataStore: DataStore<Preferences>,
) {

    companion object {

        internal const val KEY_BACKUP_VERSION = "__version"
        internal const val BACKUP_VERSION = 2L

        private const val KEY_MIGRATION = "__datastore_migrated_from_room__"

        private const val FIELD_TYPE = "type"
        private const val FIELD_VALUE = "value"

        fun create(dataStore: DataStore<Preferences>): DataStorePreferenceDataStore {
            return DataStorePreferenceDataStore(dataStore)
        }

        fun validateBackupJson(json: JsonObject) {
            val _ = parseBackupEntries(json)
        }

        private fun parseBackupEntries(
            json: JsonObject,
            skipKeys: Set<String> = emptySet(),
        ): List<Pair<Preferences.Key<*>, Any>> {
            val versionElement = json[KEY_BACKUP_VERSION]
            val version = versionElement?.jsonPrimitive?.longOrNull
            if (version != BACKUP_VERSION) {
                throw IllegalArgumentException("Backup version mismatch: $version")
            }

            val entries = mutableListOf<Pair<Preferences.Key<*>, Any>>()
            for ((key, value) in json) {
                if (key == KEY_BACKUP_VERSION || key == KEY_MIGRATION || key in skipKeys) continue

                val holder = value as? JsonObject ?: error("invalid holder of key: $key")
                val typeElement = holder[FIELD_TYPE]?.jsonPrimitive?.intOrNull
                    ?: error("missing type for key: $key")
                val type = ValueType.fromJson(typeElement)
                when (type) {
                    ValueType.BOOLEAN -> {
                        val v = holder[FIELD_VALUE]?.jsonPrimitive?.booleanOrNull ?: false
                        entries.add(Pair(booleanPreferencesKey(key), v))
                    }

                    ValueType.FLOAT -> {
                        val v = holder[FIELD_VALUE]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f
                        entries.add(Pair(floatPreferencesKey(key), v))
                    }

                    ValueType.INT, ValueType.LONG -> {
                        val v = holder[FIELD_VALUE]?.jsonPrimitive?.longOrNull
                        if (v != null) {
                            entries.add(Pair(longPreferencesKey(key), v))
                        }
                    }

                    ValueType.STRING -> {
                        val v = holder[FIELD_VALUE]?.jsonPrimitive?.contentOrNull
                        if (v != null) {
                            entries.add(Pair(stringPreferencesKey(key), v))
                        }
                    }

                    ValueType.STRING_SET -> {
                        val arr = holder[FIELD_VALUE] as? JsonArray
                        val set = buildSet {
                            if (arr != null) {
                                for (element in arr) add(element.jsonPrimitive.content)
                            }
                        }
                        entries.add(Pair(stringSetPreferencesKey(key), set))
                    }
                }
            }
            return entries
        }
    }

    suspend fun <T> readValue(key: Preferences.Key<T>): T? = dataStore.data.first()[key]

    suspend fun <T> writeValue(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    fun <T> valueFlow(key: Preferences.Key<T>): Flow<T?> = dataStore.data.map { it[key] }

    suspend fun <T> updateValue(
        key: Preferences.Key<T>,
        transform: suspend (T?) -> T,
    ) {
        dataStore.edit { it[key] = transform(it[key]) }
    }

    internal suspend fun edit(
        transform: suspend (MutablePreferences) -> Unit,
    ) {
        dataStore.edit(transform)
    }

    fun keysFlow(vararg keys: String, emitInitialState: Boolean = false): Flow<Unit> {
        val keysToWatch = keys.toSet()

        val flow = dataStore.data
            .map { prefs ->
                prefs.asMap()
                    .filter { (key) -> key.name in keysToWatch }
                    .values
                    .toList()
            }
            .distinctUntilChanged()
            .map { }

        return if (emitInitialState) {
            flow
        } else {
            flow.drop(1)
        }
    }

    suspend fun exportToJson(excludeKeys: Set<String> = emptySet()): JsonObject {
        val preferences = dataStore.data.first()
        val map = mutableMapOf<String, JsonElement>()
        map[KEY_BACKUP_VERSION] = JsonPrimitive(BACKUP_VERSION)
        preferences.asMap().forEach { (key, value) ->
            if (key.name == KEY_MIGRATION || key.name in excludeKeys) {
                return@forEach
            }
            map[key.name] = toValueHolder(value)
        }
        return JsonObject(map)
    }

    suspend fun exportToString(): String {
        val preferences = dataStore.data.first()
        return buildString {
            preferences.asMap().forEach { (key, value) ->
                if (key.name == KEY_MIGRATION) return@forEach
                append(key.name)
                append(": ")
                append(value)
                append("\n")
            }
        }
    }

    suspend fun importFromJson(
        json: JsonObject,
        preserveKeys: Set<String> = emptySet(),
    ) {
        val entries = parseBackupEntries(json, skipKeys = preserveKeys)

        dataStore.edit { prefs ->
            val preserved = if (preserveKeys.isEmpty()) {
                emptyMap()
            } else {
                prefs.asMap().filterKeys { it.name in preserveKeys }.toMap()
            }
            prefs.clear()

            for ([key, value] in entries) {
                prefs[key as Preferences.Key<Any>] = value
            }
            for ((key, value) in preserved) {
                prefs[key as Preferences.Key<Any>] = value
            }
        }
    }

    private enum class ValueType(val code: Int) {
        BOOLEAN(0),
        FLOAT(1),
        INT(2),
        LONG(3),
        STRING(4),
        STRING_SET(5);

        companion object {
            fun fromCode(code: Int): ValueType =
                entries.firstOrNull { it.code == code }
                    ?: throw IllegalArgumentException("Unknown ValueHolder type code: $code")

            fun fromJson(any: Any): ValueType = when (any) {
                is Int -> fromCode(any)
                is Number -> fromCode(any.toInt())
                is String -> entries.firstOrNull { it.name == any }
                    ?: throw IllegalArgumentException("Unknown ValueHolder type name: $any")

                else -> throw IllegalArgumentException("Unsupported 'type' field: $any")
            }

            fun inferOf(value: Any): ValueType = when (value) {
                is Boolean -> BOOLEAN
                is Float -> FLOAT
                is Int -> INT
                is Long -> LONG
                is String -> STRING
                is Set<*> -> STRING_SET
                else -> error("Unsupported value type: ${value::class}")
            }
        }
    }

    private fun toValueHolder(value: Any): JsonObject {
        val type = ValueType.inferOf(value)
        val map = mutableMapOf<String, JsonElement>()
        map[FIELD_TYPE] = JsonPrimitive(type.code)
        when (type) {
            ValueType.BOOLEAN -> map[FIELD_VALUE] = JsonPrimitive(value as Boolean)
            ValueType.FLOAT -> map[FIELD_VALUE] = JsonPrimitive((value as Float).toDouble())
            ValueType.INT -> map[FIELD_VALUE] = JsonPrimitive(value as Int)
            ValueType.LONG -> map[FIELD_VALUE] = JsonPrimitive(value as Long)
            ValueType.STRING -> map[FIELD_VALUE] = JsonPrimitive(value as String)
            ValueType.STRING_SET -> {
                map[FIELD_VALUE] = JsonArray((value as Set<*>).map { JsonPrimitive(it as String) })
            }
        }
        return JsonObject(map)
    }

}
