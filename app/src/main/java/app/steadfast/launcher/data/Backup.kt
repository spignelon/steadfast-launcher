package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppFont
import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureSettings
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Slot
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
        const val VERSION = 2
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
    const val MAX_TIMER_APPS = 500

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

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
        val ids = profiles.mapTo(HashSet()) { it.id }
        val pending = s.pending
            .filter { it.slot != Slot.HOME || it.profileId in ids }
            .distinctBy { if (it.slot == Slot.HOME) "${it.profileId}|${it.app.key}" else it.slot.name }
            .take(CoolingOffPolicy.MAX_PENDING)
        return s.copy(
            profiles = profiles, activeProfile = active, cards = cards, pending = pending,
            scheduleApplied = null, // let the schedule decide afresh on this device
            home = s.home.copy(listSizeSp = s.home.listSizeSp.coerceIn(12, 60), listSpacingDp = s.home.listSpacingDp.coerceIn(0, 40)),
            guard = s.guard.copy(
                dayStartMin = s.guard.dayStartMin.coerceIn(0, 24 * 60 - 1),
                timerX = s.guard.timerX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f,
                timerY = s.guard.timerY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.25f,
                timerPkgs = s.guard.timerPkgs.take(MAX_TIMER_APPS).toSet(),
            ),
            bedtime = BedtimePolicy.clean(s.bedtime),
            safeWeb = SafeWebPolicy.clean(s.safeWeb),
        )
    }

    /**
     * Builds the settings to save after restoring [backup] over [current].
     *
     * On a fresh install ([freshInstall]) the backup is taken as is, but anything waiting out its 7 + 3 days starts again,
     * because stamps from another phone mean nothing here. Otherwise a restore can only take access away or keep it:
     * no limit goes up, "no count" can't be switched on, and any app the backup would newly put on home or behind a
     * shortcut or gesture becomes a request that has to wait the full delay. So a restore is never a way around it.
     * Files for pictures and fonts live on this device, so those choices stay as they are here.
     */
    fun merge(current: Settings, backup: Settings, now: Stamp, freshInstall: Boolean): Settings {
        val clean = sanitize(SettingsMigration.migrate(backup))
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
        if (freshInstall) {
            return clean.copy(
                onboarded = true, theme = theme,
                profiles = clean.profiles.map { it.copy(lock = LimitLock(changed = now)) },
                pending = clean.pending.map { it.copy(requestedAt = now, confirmedAt = null) },
                // Safe web comes back as it was, waits start again from now, and Strict is the device's own state, not a file's.
                safeWeb = clean.safeWeb.copy(strict = false, pending = clean.safeWeb.pending.map { it.copy(requestedAt = now) }),
            )
        }

        val localById = current.profiles.associateBy { it.id }
        val requests = mutableListOf<PendingApp>()
        fun ask(slot: Slot, app: AppRef, profileId: String?) {
            requests += PendingApp(java.util.UUID.randomUUID().toString(), slot, app, profileId, requestedAt = now)
        }

        val profiles = clean.profiles.map { b ->
            val local = localById[b.id]
            if (local == null) {
                // A profile this device doesn't have: it comes back empty, and its apps wait their turn.
                val limit = min(b.limit, current.profile.limit)
                val unlimitedOk = b.unlimited && current.profile.unlimited
                b.copy(limit = limit, unlimited = unlimitedOk, lock = LimitLock(changed = now), apps = emptyList()).also {
                    b.apps.take(if (unlimitedOk) CoolingOffPolicy.MAX_PENDING else limit).forEach { a -> ask(Slot.HOME, a, b.id) }
                }
            } else {
                val localKeys = local.apps.mapTo(HashSet()) { it.key }
                val limit = if (local.unlimited && b.unlimited) local.limit else if (local.unlimited) b.limit else min(b.limit, local.limit)
                val unlimited = local.unlimited && b.unlimited
                val kept = b.apps.filter { it.key in localKeys }.let { if (unlimited) it else it.take(limit) }
                // Apps the backup has on home that aren't here are requests, as long as they'd fit.
                val room = if (unlimited) Int.MAX_VALUE else limit - kept.size
                b.apps.filter { it.key !in localKeys }.take(maxOf(room, 0)).forEach { a -> ask(Slot.HOME, a, b.id) }
                b.copy(limit = limit, unlimited = unlimited, lock = local.lock, apps = kept)
            }
        }

        fun shortcut(slot: Slot, now_: AppRef?, wanted: AppRef?): AppRef? = when {
            wanted == null || wanted.key == now_?.key -> wanted
            else -> { ask(slot, wanted, null); now_ }
        }
        val cg = current.gestures
        val bg = clean.gestures
        fun gesture(slot: Slot, cur: GestureAction, wanted: GestureAction): GestureAction =
            if (wanted.type != GestureType.APP) wanted
            else if (wanted.app != null && wanted.app.key == cur.app?.key && cur.type == GestureType.APP) wanted
            else { wanted.app?.let { ask(slot, it, null) }; if (cur.type == GestureType.APP) cur else GestureAction() }
        val clock = shortcut(Slot.CLOCK, current.clockApp, clean.clockApp)
        val calendar = shortcut(Slot.CALENDAR, current.calendarApp, clean.calendarApp)
        val weather = shortcut(Slot.WEATHER, current.weatherApp, clean.weatherApp)
        val gestures = GestureSettings(
            swipeUp = gesture(Slot.SWIPE_UP, cg.swipeUp, bg.swipeUp),
            swipeDown = gesture(Slot.SWIPE_DOWN, cg.swipeDown, bg.swipeDown),
            swipeLeft = gesture(Slot.SWIPE_LEFT, cg.swipeLeft, bg.swipeLeft),
            swipeRight = gesture(Slot.SWIPE_RIGHT, cg.swipeRight, bg.swipeRight),
            doubleTap = gesture(Slot.DOUBLE_TAP, cg.doubleTap, bg.doubleTap),
        )

        // Requests already waiting on this device stay exactly as they are; new ones join them.
        val ids = profiles.mapTo(HashSet()) { it.id }
        var pending = current.pending.filter { it.slot != Slot.HOME || it.profileId in ids }
        for (r in requests) {
            if (pending.size >= CoolingOffPolicy.MAX_PENDING) break
            // A shortcut or gesture slot holds one request. One already waiting here is left alone, not replaced (that would restart its wait).
            if (r.slot != Slot.HOME && pending.any { it.slot == r.slot }) continue
            pending = CoolingOffPolicy.request(pending, r.slot, r.app, r.profileId, now, r.id)
        }
        // The guard can only get stricter through a restore: it can be switched on, never off, and hand-offs can't be switched on.
        val guard = clean.guard.copy(
            closeOthers = current.guard.closeOthers || clean.guard.closeOthers,
            allowHandoffs = current.guard.allowHandoffs && clean.guard.allowHandoffs,
        )
        // Bedtime that is already on here is kept exactly as it is (a restore can't shorten or end it); otherwise the backup's applies.
        val bedtime = if (current.bedtime.enabled) current.bedtime else clean.bedtime
        // Safe web that is already on here is kept exactly as it is. Otherwise the backup's applies, but without its waiting requests
        // (their clocks belong to another phone) and without Strict (that is the device's own state, not something a file can set).
        val safeWeb = if (current.safeWeb.enabled) current.safeWeb else clean.safeWeb.copy(pending = emptyList(), strict = false)
        return clean.copy(
            onboarded = true, profiles = profiles, theme = theme, gestures = gestures, guard = guard, bedtime = bedtime, safeWeb = safeWeb,
            clockApp = clock, calendarApp = calendar, weatherApp = weather, pending = pending,
        )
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
