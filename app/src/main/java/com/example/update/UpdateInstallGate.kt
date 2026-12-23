package com.example.update

/**
 * One update install at a time. Android asks about every install session on its own, so a second
 * tap on "update" used to leave another "Do you want to update this app?" on the screen, even
 * after the first one had finished.
 */
internal class UpdateInstallGate(private val maxWaitMillis: Long = MAX_WAIT_MILLIS) {
    private var startedAtMillis = 0L
    private var sessionId: Int? = null

    /** False while an install is running. After [maxWaitMillis] a new one may take over. */
    @Synchronized
    fun tryStart(nowMillis: Long): Boolean {
        if (startedAtMillis > 0L && nowMillis - startedAtMillis in 0L until maxWaitMillis) return false
        startedAtMillis = nowMillis
        sessionId = null
        return true
    }

    @Synchronized
    fun onSessionCreated(id: Int) {
        sessionId = id
    }

    /** The answer of an older install must not open the gate for one that is still running. */
    @Synchronized
    fun onSessionFinished(id: Int) {
        if (sessionId == id) reset()
    }

    @Synchronized
    fun reset() {
        startedAtMillis = 0L
        sessionId = null
    }

    companion object {
        /** Long enough to read Google's scan question and let the scan finish. */
        const val MAX_WAIT_MILLIS = 3 * 60_000L
    }
}
