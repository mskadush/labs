package labs.lab7

/**
 * How a dispute insert maintains the merchant counter.
 *
 * ASYNC inserts nothing extra; the rollup job adds the totals every few seconds.
 */
enum class CounterMode {
    /**
     * No counter update.
     */
    NONE,

    /**
     * One counter row per merchant, updated in the insert transaction.
     */
    SINGLE,

    /**
     * 64 counter rows per merchant; each insert updates one at random.
     */
    SLOTS,

    /**
     * No counter update; the rollup job counts later.
     */
    ASYNC,
    ;

    /**
     * Parsing helper.
     */
    companion object {
        /**
         * Returns the mode named [text], or null when it names none.
         */
        fun parse(text: String): CounterMode? = entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
    }
}
