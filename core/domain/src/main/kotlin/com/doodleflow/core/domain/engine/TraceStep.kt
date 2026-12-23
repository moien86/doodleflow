package com.doodleflow.core.domain.engine

import com.doodleflow.core.model.ProcessedDrawing

/** What the engine is busy with. Every value is a real phase of the work, in order. */
enum class TraceStage { FINDING_CONTOURS, DRAWING_LINES, SHADING }

/** Reported when [stage] begins. [sketch] holds the strokes found so far, null while there are none. */
data class TraceStep(val stage: TraceStage, val sketch: ProcessedDrawing? = null)
