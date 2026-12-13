package app.steadfast.launcher.guard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardAccessTest {
    private val pkg = "app.steadfast.launcher"
    private val cls = "app.steadfast.launcher.guard.GuardService"

    @Test fun findsTheServiceInTheEnabledList() {
        assertTrue(GuardAccess.listed("$pkg/$cls", pkg, cls))
        assertTrue(GuardAccess.listed("x.y/x.y.A:$pkg/$cls", pkg, cls))
        assertTrue(GuardAccess.listed("$pkg/.guard.GuardService", pkg, cls))
    }

    @Test fun notThereMeansOff() {
        assertFalse(GuardAccess.listed(null, pkg, cls))
        assertFalse(GuardAccess.listed("", pkg, cls))
        assertFalse(GuardAccess.listed("x.y/x.y.A", pkg, cls))
        assertFalse(GuardAccess.listed("$pkg/$cls.Other", pkg, cls))
        assertFalse(GuardAccess.listed("$pkg.debug/$cls", pkg, cls))
        assertFalse(GuardAccess.listed("garbage::", pkg, cls))
    }
}
