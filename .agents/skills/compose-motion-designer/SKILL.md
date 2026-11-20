---
name: compose-motion-designer
description: >-
  Comprehensive motion design system extracted from PixelPlayer and tailored for Jetpack Compose & Material 3 Expressive applications.
  Covers 8 core motion dimensions: Navigation Shared Axis, Sheet Layer Orchestration, Three-Stage Gesture Tension, Row Weight Squash & Stretch,
  Dynamic Depth & Gaussian Blur, Optimistic Drag Reordering, Parallax Carousels, and Edge-Faded Dynamic Marquee.
---

# Jetpack Compose Motion Design System (PixelMotion)

This skill provides a battle-tested, high-performance motion design specification and component implementation guide extracted from **PixelPlayer** and calibrated for **Aperire** and modern Jetpack Compose applications.

---

## Core Motion Philosophies

1. **Spring Physics Over Linear Timing**: Real-world objects have mass, momentum, and elasticity. Except for screen-level shared axis transitions that follow Material 3 Expressive easing, all interactive UI elements MUST use physics-based `spring()` instead of `tween()` with linear curves.
2. **Draw-Phase Execution (Zero-Recomposition)**: Never animate state changes that trigger layout relayout or massive recomposition loops when visual transformation suffices. Utilize `Modifier.graphicsLayer { ... }` to mutate `alpha`, `translationX/Y`, `scaleX/Y`, and `renderEffect` inside the Draw phase.
3. **Optimistic State Pre-emption**: When mutating lists or server/DataStore data via gestures (e.g., reordering, swiping), the UI must instantly display an optimistic internal state. Never wait for asynchronous IO to resolve before animating, and maintain local state locks during gestures to prevent asynchronous snapback flashes.
4. **Three-Stage Gesture Dynamics**: Gestures must never be completely free or rigid. Implement tension stages: **Tension Resistance** (preventing unintentional scroll triggers) $\to$ **Haptic Snapping Point** (affirming threshold crossing) $\to$ **Free Drag & Momentum Release**.

---

## Standard Motion Token System

Always reference these physical token presets instead of guessing spring stiffness or damping ratios:

| Token Name | Parameters | Purpose / Recommended Usage |
| :--- | :--- | :--- |
| `BouncyInteractive` | `dampingRatio = Spring.DampingRatioMediumBouncy`<br>`stiffness = Spring.StiffnessMediumLow` | Primary interactive cards, sheet drops, toggles requiring lively organic feedback |
| `SmoothPlacement` | `dampingRatio = Spring.DampingRatioNoBouncy`<br>`stiffness = Spring.StiffnessMediumLow` | Drag-to-reorder list item placement (`Modifier.animateItem()`), layout settlements |
| `SnappyToggle` | `dampingRatio = Spring.DampingRatioMediumBouncy`<br>`stiffness = Spring.StiffnessMedium` | Micro-interactions: icon 180° rotation, scale bounce (1.08x), segmented toggle pill |
| `SubtleSquash` | `dampingRatio = Spring.DampingRatioMediumBouncy`<br>`stiffness = Spring.StiffnessVeryLow` | Sheet bottom overshoot squash, drag resistance stretch, overscroll damping |
| `M3EmphasizedEasing` | `CubicBezierEasing(0.2f, 0f, 0f, 1f)` | Full-screen page entry/exit, modal presentation transitions |
| `M3AccelerateEasing` | `CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)` | Fast dismissals, exiting elements fading out |
| `M3DecelerateEasing` | `CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)` | Entering elements decelerating into resting place |

---

## The 8 Core Motion Patterns

### 1. Navigation Shared Axis & Asymmetric Parallax Transitions
Full-screen transitions follow Material 3 Expressive Shared Axis standards with asymmetric parallax and alpha curves:
- **Forward Navigation**:
  - Target Screen: Slides in from `+50%` of screen width (50% parallax depth), fading in via `M3DecelerateEasing` (`0ms -> 450ms`).
  - Source Screen: Slides out to `-25%` of screen width (-25% parallax depth), fading out via `M3AccelerateEasing` (`0ms -> 300ms`).
- **Backward/Pop Navigation**:
  - Exact reverse mirror to give the user physical spatial continuity.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/navigation_shared_axis.kt.txt`

### 2. Gesture Physics: Three-Stage Tension & Dynamic Resistance
Prevent conflicts between vertical item dismissals and parent scroll lists:
- **Stage 1: Tension Damping (0 ~ 60dp)**: Visual offset is damped to `1/3` of touch delta (`offset = delta * 0.33f`). This eliminates accidental triggers during casual horizontal flings.
- **Stage 2: Snapping Point (60dp threshold)**: Once the finger crosses 60dp, trigger a haptic tick (`HapticFeedbackType.LongPress` or `TextHandleMove`), and transition resistance to 1:1 follow-through.
- **Stage 3: Momentum Release**: Capture velocity with `VelocityTracker`. If velocity exceeds 1000dp/s or distance > 40% container, animate offscreen; otherwise, spring back with `BouncyInteractive`.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/gesture_three_stage_tension.kt.txt`

### 3. Container Controls Squash & Stretch Morphing
When an active button expands or toggles, adjacent buttons compress naturally without layout jumping:
- **RowScope Weight Animation**: Use `animateFloatAsState(targetValue = if (isActive) 1.1f else 0.65f, animationSpec = spring(...))` applied to `Modifier.weight(weight)`.
- **Corner Radius Morphing**: Morph corner shapes simultaneously (e.g. 60.dp Circle $\leftrightarrow$ 26.dp RoundedCorner) via `animateDpAsState`.
- **State Mutual Exclusion**: Lock touch handling (`isLocked = true`) during active morphing to prevent race conditions.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/row_weight_squash_morph.kt.txt`

### 4. Single-Fraction Sheet Orchestration & Draw-Phase Layering
Bottom player/detail sheets transitioning from mini-dock (collapsed) to full-screen:
- **Single Expansion Fraction**: Drive the entire transition using one continuous `expansionFraction: Float` (`0f = collapsed`, `1f = fully expanded`).
- **Midpoint Layer Hand-off (0.5f)**: 
  - Mini-dock layer: `alpha = (1f - fraction * 2f).coerceIn(0f, 1f)`
  - Full-screen layer: `alpha = ((fraction - 0.5f) * 2f).coerceIn(0f, 1f)`
- **Touch-Down Overshoot Squash**: When dragging past the top/bottom boundary, map overscroll delta to `visualOvershootScaleY` (e.g. `0.96f`) using `SubtleSquash` spring.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/sheet_layer_orchestration.kt.txt`

### 5. Optimistic Drag Reordering & Placement Physics
Eliminate jitter when reordering lists backed by asynchronous stores (Room / DataStore):
- **Local Optimistic Mirror**: Maintain `localList` or `dragPreviewOrder` state within Compose. Drag events update this local state instantly.
- **Placement Spec**: Configure `Modifier.animateItem(placementSpec = spring(stiffness = StiffnessMediumLow, dampingRatio = NoBouncy))`.
- **Async Persistence Decoupling**: Do NOT write every intermediate drag swap to the database/DataStore. Only commit final reordered indices on gesture release.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/optimistic_list_reorder.kt.txt`

### 6. Dynamic Depth & Gaussian Blur Focus
Used in lyrics sheets, carousel backgrounds, or depth-of-field focus lists:
- **Distance Metric**: Calculate `val distance = abs(currentIndex - itemIndex)`.
- **Progressive Blur**: Apply `Modifier.graphicsLayer { renderEffect = if (distance > 0) BlurEffect(radiusX = distance * 4.dp, radiusY = distance * 4.dp) else null }`.
- **Scale & Alpha Attenuation**: Scale non-focused items down to `0.92f` and alpha down to `0.4f` linearly or with quadratic decay.
- *Reference Template*: `.agents/skills/compose-motion-designer/references/depth_dynamic_blur.kt.txt`

### 7. Parallax & 3D Depth Carousels
Enhanced horizontal pagers with multi-layer depth:
- **Offset Tracking**: Calculate `pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction`.
- **Parallax Background**: Shift background art at `translationX = pageOffset * containerWidth * 0.4f`.
- **Scale Morphing**: Foreground cards scale down `1f - (abs(pageOffset) * 0.12f).coerceIn(0f, 0.2f)`.

### 8. Edge-Faded Demand-Driven Marquee
Overflowing titles with modern gradient edge feathering:
- **Overflow Detection**: Measure text width vs available width before launching marquee.
- **Sheet Expansion Gating**: Only start marquee animation once the parent sheet is 100% expanded (`fraction == 1f`) to prevent frame drops during gestures.
- **Edge Gradient Shaders**: Apply `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { ... }` with a horizontal `Brush.horizontalGradient` mask on leading/trailing 16dp edges.

---

## Motion Decision Tree

When implementing an animation in Aperire:

1. **Is it a screen/route transition?**
   $\to$ Use **Shared Axis Transitions** (`M3EmphasizedEasing`, asymmetric fade).
2. **Is it a gesture-driven bottom sheet or dialog?**
   $\to$ Use **Single-Fraction Draw-Phase Layering** (`graphicsLayer`, Midpoint Hand-off, Overshoot Squash).
3. **Is it a swipe-to-dismiss or drag-to-action gesture?**
   $\to$ Use **Three-Stage Tension Dynamics** (0~60dp damping, haptic snapping, velocity release).
4. **Is it an in-place button or control state toggle?**
   $\to$ Does it share a Row with other controls?
     - Yes $\to$ Use **Row Weight Squash & Stretch Morphing**.
     - No $\to$ Use **SnappyToggle** (180° rotation + 1.08x scale bounce).
5. **Is it an interactive list (reordering, sorting)?**
   $\to$ Use **Optimistic Drag Reordering** with `SmoothPlacement` (`NoBouncy`).
6. **Is it focused browsing (e.g. lyrics, reading modes, book covers)?**
   $\to$ Use **Dynamic Depth Blur** and **Parallax Carousel**.

---

## Performance & QA Checklist

- [ ] **No Recomposition in Motion**: All rapid animated values (`fraction`, `dragOffset`, `rotation`) are read inside lambda blocks (`Modifier.graphicsLayer { ... }` or `Modifier.offset { ... }`).
- [ ] **No Raw Tween for Micro-Interactions**: Bounces and toggles must use `spring()`. Never use linear timing for physical touch reactions.
- [ ] **DataStore Decoupling**: Gestures never await DataStore writes. Optimistic local state buffers all visual updates.
- [ ] **Accessibility (Reduced Motion)**: Respect system animations scale. When developer settings disable animations, spring animations must resolve immediately without hanging.
