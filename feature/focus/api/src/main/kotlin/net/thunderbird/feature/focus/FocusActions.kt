package net.thunderbird.feature.focus

/**
 * What the screens, the quick settings tile and the drawer button call to turn focus on or off. Implemented in the
 * app layer because it schedules the end of the focus and posts the exit notification.
 */
interface FocusActions {
    suspend fun start(duration: FocusDuration)

    suspend fun stop()
}
