package com.doodleflow.core.common

/** Root of all expected, domain-level failures thrown by suspend contracts. */
sealed class DoodleFlowException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class ImageProcessing(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class DrawingExecution(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
    class Calibration(message: String, cause: Throwable? = null) : DoodleFlowException(message, cause)
}
