package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.update.AppUpdateManager
import com.example.update.StudioDeviceIdentity
import com.example.update.UpdateInstallGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateInstallGateTest {
    private val start = 1_000_000L

    @Test
    fun `a second tap does not start another install while one is running`() {
        val gate = UpdateInstallGate()
        assertTrue(gate.tryStart(start))
        assertFalse("still copying the file", gate.tryStart(start + 300))
        gate.onSessionCreated(7)
        assertFalse(gate.tryStart(start + 20_000))
    }

    @Test
    fun `a finished or cancelled install lets the next one start at once`() {
        val gate = UpdateInstallGate()
        gate.tryStart(start)
        gate.onSessionCreated(7)
        gate.onSessionFinished(6)
        assertFalse("an older install ended, not this one", gate.tryStart(start + 1_000))
        gate.onSessionFinished(7)
        assertTrue(gate.tryStart(start + 2_000))
    }

    @Test
    fun `an install that never answers does not block updating for good`() {
        val gate = UpdateInstallGate()
        gate.tryStart(start)
        gate.onSessionCreated(7)
        assertTrue(gate.tryStart(start + UpdateInstallGate.MAX_WAIT_MILLIS))
    }

    @Test
    fun `new versions are brought up once a day at most, unless the admin asks for it`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        StudioDeviceIdentity.clearNotifiedUpdateState(context)
        val now = System.currentTimeMillis()
        val day = StudioDeviceIdentity.AUTO_NUDGE_INTERVAL_MILLIS
        fun mayNotify(code: Int, nonce: Long = 0L, at: Long = System.currentTimeMillis()) =
            AppUpdateManager.shouldNotifyForUpdate(context, 80, code, nonce, at)

        assertTrue(mayNotify(81))
        StudioDeviceIdentity.recordNotifiedUpdate(context, 81)
        assertFalse(mayNotify(82))
        assertTrue(mayNotify(82, nonce = 5L))
        assertTrue(mayNotify(82, at = now + day + 60_000L))

        assertTrue(StudioDeviceIdentity.mayPromptForUpdate(context, 81))
        StudioDeviceIdentity.recordPromptedUpdateVersionCode(context, 81)
        assertFalse(StudioDeviceIdentity.mayPromptForUpdate(context, 82))
        assertTrue(StudioDeviceIdentity.mayPromptForUpdate(context, 82, now + day + 60_000L))
        assertFalse(StudioDeviceIdentity.mayPromptForUpdate(context, 81, now + day + 60_000L))
    }
}
