package app.steadfast.launcher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

val AppJson = Json {
    ignoreUnknownKeys = true
    // A value from a newer version (a theme added later) falls back to the default instead of breaking the read.
    coerceInputValues = true
    encodeDefaults = true
}

/** A tiny DataStore wrapper that persists one @Serializable value as a JSON file. */
class JsonStore<T : Any>(
    context: Context,
    name: String,
    private val kSerializer: KSerializer<T>,
    private val default: T,
) {
    private val store: DataStore<T> = DataStoreFactory.create(
        serializer = object : Serializer<T> {
            override val defaultValue: T = default
            override suspend fun readFrom(input: InputStream): T {
                val text = input.readBytes().decodeToString()
                return if (text.isBlank()) default else AppJson.decodeFromString(kSerializer, text)
            }
            override suspend fun writeTo(t: T, output: OutputStream) {
                output.write(AppJson.encodeToString(kSerializer, t).encodeToByteArray())
            }
        },
        corruptionHandler = ReplaceFileCorruptionHandler { default },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        produceFile = { File(context.filesDir, "datastore/$name.json") },
    )

    val data: Flow<T> get() = store.data
    suspend fun update(transform: (T) -> T): T = store.updateData { transform(it) }
}
