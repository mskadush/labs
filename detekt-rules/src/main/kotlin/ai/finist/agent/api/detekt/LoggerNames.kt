package ai.finist.agent.api.detekt

/**
 * Property names a logger is conventionally bound to in this codebase.
 *
 * Why shared: two rules matched on a private copy of this set, so adding a spelling fixed only one
 * of them and the other silently stopped catching the case it was written for.
 */
internal object LoggerNames {
    /**
     * Receiver names treated as a logger when matching `<receiver>.error(...)`-style calls.
     */
    val ALL = setOf("log", "logger", "LOG", "LOGGER")
}
