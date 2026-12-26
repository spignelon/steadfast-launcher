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
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Stamp
import app.steadfast.launcher.model.Task
import app.steadfast.launcher.model.TimerState
import app.steadfast.launcher.guard.UsageDay
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Everything worth keeping. It is written as `backup.json` inside a .zip that also holds the background picture, the imported
 * font and the imported themes (see [BackupArchive]). Versions up to 2 were this JSON on its own, and still restore.
 */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: Long = 0L,
    val settings: Settings = Settings(),
    val tasks: List<Task> = emptyList(),
    val notes: List<Note> = emptyList(),
    val timer: TimerState? = null,
    /** App time counted today, so that reinstalling doesn't hand a used-up daily limit back. */
    val usage: UsageDay? = null,
) {
    companion object {
        const val FORMAT = "steadfast-backup"
        const val VERSION = 3
    }
}

/** Which of the files a backup carried have been put back in place on this device. */
data class RestoredFiles(val image: Boolean = false, val font: Boolean = false)

sealed interface BackupResult {
    data class Ok(val backup: Backup) : BackupResult
    data class Invalid(val reason: String) : BackupResult
}

/** Reading, writing and safely applying backups. Pure, so it is unit tested. */
object BackupCodec {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_PROFILES = 6
    const val MAX_TIMER_APPS = 500
    const val MAX_APPS = 500
    private const val MAX_DAY_MS = 26L * 60 * 60 * 1000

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
            p.copy(name = p.name.trim().take(24).ifBlank { "Profile" }, apps = p.apps.distinctBy { it.key }.take(MAX_APPS))
        }.ifEmpty { listOf(Profile(id = "personal", name = "Personal")) }
        val active = if (profiles.any { it.id == s.activeProfile }) s.activeProfile else profiles.first().id
        val cards = CardType.entries.map { type -> s.cards.firstOrNull { it.type == type } ?: CardPrefs(type) }
        val ids = profiles.mapTo(HashSet()) { it.id }
        val pending = s.pending
            .filter { it.slot != Slot.HOME || it.profileId in ids }
            .distinctBy { if (it.slot == Slot.HOME) "${it.profileId}|${it.app.key}" else it.slot.name }
            .take(CoolingOffPolicy.MAX_PENDING)
            .map { it.copy(waitHours = CoolingOffPolicy.cleanWaitHours(it.waitHours)) }
        val bedtime = BedtimePolicy.clean(s.bedtime)
        val morning = MorningPolicy.clean(s.morning)
        return s.copy(
            morning = if (MorningPolicy.overlaps(bedtime, morning)) morning.copy(enabled = false) else morning,
            profiles = profiles, activeProfile = active, cards = cards, pending = pending,
            addWaitHours = CoolingOffPolicy.cleanWaitHours(s.addWaitHours),
            scheduleApplied = null, // let the schedule decide afresh on this device
            home = s.home.copy(listSizeSp = s.home.listSizeSp.coerceIn(12, 60), listSpacingDp = s.home.listSpacingDp.coerceIn(0, 40)),
            guard = HomeRulePolicy.clean(LimitPolicy.clean(s.guard.copy(
                dayStartMin = s.guard.dayStartMin.coerceIn(0, 24 * 60 - 1),
                timerX = s.guard.timerX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f,
                timerY = s.guard.timerY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.25f,
                timerPkgs = s.guard.timerPkgs.take(MAX_TIMER_APPS).toSet(),
            ))),
            bedtime = bedtime,
            safeWeb = SafeWebPolicy.clean(s.safeWeb),
        )
    }

    /**
     * Builds the settings to save after restoring [backup] over [current].
     *
     * On a fresh install ([freshInstall]) the backup is taken as is, but anything waiting for its turn starts the wait again,
     * because stamps from another phone mean nothing here. Otherwise a restore can only take access away or keep it:
     * the wait for new apps can't get shorter, and any app the backup would newly put on home or behind a
     * shortcut or gesture becomes a request that has to wait the full delay. So a restore is never a way around it.
     * The background picture and imported font are files: they count as present when [restored] says the backup's copy
     * was put in place, and otherwise stay as they are on this device.
     */
    fun merge(current: Settings, backup: Settings, now: Stamp, freshInstall: Boolean, restored: RestoredFiles = RestoredFiles()): Settings {
        val clean = sanitize(SettingsMigration.migrate(backup))
        val theme = clean.theme.copy(
            hasImage = restored.image || current.theme.hasImage,
            customFontName = if (restored.font) clean.theme.customFontName.ifEmpty { "Your font" } else current.theme.customFontName,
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
                pending = clean.pending.map { it.copy(requestedAt = now, notified = false) },
                guard = HomeRulePolicy.restart(LimitPolicy.restart(clean.guard, now), now),
                // Safe web comes back as it was, waits start again from now, and Strict is the device's own state, not a file's.
                safeWeb = clean.safeWeb.copy(strict = false, pending = clean.safeWeb.pending.map { it.copy(requestedAt = now) }),
            )
        }

        val localById = current.profiles.associateBy { it.id }
        val waitHours = maxOf(current.addWaitHours, clean.addWaitHours) // a restore can only make the wait longer
        val requests = mutableListOf<PendingApp>()
        fun ask(slot: Slot, app: AppRef, profileId: String?) {
            requests += PendingApp(java.util.UUID.randomUUID().toString(), slot, app, profileId, requestedAt = now, waitHours = waitHours)
        }

        val profiles = clean.profiles.map { b ->
            val local = localById[b.id]
            if (local == null) {
                // A profile this device doesn't have: it comes back empty, and its apps wait their turn.
                b.copy(apps = emptyList()).also { b.apps.take(CoolingOffPolicy.MAX_PENDING).forEach { a -> ask(Slot.HOME, a, b.id) } }
            } else {
                // Apps the backup has that this profile already has are kept; the others have to wait their turn.
                val localKeys = local.apps.mapTo(HashSet()) { it.key }
                b.apps.filter { it.key !in localKeys }.forEach { a -> ask(Slot.HOME, a, b.id) }
                b.copy(apps = b.apps.filter { it.key in localKeys })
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
            pending = CoolingOffPolicy.request(pending, r.slot, r.app, r.profileId, now, r.id, waitHours)
        }
        // The guard can only get stricter through a restore: it can be switched on, never off, and hand-offs can't be switched on.
        val limits = LimitPolicy.merge(current.guard, clean.guard)
        val guard = HomeRulePolicy.merge(current.guard, clean.guard, clean.guard.copy(
            allowHandoffs = current.guard.allowHandoffs && clean.guard.allowHandoffs,
            // Daily limits only ever get stricter through a restore.
            limits = limits.limits, pendingLimits = limits.pendingLimits, limitWaitHours = limits.limitWaitHours,
        ))
        // Bedtime that is already on here is kept exactly as it is (a restore can't shorten or end it); otherwise the backup's applies.
        var bedtime = if (current.bedtime.enabled) current.bedtime else clean.bedtime
        // The same for the morning lock. The two may never overlap, so the one that is new here gives way.
        var morning = if (current.morning.enabled) current.morning else clean.morning
        if (MorningPolicy.overlaps(bedtime, morning)) {
            if (current.morning.enabled) bedtime = current.bedtime else morning = current.morning
        }
        // Safe web that is already on here is kept exactly as it is. Otherwise the backup's applies, but without its waiting requests
        // (their clocks belong to another phone) and without Strict (that is the device's own state, not something a file can set).
        val safeWeb = if (current.safeWeb.enabled) current.safeWeb else clean.safeWeb.copy(pending = emptyList(), strict = false)
        return clean.copy(
            onboarded = true, profiles = profiles, theme = theme, gestures = gestures, guard = guard, bedtime = bedtime, morning = morning, safeWeb = safeWeb,
            clockApp = clock, calendarApp = calendar, weatherApp = weather, pending = pending, addWaitHours = waitHours,
        )
    }

    /**
     * Today's app time after a restore: for each app the larger of what this phone and the backup counted, so a restore never
     * gives time back. Counts from any other day than [todayStart] are ignored.
     */
    fun mergeUsage(current: UsageDay, backup: UsageDay?, todayStart: Long): UsageDay {
        val theirs = backup?.takeIf { it.dayStart == todayStart }?.ms.orEmpty().filterValues { it in 1..MAX_DAY_MS }
        if (theirs.isEmpty()) return current
        val mine = if (current.dayStart == todayStart) current.ms else emptyMap()
        return UsageDay(todayStart, (mine.keys + theirs.keys).associateWith { maxOf(mine[it] ?: 0L, theirs[it] ?: 0L) })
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
