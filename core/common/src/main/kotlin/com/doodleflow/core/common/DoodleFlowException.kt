package com.doodleflow.core.common

/** Expected, domain-level failures. [message] is safe to show to the user. */
sealed class DoodleFlowException(override val message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ImageProcessing(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class Store(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class DrawingExecution(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
}
