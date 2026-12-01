package labs.lab7

/**
 * How a dispute insert maintains the merchant counter.
 *
 * ASYNC inserts nothing extra; the rollup job adds the totals every few seconds.
 */
enum class CounterMode {
    NONE,
    SINGLE,
    SLOTS,
    ASYNC,
    ;

    companion object {
        /**
         * Returns the mode named [text], or null when it names none.
         */
        fun parse(text: String): CounterMode? = entries.firstOrNull { it.name.equals(text, ignoreCase = true) }
    }
}
