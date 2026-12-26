package com.example

import android.app.Application
import com.example.auth.FirebaseEmulatorSetup
import com.example.data.PendingPayments

class StudioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Here and not in the activity: workers, receivers and the on-site service also start the
        // app, and a local test build must never reach the real studio from any of them.
        FirebaseEmulatorSetup.ensure(this)
        PendingPayments.load(this)
    }
}
