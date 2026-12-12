package app.steadfast.launcher.data

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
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
                if (text.isBlank()) return default
                // A file DataStore can't read (cut short, or written by a newer version with a different shape) has to be reported
                // as corruption. Any other exception would escape the corruption handler and make every read, and so every start, fail.
                return try {
                    AppJson.decodeFromString(kSerializer, text)
                } catch (e: SerializationException) {
                    throw CorruptionException("Unreadable $name", e)
                } catch (e: IllegalArgumentException) {
                    throw CorruptionException("Unreadable $name", e)
                }
            }
            override suspend fun writeTo(t: T, output: OutputStream) {
                output.write(AppJson.encodeToString(kSerializer, t).encodeToByteArray())
            }
        },
        corruptionHandler = ReplaceFileCorruptionHandler {
            // Keep the unreadable file next to it, so nothing is lost for good.
            runCatching { File(context.filesDir, "datastore/$name.json").copyTo(File(context.filesDir, "datastore/$name.corrupt.json"), overwrite = true) }
            default
        },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        produceFile = { File(context.filesDir, "datastore/$name.json") },
    )

    val data: Flow<T> get() = store.data
    suspend fun update(transform: (T) -> T): T = store.updateData { transform(it) }
}
