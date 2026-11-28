package com.example.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing

/**
 * The motion language of the Dark Atelier.
 *
 * Motion in this app has one job: to say what the machine just did. There is no
 * choreography for its own sake — a workbench should feel immediate, and a user waiting
 * for Blender to finish a model should never be made to wait through an animation first.
 *
 * Three rules:
 *
 *  - **One authored moment.** The run arriving is the only sequence with a voice. Every
 *    other animation is a fast acknowledgment of an action the user just took.
 *  - **Transform and opacity only.** The room is flat: no shadows, no glows, no blur. A
 *    motion effect that would need a shadow to read does not belong here.
 *  - **Exit faster than entrance.** A dismissal that lingers reads as lag.
 *
 * Compose's animation APIs read the system animation scale, so the platform's "Remove
 * animations" setting turns all of this into instant cuts without any extra code.
 */
object AtelierMotion {

    /**
     * Exponential ease-out — cubic-bezier(0.16, 1, 0.3, 1). A confident arrival with no
     * bounce and no overshoot. Used for the one moment the app authors.
     */
    val Arrival: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Material's standard curve, for routine state changes that are not worth authoring. */
    val Standard: Easing = FastOutSlowInEasing

    /** The arrival: a model has come back from Blender. */
    const val ARRIVAL_MS = 400

    /** Acknowledging an action the user just took. */
    const val FEEDBACK_MS = 200

    /** Getting out of the way. */
    const val EXIT_MS = 150

    /** Something under the finger. */
    const val TOUCH_MS = 120
}
