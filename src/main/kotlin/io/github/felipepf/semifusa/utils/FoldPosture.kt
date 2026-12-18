package io.github.felipepf.semifusa.utils

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/**
 * Hardware hinge posture for foldable devices (Samsung Flex Mode, Pixel Fold,
 * OnePlus Open, Motorola Razr, Honor Magic V, Xiaomi Mix Fold, etc.).
 * Combines Jetpack WindowManager FoldingFeature with the hardware hinge-angle sensor
 * so both native full-screen Flex Mode and OS-split Flex Mode Panel are detected reliably.
 * Reports default flat/non-foldable state on standard phones and tablets with zero overhead.
 */
@Immutable
data class FoldPosture(
    val hasFoldingFeature: Boolean = false,
    val isHalfOpened: Boolean = false,
    val isHorizontalFold: Boolean = false,
    val isHingeAngleHalfOpen: Boolean = false,
    val hingeTopPx: Int = 0,
    val hingeBottomPx: Int = 0,
    val hingeLeftPx: Int = 0,
    val hingeRightPx: Int = 0,
) {
    /** True when Jetpack Window reports a half-opened horizontal hinge (Tabletop / Flex mode). */
    val isTabletop: Boolean
        get() = isHalfOpened && isHorizontalFold

    /** True when Jetpack Window reports a half-opened vertical hinge (Book mode). */
    val isBookMode: Boolean
        get() = isHalfOpened && !isHorizontalFold

    /** True when the physical hinge is partially folded (via WindowInfoTracker or hinge sensor). */
    val isPhysicallyHalfFolded: Boolean
        get() = isHalfOpened || isHingeAngleHalfOpen
}

val LocalFoldPosture = compositionLocalOf { FoldPosture() }
