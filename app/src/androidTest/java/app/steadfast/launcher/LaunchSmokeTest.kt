package app.steadfast.launcher

import android.content.Intent
import android.content.pm.LauncherApps
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app starts, survives a configuration change and a background/foreground trip, and refuses junk pin requests. */
@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {
    @Test fun startsAndSurvivesRecreateAndBackground() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.recreate()
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test fun aPinRequestWithNothingInItIsClosedWithoutACrash() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = Intent(LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT).setClassName(context.packageName, PinShortcutActivity::class.java.name)
        ActivityScenario.launch<PinShortcutActivity>(intent).use { scenario ->
            val end = System.currentTimeMillis() + 5_000
            while (scenario.state != Lifecycle.State.DESTROYED && System.currentTimeMillis() < end) Thread.sleep(50)
            assertTrue("the activity should close itself", scenario.state == Lifecycle.State.DESTROYED)
        }
    }
}
