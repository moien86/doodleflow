package com.doodleflow.core.data.support

import javax.inject.Qualifier

/**
 * Seam for wall-clock time so token reservation TTLs and `updatedAtMillis` bumps are deterministic in unit
 * tests. Production uses [SystemTimeProvider]; tests inject a fixed-advance fake.
 */
fun interface TimeProvider {
    fun nowMillis(): Long
}

object SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = System.currentTimeMillis()
}

/** Marks the IO [kotlinx.coroutines.CoroutineDispatcher] used for file-backed stroke persistence. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.PROPERTY_GETTER)
annotation class IoDispatcher
