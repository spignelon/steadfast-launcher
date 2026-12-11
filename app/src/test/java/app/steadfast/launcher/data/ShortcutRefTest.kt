package app.steadfast.launcher.data

import app.steadfast.launcher.model.AppRef
import app.steadfast.launcher.model.LimitLock
import app.steadfast.launcher.model.Profile
import app.steadfast.launcher.model.Settings
import app.steadfast.launcher.model.Slot
import app.steadfast.launcher.model.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pinned shortcut (a web app from a browser) is stored as an AppRef so every rule that keys by AppRef.key applies to it. */
class ShortcutRefTest {
    private val now = Stamp(1_000_000L, 5_000L, 3)
    private val old = Stamp(1L, 1L, 3)
    private val memos = AppRef.shortcut("com.brave.browser", "46af34a5-5dae", 0, "Memos")
    private fun app(n: Int) = AppRef("pkg$n", "pkg$n.Main", 0, "App $n")

    @Test fun shortcutKeepsItsIdAndOwner() {
        assertTrue(memos.isShortcut)
        assertEquals("46af34a5-5dae", memos.shortcutId)
        assertEquals("com.brave.browser", memos.pkg)
        assertEquals("com.brave.browser/shortcut:46af34a5-5dae#0", memos.key)
    }

    @Test fun anAppIsNeverMistakenForAShortcut() {
        assertFalse(app(1).isShortcut)
        // Two shortcuts from the same browser, or one next to the browser itself, never collide.
        val other = AppRef.shortcut("com.brave.browser", "another", 0, "Other")
        val browser = AppRef("com.brave.browser", "com.brave.browser.BraveActivity", 0, "Brave")
        assertEquals(3, setOf(memos.key, other.key, browser.key).size)
        assertNotEquals(memos, other)
    }

    @Test fun shortcutSurvivesTheBackupFormat() {
        val s = Settings(onboarded = true, profiles = listOf(Profile("personal", "Personal", apps = listOf(memos, app(1)), lock = LimitLock(old))))
        val back = (BackupCodec.decode(BackupCodec.encode(Backup(settings = s))) as BackupResult.Ok).backup.settings
        assertEquals(listOf(memos, app(1)), back.profile.apps)
        assertTrue(back.profile.apps.first().isShortcut)
    }

    @Test fun shortcutNeedsTheSameWaitAsAnyApp() {
        val current = Settings(onboarded = true, profiles = listOf(Profile("personal", "Personal", apps = listOf(app(1)), limit = 8, lock = LimitLock(old))))
        val backup = current.copy(profiles = listOf(current.profile.copy(apps = listOf(app(1), memos))))
        val merged = BackupCodec.merge(current, backup, now, freshInstall = false)
        // Restoring never puts a shortcut straight on home: it becomes a request that waits.
        assertEquals(listOf(app(1)), merged.profile.apps)
        assertEquals(listOf(memos), merged.pending.filter { it.slot == Slot.HOME }.map { it.app })
        assertEquals(now, merged.pending.single().requestedAt)
    }

    @Test fun requestingAShortcutUsesTheNormalDelay() {
        val after7Days = Stamp(now.wall + CoolingOffPolicy.WAIT_MS, now.elapsed + CoolingOffPolicy.WAIT_MS, now.boot)
        val list = CoolingOffPolicy.request(emptyList(), Slot.HOME, memos, "personal", now, "id1")
        assertEquals(CoolingOffPolicy.Phase.WAITING, CoolingOffPolicy.phase(list.single(), now))
        assertEquals(CoolingOffPolicy.Phase.READY, CoolingOffPolicy.phase(list.single(), after7Days))
    }
}
