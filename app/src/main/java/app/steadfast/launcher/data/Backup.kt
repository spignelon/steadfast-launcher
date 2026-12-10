package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.Background
import app.steadfast.launcher.model.CardPrefs
import app.steadfast.launcher.model.CardType
import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.model.Task
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.min

/** Everything worth keeping, in one human-readable file. Pictures and imported fonts are not included. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long = 0L,
    val settings: Settings = Settings(),
    val tasks: List<Task> = emptyList(),
    val notes: List<Note> = emptyList(),
) {
    companion object {
        const val FORMAT = "steadfast-backup"
        const val VERSION = 1
    }
}

sealed interface BackupResult {
    data class Ok(val backup: Backup) : BackupResult
    data class Invalid(val reason: String) : BackupResult
}

/** Reading, writing and safely applying backups. Pure, so it is unit tested. */
object BackupCodec {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_PROFILES = 6
    const val MIN_LIMIT = 3
    const val MAX_LIMIT = 30

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(backup: Backup): String = json.encodeToString(Backup.serializer(), backup)

    fun decode(text: String): BackupResult {
        if (text.length > MAX_BYTES) return BackupResult.Invalid("That file is too large to be a Steadfast backup.")
        val backup = try {
            val root = json.parseToJsonElement(text).jsonObject
            if (root["format"]?.jsonPrimitive?.contentOrNull != Backup.FORMAT) return BackupResult.Invalid("That isn't a Steadfast backup file.")
            json.decodeFromString(Backup.serializer(), text)
        } catch (_: Exception) {
            return BackupResult.Invalid("That isn't a Steadfast backup file.")
        }
        if (backup.format != Backup.FORMAT) return BackupResult.Invalid("That isn't a Steadfast backup file.")
        if (backup.version > Backup.VERSION) return BackupResult.Invalid("This backup was made by a newer version of Steadfast. Update the app and try again.")
        return BackupResult.Ok(backup)
    }

    /** Fixes up anything a hand-edited or damaged file could break. */
    fun sanitize(s: Settings): Settings {
        val profiles = s.profiles.distinctBy { it.id }.take(MAX_PROFILES).map { p ->
            val limit = p.limit.coerceIn(MIN_LIMIT, MAX_LIMIT)
            p.copy(name = p.name.trim().take(24).ifBlank { "Profile" }, limit = limit, apps = p.apps.distinctBy { it.key }.take(limit))
        }.ifEmpty { listOf(Profile(id = "personal", name = "Personal")) }
        val active = if (profiles.any { it.id == s.activeProfile }) s.activeProfile else profiles.first().id
        val cards = CardType.entries.map { type -> s.cards.firstOrNull { it.type == type } ?: CardPrefs(type) }
        return s.copy(
            profiles = profiles, activeProfile = active, cards = cards,
            scheduleApplied = null, // let the schedule decide afresh on this device
            home = s.home.copy(listSizeSp = s.home.listSizeSp.coerceIn(12, 60), listSpacingDp = s.home.listSpacingDp.coerceIn(0, 40)),
        )
    }

    /**
     * Builds the settings to save after restoring [backup] over [current].
     * On a fresh install ([freshInstall]) the backup is taken as is. Otherwise no limit can go up, so a restore is never a way around the 7-day lock.
     * Files for pictures and fonts live on this device, so those choices stay as they are here.
     */
    fun merge(current: Settings, backup: Settings, now: Stamp, freshInstall: Boolean): Settings {
        val clean = sanitize(backup)
        val localById = current.profiles.associateBy { it.id }
        val activeLimit = current.profile.limit
        val profiles = clean.profiles.map { b ->
            val local = localById[b.id]
            when {
                freshInstall -> b.copy(lock = LimitLock(changed = now))
                local != null -> b.copy(limit = min(b.limit, local.limit), lock = local.lock, apps = b.apps.take(min(b.limit, local.limit)))
                else -> {
                    val limit = min(b.limit, activeLimit)
                    b.copy(limit = limit, lock = LimitLock(changed = now), apps = b.apps.take(limit))
                }
            }
        }
        val theme = clean.theme.copy(
            hasImage = current.theme.hasImage,
            customFontName = current.theme.customFontName,
            assetRev = current.theme.assetRev + 1,
        ).let {
            it.copy(
                background = if (it.background == Background.IMAGE && !it.hasImage) Background.GRADIENT else it.background,
                font = if (it.font == AppFont.CUSTOM && it.customFontName.isEmpty()) AppFont.SYSTEM else it.font,
            )
        }
        return clean.copy(onboarded = true, profiles = profiles, theme = theme)
    }

    /** Items from the backup that aren't here yet are added; items already here are left alone. */
    fun mergeTasks(current: List<Task>, incoming: List<Task>): List<Task> {
        val have = current.map { it.id }.toSet()
        return current + incoming.filter { it.id !in have }.distinctBy { it.id }
    }

    /** Same ids keep whichever copy was edited last. */
    fun mergeNotes(current: List<Note>, incoming: List<Note>): List<Note> {
        val byId = current.associateBy { it.id }.toMutableMap()
        for (n in incoming.distinctBy { it.id }) {
            val here = byId[n.id]
            if (here == null || n.updated > here.updated) byId[n.id] = n
        }
        val order = current.map { it.id } + incoming.map { it.id }.filter { id -> current.none { it.id == id } }
        return order.distinct().mapNotNull { byId[it] }
    }
}
