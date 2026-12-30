package com.erwannl.sixhours

import kotlinx.coroutines.CompletableDeferred

/** Something large that is made before anybody asks for it, for one [K], and handed over once: it is not kept after that. Main thread only. */
internal class Ahead<K, T : Any> {
    private var last: Pair<K, CompletableDeferred<T?>>? = null

    /** Whatever happens to it, nobody waits in vain. */
    suspend fun make(key: K, work: suspend () -> T) {
        val made = CompletableDeferred<T?>()
        last = key to made
        try {
            made.complete(work())
        } finally {
            made.complete(null)
        }
    }

    /** What was made for [key], or is being made now. Nothing if it was for something else, or failed, or somebody has it already. */
    suspend fun take(key: K): T? {
        val (wanted, made) = last ?: return null
        last = null
        return if (wanted == key) made.await() else null
    }
}
