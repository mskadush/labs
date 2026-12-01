package labs.lab3

/**
 * A named point in service code where a test may pause the caller.
 */
fun interface RaceHook {
    /**
     * Called by the service at [point]; the production hook does nothing.
     */
    fun at(point: String)

    /**
     * Holds the production hook.
     */
    companion object {
        /**
         * The production hook: never pauses.
         */
        val NONE: RaceHook = RaceHook { }
    }
}
