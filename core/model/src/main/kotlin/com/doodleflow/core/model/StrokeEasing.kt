package com.doodleflow.core.model

/** How a stroke's per-point interval changes across the stroke, i.e. its acceleration profile. */
enum class StrokeEasing {
    /** Constant interval. */
    CONSTANT,

    /** Slow at both ends, fastest in the middle — reads like a natural pen stroke. */
    EASE_IN_OUT,

    /** Starts slowly then accelerates. */
    ACCELERATE,

    /** Decelerates into the end of the stroke, useful before a colour or brush change. */
    DECELERATE,
}
