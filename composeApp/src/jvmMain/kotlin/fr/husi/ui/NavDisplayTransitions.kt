package fr.husi.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.scene.NavigationBackHandler
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneDecoratorStrategy
import androidx.navigation3.scene.SceneInfo
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import fr.husi.platform.PlatformInfo
import kotlin.math.roundToInt

private const val STANDARD_TRANSITION_MS = 280
private const val STANDARD_EXIT_FADE_MS = 120
private const val STANDARD_ENTER_FADE_MS = 220
private const val STANDARD_SLIDE_FRACTION = 0.12f

// Proxy hold progress keeps NavDisplay's SeekableTransitionState pinned during drag
// so commit always runs for (1 - 0.35) * 460 ≈ 300 ms and cancel runs for 0.35 * 460 ≈ 160 ms.
private const val PROXY_HOLD_PROGRESS = 0.35f
private const val PROXY_TOTAL_DURATION_MS = 460
private const val NO_OP_START_ALPHA = 0.999f

// Cross-activity predictive back geometry matching AOSP DefaultCrossActivityBackAnimation.
private const val MIN_CLOSING_SCALE = 0.90f
private const val COMMIT_EXTRA_SCALE_BLEND = 0.45f
private const val CLOSING_FADE_END_FRACTION = 0.42f
private const val CORNER_RADIUS_RAMP = 3.0f
private const val SHADOW_RAMP = 2.0f
private const val SCRIM_RAMP = 2.5f
private const val ENTER_PARALLAX_FRACTION = 0.11f
private const val ENTER_DRAG_PARALLAX_ADVANCE = 0.15f
private const val LIGHT_MAX_SCRIM_ALPHA = 0.20f
private const val DARK_MAX_SCRIM_ALPHA = 0.32f
private const val DARK_BACKGROUND_LUMINANCE_THRESHOLD = 0.5f

private val CardOppositeEdgeMargin = 8.dp
private val CardCornerRadius = 28.dp
private val CardShadowElevation = 12.dp
private val ClosingCommitSlide = 96.dp

// Android SystemUI predictive back progress decelerate curve.
private val PredictiveBackEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

// Material 3 emphasized decelerate curve for post-commit settlement.
private val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

@Composable
internal fun AppNavDisplay(
    backStack: List<NavKey>,
    onBack: () -> Unit,
    entryDecorators: List<NavEntryDecorator<NavKey>>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    if (!PlatformInfo.isAndroid) {
        NavDisplay(
            backStack = backStack,
            onBack = onBack,
            entryDecorators = entryDecorators,
            entryProvider = entryProvider,
            modifier = modifier,
        )
        return
    }

    val controller = remember { CrossActivityBackController() }
    val sceneDecorator = remember(controller) {
        SceneDecoratorStrategy<NavKey> { scene ->
            CrossActivityDecoratedScene(scene, controller)
        }
    }
    val decoratedEntries = rememberDecoratedNavEntries(
        backStack = backStack,
        entryDecorators = entryDecorators,
        entryProvider = entryProvider,
    )
    val sceneState = rememberSceneState(
        entries = decoratedEntries,
        sceneStrategies = listOf(SinglePaneSceneStrategy()),
        sceneDecoratorStrategies = listOf(sceneDecorator),
        onBack = onBack,
    )

    // Isolated dispatcher drives NavDisplay's SeekableTransitionState without hijacking
    // LocalNavigationEventDispatcherOwner for child screens inside NavDisplay.
    val proxyDispatcher = remember { NavigationEventDispatcher() }
    val proxyInput = remember { DirectNavigationEventInput() }
    DisposableEffect(proxyDispatcher, proxyInput) {
        proxyDispatcher.addInput(proxyInput)
        onDispose {
            proxyDispatcher.removeInput(proxyInput)
            proxyDispatcher.dispose()
        }
    }
    val proxyOwner = remember(proxyDispatcher) {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher: NavigationEventDispatcher = proxyDispatcher
        }
    }
    val proxyNavigationEventState = rememberNavigationEventState(sceneState)
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides proxyOwner) {
        NavigationBackHandler(
            sceneState = sceneState,
            state = proxyNavigationEventState,
            onBackCompleted = {},
        )
    }

    val realDispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current) {
        "No NavigationEventDispatcher was provided via LocalNavigationEventDispatcherOwner"
    }.navigationEventDispatcher
    val bridgeHandler = remember(controller, proxyInput) {
        PredictiveBackBridgeHandler(
            initialInfo = SceneInfo(sceneState.currentScene),
            controller = controller,
            proxyInput = proxyInput,
        )
    }
    SideEffect {
        bridgeHandler.isBackEnabled = sceneState.currentScene.previousEntries.isNotEmpty()
        bridgeHandler.currentSceneKey = sceneState.currentScene.key
        bridgeHandler.previousSceneKey = sceneState.previousScenes.lastOrNull()?.key
        bridgeHandler.onBack = onBack
        bridgeHandler.setInfo(
            currentInfo = SceneInfo(sceneState.currentScene),
            backInfo = sceneState.previousScenes.map(::SceneInfo),
            forwardInfo = emptyList(),
        )
    }
    DisposableEffect(realDispatcher, bridgeHandler) {
        realDispatcher.addHandler(bridgeHandler)
        onDispose {
            bridgeHandler.remove()
        }
    }

    NavDisplay(
        sceneState = sceneState,
        navigationEventState = proxyNavigationEventState,
        modifier = modifier,
        transitionSpec = androidSlideTransitionSpec(direction = 1),
        popTransitionSpec = androidSlideTransitionSpec(direction = -1),
        predictivePopTransitionSpec = androidPredictivePopTransitionSpec(),
    )
}

private enum class CrossActivityPhase {
    Idle,
    Dragging,
    Committing,
    Cancelling,
}

@Stable
private class CrossActivityBackController {
    var phase: CrossActivityPhase by mutableStateOf(CrossActivityPhase.Idle)
    var dragProgress: Float by mutableFloatStateOf(0f)
    var swipeEdge: Int by mutableIntStateOf(NavigationEvent.EDGE_NONE)
    var commitStartDragT: Float by mutableFloatStateOf(0f)
    var closingKey: Any? by mutableStateOf(null)
    var enteringKey: Any? by mutableStateOf(null)
    var hasTransitionStarted: Boolean = false

    fun onStarted(progress: Float, swipeEdge: Int, closingKey: Any, enteringKey: Any) {
        this.closingKey = closingKey
        this.enteringKey = enteringKey
        this.swipeEdge = swipeEdge
        this.dragProgress = progress.fastCoerceIn(0f, 1f)
        this.hasTransitionStarted = false
        this.phase = CrossActivityPhase.Dragging
    }

    fun onProgressed(progress: Float, swipeEdge: Int) {
        this.dragProgress = progress.fastCoerceIn(0f, 1f)
        if (swipeEdge != NavigationEvent.EDGE_NONE) {
            this.swipeEdge = swipeEdge
        }
    }

    fun onCommit() {
        commitStartDragT = PredictiveBackEasing.transform(dragProgress.fastCoerceIn(0f, 1f))
        phase = CrossActivityPhase.Committing
    }

    fun onCancel() {
        commitStartDragT = PredictiveBackEasing.transform(dragProgress.fastCoerceIn(0f, 1f))
        phase = CrossActivityPhase.Cancelling
    }

    fun resetIfFinished(settledKey: Any) {
        when (phase) {
            CrossActivityPhase.Committing -> if (settledKey == enteringKey) {
                resetToIdle()
            }

            CrossActivityPhase.Cancelling -> if (settledKey == closingKey) {
                resetToIdle()
            }

            else -> Unit
        }
    }

    fun resetToIdle() {
        phase = CrossActivityPhase.Idle
        dragProgress = 0f
        commitStartDragT = 0f
        swipeEdge = NavigationEvent.EDGE_NONE
        closingKey = null
        enteringKey = null
        hasTransitionStarted = false
    }
}

private class PredictiveBackBridgeHandler(
    initialInfo: SceneInfo<NavKey>,
    private val controller: CrossActivityBackController,
    private val proxyInput: DirectNavigationEventInput,
) : NavigationEventHandler<SceneInfo<NavKey>>(
    initialInfo = initialInfo,
    isBackEnabled = false,
    isForwardEnabled = false,
) {
    var currentSceneKey: Any = Unit
    var previousSceneKey: Any? = null
    var onBack: () -> Unit = {}

    private var proxyGestureActive = false

    override fun onBackStarted(event: NavigationEvent) {
        val enteringKey = previousSceneKey ?: return
        if (event.swipeEdge == NavigationEvent.EDGE_NONE) return
        if (proxyGestureActive) {
            proxyInput.backCancelled()
            proxyGestureActive = false
        }
        controller.onStarted(
            progress = event.progress,
            swipeEdge = event.swipeEdge,
            closingKey = currentSceneKey,
            enteringKey = enteringKey,
        )
        proxyGestureActive = true
        proxyInput.backStarted(
            NavigationEvent(
                swipeEdge = event.swipeEdge,
                progress = PROXY_HOLD_PROGRESS,
                touchX = event.touchX,
                touchY = event.touchY,
                frameTimeMillis = event.frameTimeMillis,
            ),
        )
    }

    override fun onBackProgressed(event: NavigationEvent) {
        if (controller.phase != CrossActivityPhase.Dragging) {
            onBackStarted(event)
            return
        }
        controller.onProgressed(event.progress, event.swipeEdge)
    }

    override fun onBackCompleted() {
        if (controller.phase == CrossActivityPhase.Dragging && proxyGestureActive) {
            if (controller.hasTransitionStarted) {
                controller.onCommit()
                proxyGestureActive = false
                proxyInput.backCompleted()
                onBack()
            } else {
                // Gesture completed before NavDisplay composed the seek target; fall back to normal pop.
                proxyGestureActive = false
                proxyInput.backCancelled()
                controller.resetToIdle()
                onBack()
            }
        } else {
            controller.resetToIdle()
            onBack()
        }
    }

    override fun onBackCancelled() {
        if (proxyGestureActive) {
            proxyGestureActive = false
            if (controller.phase == CrossActivityPhase.Dragging && controller.hasTransitionStarted) {
                controller.onCancel()
            } else {
                controller.resetToIdle()
            }
            proxyInput.backCancelled()
        }
    }
}

private class CrossActivityDecoratedScene<T : Any>(
    private val delegate: Scene<T>,
    private val controller: CrossActivityBackController,
) : Scene<T> by delegate {
    override val content: @Composable () -> Unit = {
        CrossActivitySceneContainer(
            sceneKey = delegate.key,
            controller = controller,
            content = delegate.content,
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CrossActivityDecoratedScene<*>) return false
        return delegate == other.delegate && controller === other.controller
    }

    override fun hashCode(): Int = 31 * delegate.hashCode() + controller.hashCode()
}

@Composable
private fun CrossActivitySceneContainer(
    sceneKey: Any,
    controller: CrossActivityBackController,
    content: @Composable () -> Unit,
) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val transitionFraction by transition.animateFloat(
        transitionSpec = { tween(durationMillis = PROXY_TOTAL_DURATION_MS, easing = LinearEasing) },
        label = "crossActivityFraction",
    ) { state ->
        if (state == EnterExitState.Visible) {
            1f
        } else {
            0f
        }
    }

    SideEffect {
        if (
            controller.phase == CrossActivityPhase.Dragging
            && sceneKey == controller.closingKey
            && transition.currentState == EnterExitState.Visible
            && transition.targetState == EnterExitState.PostExit
        ) {
            controller.hasTransitionStarted = true
        }
    }

    LaunchedEffect(transition.isRunning, transition.currentState, transition.targetState) {
        if (
            !transition.isRunning &&
            transition.currentState == EnterExitState.Visible &&
            transition.targetState == EnterExitState.Visible
        ) {
            controller.resetIfFinished(settledKey = sceneKey)
        }
    }

    val backgroundColor = MaterialTheme.colorScheme.background
    val maxScrimAlpha = if (backgroundColor.luminance() < DARK_BACKGROUND_LUMINANCE_THRESHOLD) {
        DARK_MAX_SCRIM_ALPHA
    } else {
        LIGHT_MAX_SCRIM_ALPHA
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                if (controller.phase != CrossActivityPhase.Idle && sceneKey == controller.enteringKey) {
                    drawRect(backgroundColor)
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val phase = controller.phase
                    if (phase == CrossActivityPhase.Idle) return@graphicsLayer

                    val isClosing = sceneKey == controller.closingKey
                    val isEntering = sceneKey == controller.enteringKey
                    if (!isClosing && !isEntering) return@graphicsLayer

                    val direction = if (controller.swipeEdge == NavigationEvent.EDGE_RIGHT) {
                        -1f
                    } else {
                        1f
                    }
                    val oppositeMarginPx = CardOppositeEdgeMargin.toPx()
                    val maxCardShiftPx = (
                        size.width * (1f - MIN_CLOSING_SCALE) / 2f - oppositeMarginPx
                    ).fastCoerceAtLeast(0f)
                    val maxCornerRadiusPx = CardCornerRadius.toPx()
                    val maxShadowPx = CardShadowElevation.toPx()

                    if (isClosing) {
                        when (phase) {
                            CrossActivityPhase.Dragging, CrossActivityPhase.Cancelling -> {
                                val dragT = if (phase == CrossActivityPhase.Dragging) {
                                    PredictiveBackEasing.transform(controller.dragProgress)
                                } else {
                                    controller.commitStartDragT * cancelFactor(1f - transitionFraction)
                                }
                                val scale = lerp(1f, MIN_CLOSING_SCALE, dragT)
                                val cornerPx = maxCornerRadiusPx * ramp(dragT, CORNER_RADIUS_RAMP)
                                scaleX = scale
                                scaleY = scale
                                translationX = direction * maxCardShiftPx * dragT
                                shadowElevation = maxShadowPx * ramp(dragT, SHADOW_RAMP)
                                shape = RoundedCornerShape(cornerPx)
                                clip = cornerPx > 0f
                                alpha = 1f
                            }

                            CrossActivityPhase.Committing -> {
                                val commitT = commitFraction(1f - transitionFraction)
                                val easedCommit = EmphasizedDecelerateEasing.transform(commitT)
                                val startDragT = controller.commitStartDragT
                                val scale = lerp(
                                    1f,
                                    MIN_CLOSING_SCALE,
                                    lerp(startDragT, 1f, easedCommit * COMMIT_EXTRA_SCALE_BLEND),
                                )
                                val startCornerPx = maxCornerRadiusPx * ramp(startDragT, CORNER_RADIUS_RAMP)
                                val cornerPx = lerp(startCornerPx, maxCornerRadiusPx, easedCommit)
                                val fadeT = ramp(commitT, 1f / CLOSING_FADE_END_FRACTION)
                                val startShadowPx = maxShadowPx * ramp(startDragT, SHADOW_RAMP)
                                scaleX = scale
                                scaleY = scale
                                translationX = direction * maxCardShiftPx * startDragT +
                                    direction * ClosingCommitSlide.toPx() * easedCommit
                                shadowElevation = startShadowPx * (1f - fadeT)
                                shape = RoundedCornerShape(cornerPx)
                                clip = cornerPx > 0f
                                alpha = 1f - fadeT
                            }

                            CrossActivityPhase.Idle -> Unit
                        }
                    } else {
                        val enterStartOffsetPx = -direction * size.width * ENTER_PARALLAX_FRACTION
                        translationX = when (phase) {
                            CrossActivityPhase.Dragging -> {
                                val dragT = PredictiveBackEasing.transform(controller.dragProgress)
                                enterStartOffsetPx * (1f - ENTER_DRAG_PARALLAX_ADVANCE * dragT)
                            }

                            CrossActivityPhase.Committing -> {
                                val easedCommit = EmphasizedDecelerateEasing.transform(
                                    commitFraction(transitionFraction),
                                )
                                val startOffset = enterStartOffsetPx * (
                                    1f - ENTER_DRAG_PARALLAX_ADVANCE * controller.commitStartDragT
                                )
                                lerp(startOffset, 0f, easedCommit)
                            }

                            CrossActivityPhase.Cancelling -> {
                                val effectiveDragT = controller.commitStartDragT * cancelFactor(transitionFraction)
                                enterStartOffsetPx * (1f - ENTER_DRAG_PARALLAX_ADVANCE * effectiveDragT)
                            }

                            CrossActivityPhase.Idle -> 0f
                        }
                    }
                },
        ) {
            content()
        }

        // Full-viewport darkening scrim drawn over the entering screen and its parallax margin.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val phase = controller.phase
                    if (phase == CrossActivityPhase.Idle || sceneKey != controller.enteringKey) {
                        return@drawBehind
                    }
                    val scrimAlpha = when (phase) {
                        CrossActivityPhase.Dragging -> {
                            val dragT = PredictiveBackEasing.transform(controller.dragProgress)
                            maxScrimAlpha * ramp(dragT, SCRIM_RAMP)
                        }

                        CrossActivityPhase.Committing -> {
                            val easedCommit = EmphasizedDecelerateEasing.transform(
                                commitFraction(transitionFraction),
                            )
                            val startScrim = maxScrimAlpha * ramp(controller.commitStartDragT, SCRIM_RAMP)
                            lerp(startScrim, 0f, easedCommit)
                        }

                        CrossActivityPhase.Cancelling -> {
                            val effectiveDragT = controller.commitStartDragT * cancelFactor(transitionFraction)
                            maxScrimAlpha * ramp(effectiveDragT, SCRIM_RAMP)
                        }

                        CrossActivityPhase.Idle -> 0f
                    }
                    if (scrimAlpha > 0f) {
                        drawRect(Color.Black.copy(alpha = scrimAlpha))
                    }
                },
        )
    }
}

/** Maps pop progress (0 = fully shown, 1 = fully popped) to the post-commit segment in [0, 1]. */
private fun commitFraction(popProgress: Float): Float =
    ((popProgress - PROXY_HOLD_PROGRESS) / (1f - PROXY_HOLD_PROGRESS)).fastCoerceIn(0f, 1f)

/** Maps pop progress to how much of the drag geometry remains while cancelling, in [0, 1]. */
private fun cancelFactor(popProgress: Float): Float =
    (popProgress / PROXY_HOLD_PROGRESS).fastCoerceIn(0f, 1f)

private fun ramp(value: Float, factor: Float): Float = (value * factor).fastCoerceIn(0f, 1f)

/**
 * @param direction 1 for forward navigation (content enters from the right), -1 for pop.
 */
private fun androidSlideTransitionSpec(
    direction: Int,
): AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform = {
    ContentTransform(
        targetContentEnter = slideInHorizontally(
            animationSpec = tween(
                durationMillis = STANDARD_TRANSITION_MS,
                easing = EmphasizedDecelerateEasing,
            ),
            initialOffsetX = { direction * (it * STANDARD_SLIDE_FRACTION).roundToInt() },
        ) + fadeIn(
            animationSpec = tween(
                durationMillis = STANDARD_ENTER_FADE_MS,
                easing = EmphasizedDecelerateEasing,
            ),
        ),
        initialContentExit = slideOutHorizontally(
            animationSpec = tween(
                durationMillis = STANDARD_TRANSITION_MS,
                easing = EmphasizedDecelerateEasing,
            ),
            targetOffsetX = { -direction * (it * STANDARD_SLIDE_FRACTION).roundToInt() },
        ) + fadeOut(
            animationSpec = tween(
                durationMillis = STANDARD_EXIT_FADE_MS,
                easing = FastOutLinearInEasing,
            ),
        ),
    )
}

// Holds NavDisplay's transition open for PROXY_TOTAL_DURATION_MS while CrossActivitySceneContainer
// renders the exact two-phase drag and post-commit animations.
private fun androidPredictivePopTransitionSpec():
    AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform = {
    ContentTransform(
        targetContentEnter = fadeIn(
            animationSpec = tween(
                durationMillis = PROXY_TOTAL_DURATION_MS,
                easing = LinearEasing,
            ),
            initialAlpha = NO_OP_START_ALPHA,
        ),
        initialContentExit = fadeOut(
            animationSpec = tween(
                durationMillis = PROXY_TOTAL_DURATION_MS,
                easing = LinearEasing,
            ),
            targetAlpha = NO_OP_START_ALPHA,
        ),
    )
}
