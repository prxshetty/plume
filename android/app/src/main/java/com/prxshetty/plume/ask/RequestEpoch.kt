package com.prxshetty.plume.ask

/** Identifies the one Ask request that may still deliver a result. Every begin hands out a new token and a
 * cancel retires all tokens handed out so far, so a slow callback from an old request can never land in a new
 * one (the stale picture callback after cancel-then-tap). */
internal class RequestEpoch {
    private var value = 0

    @Synchronized fun begin(): Int = ++value

    @Synchronized fun cancel() { value++ }

    @Synchronized fun isCurrent(token: Int): Boolean = token == value
}
