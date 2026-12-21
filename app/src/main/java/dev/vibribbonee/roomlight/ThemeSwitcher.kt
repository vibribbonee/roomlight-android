package dev.vibribbonee.roomlight

/**
 * Decides when to change theme. It remembers which side of the threshold the room is on, and only acts when
 * the light has been on the other side for the whole delay. A theme the user picks by hand therefore stays
 * until the room itself changes.
 *
 * @param margin how much brighter than the threshold it has to get to be light again, in percent
 * @param dark the side the room was last on, or null if not known yet
 * @param after runs a block after some milliseconds; calling what it returns cancels it
 * @param apply sets the system theme; false if that wasn't possible, so it's tried again later
 */
class ThemeSwitcher(
    var threshold: Int,
    var margin: Int,
    var delayDarkMs: Long,
    var delayLightMs: Long,
    dark: Boolean?,
    private val after: (Long, () -> Unit) -> (() -> Unit),
    private val apply: (Boolean) -> Boolean,
) {
    var dark: Boolean? = dark
        private set
    private var cancelPending: (() -> Unit)? = null
    /** Set while the light is briefly back where it was, during the delay. */
    private var cancelBlip: (() -> Unit)? = null

    fun onLight(lux: Float, now: Boolean = false) {
        // Once dark, it has to get clearly brighter, so light near the threshold doesn't flip it back and forth.
        val target = if (dark == true) lux <= lightAbove(threshold, margin) else lux < threshold
        when {
            // A passing shadow or headlight doesn't restart the delay; only staying on the old side does.
            target == dark -> if (cancelPending != null && cancelBlip == null) {
                cancelBlip = after(minOf(2000, delay(!target) / 2)) { cancel() }
            }
            now -> { cancel(); change(target) }
            cancelPending == null -> changeLater(target)
            else -> endBlip()
        }
    }

    fun cancel() {
        cancelPending?.invoke()
        cancelPending = null
        endBlip()
    }

    /** Decide again from scratch at the next reading. */
    fun forget() {
        cancel()
        dark = null
    }

    private fun endBlip() {
        cancelBlip?.invoke()
        cancelBlip = null
    }

    private fun delay(target: Boolean) = if (target) delayDarkMs else delayLightMs

    private fun changeLater(target: Boolean) {
        cancelPending = after(delay(target)) {
            cancelPending = null
            if (cancelBlip == null) change(target) else endBlip()
        }
    }

    private fun change(target: Boolean) {
        if (apply(target)) dark = target else changeLater(target)
    }

    companion object {
        /** @param margin in percent */
        fun lightAbove(threshold: Int, margin: Int): Float = threshold + maxOf(3f, threshold * margin / 100f)
    }
}
