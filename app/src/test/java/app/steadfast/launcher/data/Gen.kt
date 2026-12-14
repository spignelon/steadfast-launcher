package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.GestureAction
import app.steadfast.launcher.model.GestureSettings
import app.steadfast.launcher.model.GestureType
import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Note
import app.steadfast.launcher.model.PendingApp
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp
import kotlin.random.Random

/**
 * Seeded random settings for property tests. The seed is part of every failure message, so a failing case can be replayed
 * by running the same test with the same seed.
 */
class Gen(val seed: Int) {
    val r = Random(seed)
    val day = 24L * 60 * 60 * 1000

    fun app(pool: Int = 12): AppRef {
        val n = r.nextInt(pool)
        return if (r.nextInt(8) == 0) AppRef.shortcut("com.browser", "s$n", 0, "Site $n") else AppRef("pkg$n", "pkg$n.Main", if (r.nextInt(10) == 0) 10L else 0L, "App $n")
    }
    fun appOrNull(): AppRef? = if (r.nextBoolean()) app() else null

    fun stamp(base: Long = 1_700_000_000_000L, boot: Int = r.nextInt(1, 4)): Stamp {
        val wall = base + r.nextLong(0, 30 * day)
        return Stamp(wall, wall - base + 1_000, boot)
    }

    fun profile(id: String): Profile {
        val limit = r.nextInt(BackupCodec.MIN_LIMIT, BackupCodec.MAX_LIMIT + 1)
        val unlimited = r.nextInt(4) == 0
        val apps = List(r.nextInt(0, if (unlimited) 15 else limit + 1)) { app() }.distinctBy { it.key }
        return Profile(id, "Profile $id", apps, limit, unlimited, lock = if (r.nextBoolean()) LimitLock(stamp()) else null)
    }

    fun gesture(): GestureAction = when (r.nextInt(4)) {
        0 -> GestureAction()
        1 -> GestureAction(GestureType.SEARCH)
        else -> GestureAction(GestureType.APP, app())
    }

    fun settings(now: Stamp): Settings {
        val ids = listOf("personal", "work", "trading", "extra").take(r.nextInt(1, 5))
        val profiles = ids.map(::profile)
        val pending = List(r.nextInt(0, 6)) {
            val slot = Slot.entries.random(r)
            PendingApp("p${r.nextInt(1000)}", slot, app(), if (slot == Slot.HOME) ids.random(r) else null, requestedAt = stamp(), waitHours = (2..9).random(r) * 24)
        }.distinctBy { it.id }
        return Settings(
            onboarded = true, profiles = profiles, activeProfile = ids.random(r), pending = pending, addWaitHours = (2..9).random(r) * 24,
            clockApp = appOrNull(), calendarApp = appOrNull(), weatherApp = appOrNull(),
            gestures = GestureSettings(gesture(), gesture(), gesture(), gesture(), gesture()),
        )
    }

    private val chars = "abcXYZ 012 \n\t\"\\/{}[]é漢🙂<>&'"
    fun text(max: Int = 40) = String(CharArray(r.nextInt(0, max)) { chars.random(r) })
    fun note() = Note("n${r.nextInt(100)}", text(20), text(200), r.nextBoolean(), r.nextLong(0, 1_000_000))
}

/** What a person who accepts every request that is ready would end up with (the app never adds anything by itself). */
fun acceptReady(s: app.steadfast.launcher.model.Settings, now: app.steadfast.launcher.model.Stamp): app.steadfast.launcher.model.Settings {
    var out = s
    for (p in s.pending) if (CoolingOffPolicy.isReady(p, now)) out = CoolingOffPolicy.accept(out, p.id, now).first
    return out
}
