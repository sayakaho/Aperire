# Jetpack Compose 架构与性能优化规范指南

> 本指南为 `code-optimizer` 方法论在 **Jetpack Compose** 技术栈下的工程特化实战规范。每一条规范均由**抽象架构要求**与**正反对比代码示例**配对构成，聚焦声明式 UI 的架构坍缩、零重组/零重排热路径与高 ROI 工程权衡。

---

## 规范一：状态提升、单源驱动与快照隔离（SSOT & Snapshot Isolation）

### 1.1 区分独立状态与纯计算派生（Derived State vs. Duplicated State）
- **抽象要求**：严禁开辟额外的 `MutableState` 存储可由现有契约或输入直接计算得出的数据。凡能通过纯计算推导的结果，坚决不进行状态持久化或在回调中反向写回，杜绝状态分裂（Split-Brain）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：维护双重数据源并在回调中同步更新，引发二次重测与抖动
  val topBarHeightState = remember { mutableIntStateOf(0) }
  AppTopBar(
      modifier = Modifier.onSizeChanged { size ->
          topBarHeightState.intValue = size.height // 破坏单一真实源
      }
  )

  // ✅ 规范做法：基于契约确定性计算，保持单一定义源 (SSOT)
  val topBarHeight = windowInsets.getTop(density) + TopAppBarDefaults.ContainerHeight
  ```

### 1.2 动态参数下沉与重组穿透隔离（Deferred State Reads）
- **抽象要求**：对于高频动态变化的参数（如随手势或软键盘伸缩的内边距），严禁将原始值直接传入整个子树。必须封装在实现了 `@Stable` 接口的对象内，将状态读取推迟到 Layout 或 Draw 阶段，阻断整树重组。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：直接传递数值，每次高度变化都导致 content 内部子树全部重组
  @Composable
  fun AppScaffold(topPadding: Dp, content: @Composable () -> Unit)

  // ✅ 规范做法：通过稳定接口封装内部状态，消费方仅在 Layout 阶段重测而不重组
  @Stable
  class DynamicPaddingValues(horizontal: Dp, top: Dp, bottom: Dp) : PaddingValues {
      var horizontal: Dp by mutableStateOf(horizontal) internal set
      var top: Dp by mutableStateOf(top) internal set
      var bottom: Dp by mutableStateOf(bottom) internal set

      override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontal
      override fun calculateTopPadding() = top
      override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontal
      override fun calculateBottomPadding() = bottom
  }
  ```

### 1.3 多通道转场收敛为单一进度源（Single-Source Animation）
- **抽象要求**：同一转场或联动动效严禁维护多个并行 `mutableFloatStateOf`（如分别跟踪缩放、圆角、遮罩、内容透明、导航栏偏移）并手写 `withFrameNanos` 逐帧同步。必须收敛为**唯一进度源**（如 `expandProgress: Float`），其余所有通道均在 Draw / `graphicsLayer` 阶段通过纯函数实时派生。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：6 个独立状态 + 百行手写帧循环同步，状态易错位且每帧多通道触发失效
  class TransitionController {
      var expandProgress by mutableFloatStateOf(0f)
      var backdropAlpha by mutableFloatStateOf(0f)
      var contentAlpha by mutableFloatStateOf(0f)
      var cornerFactor by mutableFloatStateOf(1f)
      // ... 手写 withFrameNanos 循环逐帧更新 4~6 个状态
  }

  // ✅ 规范做法：单一进度源，派生通道零状态纯计算
  class TransitionController {
      private val expandAnim = Animatable(0f)
      val expandProgress: Float get() = expandAnim.value

      fun backdropAlpha(): Float = (expandProgress / 0.4f).coerceIn(0f, 1f)
      fun contentAlpha(): Float = ((expandProgress - 0.15f) / 0.5f).coerceIn(0f, 1f)
      fun cornerFactor(): Float = 1f - expandProgress.coerceIn(0f, 1f)
  }
  ```

### 1.4 瞬态转场宿主采用非订阅快照读取（One-Shot Snapshot Isolation）
- **抽象要求**：飞书、弹窗展开、共享元素遮罩等瞬态转场浮层只消费进入瞬间的静态数据。严禁在转场宿主内通过 `collectAsState()` 订阅重型列表页的全局 `StateFlow`，避免动画期间任何后台状态变动（如进度更新、缓存刷新）引发转场层整树重组与掉帧。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：转场层订阅全量列表状态，动画期间后台数据一变就触发整层重组
  @Composable
  fun TransitionOverlay(viewModel: LibraryViewModel, activeId: Long) {
      val uiState by viewModel.uiState.collectAsState()
      val cover = uiState.items.firstOrNull { it.id == activeId }?.cover
      // ...
  }

  // ✅ 规范做法：触发瞬间读取非订阅快照并按 key 固化，转场期零重组干扰
  @Composable
  fun TransitionOverlay(snapshotProvider: (Long) -> TransitionSnapshot?, activeId: Long) {
      val snapshot = remember(activeId) { snapshotProvider(activeId) } ?: return
      // 全程仅消费不可变 snapshot
  }
  ```

---

## 规范二：三阶段隔离、零重排合成与零人为延迟（Pipeline Isolation & Zero Latency）

### 2.1 高频动效与尺寸变形下沉至 GPU 合成层（Zero-Relayout GPU Offload）
- **抽象要求**：随手势拖拽、滚动或转场动画连续变化的位移、缩放、圆角裁切与透明度，必须全部在 Draw / Render 阶段通过 `Modifier.graphicsLayer` 完成。**严禁**在高频动画中动态修改 `Modifier.padding()`、`Modifier.size()`，或在 `Modifier.layout` 中每帧重写 `Constraints.fixed(w, h)` 及每帧构造自定义 `Shape`/`Outline`——应按目标终态尺寸一次性固定测量，全过程纯 GPU 变换（0 Measure / 0 Layout / 0 Outline 分配）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：120Hz 动画每帧触发全子树重测重排，且每帧分配新 Outline 对象
  Box(
      modifier = Modifier
          .layout { measurable, _ ->
              val p = lerpRect(sourceRect, targetRect, controller.expandProgress)
              val placeable = measurable.measure(Constraints.fixed(p.width.toInt(), p.height.toInt()))
              layout(placeable.width, placeable.height) { placeable.place(p.left.toInt(), p.top.toInt()) }
          }
          .clip(MorphingShape(controller.cornerFactor()))
  )

  // ✅ 规范做法：按目标尺寸一次性固定测量，全动画在 graphicsLayer 纯 GPU 合成
  Box(
      modifier = Modifier
          .size(targetWidthDp, targetHeightDp)
          .graphicsLayer {
              val p = controller.expandProgress
              val curRect = lerpRect(sourceRect, targetRect, p)
              transformOrigin = TransformOrigin(0f, 0f)
              translationX = curRect.left
              translationY = curRect.top
              scaleX = curRect.width / size.width.coerceAtLeast(1f)
              scaleY = curRect.height / size.height.coerceAtLeast(1f)
              clip = true
              shape = RoundedCornerShape(cornerRadiusPx * (1f - p))
          }
  )
  ```

### 2.2 实时遮罩与动态笔刷的数学同步（Zero-Latency Draw Cache）
- **抽象要求**：随手势直接联动的视觉效果（如滚动羽化、阴影衰减、动态蒙版），必须在 `Modifier.drawWithCache` 内直接以纯数学函数映射手势 Offset。严禁使用 `LaunchedEffect + Animatable` 等协程调度桥接，消除 1~2 帧相位差与穿帮。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：协程调度引发相位差，快速滑动时内容暴露穿帮
  LaunchedEffect(scrollOffset) {
      featherAlpha.animateTo(computeAlpha(scrollOffset))
  }

  // ✅ 规范做法：在 Draw 阶段纯数学实时映射，并在首行短路防御
  Spacer(
      modifier = Modifier.fillMaxSize().drawWithCache {
          if (!enabled) return@drawWithCache onDrawBehind {}
          val brush = createFeatherBrush(size)
          onDrawBehind {
              if (!enabled) return@onDrawBehind
              val alpha = (currentScrollOffset / thresholdPx).coerceIn(0f, 1f)
              if (alpha > 0.001f) drawRect(brush = brush, alpha = alpha)
          }
      }
  )
  ```

### 2.3 宿主创建即同步直推，拔除跨帧跳板与虚假幕布（Zero-Artificial-Latency Launch）
- **抽象要求**：嵌入原生 View（如 `AndroidView` / `WebView`）或首帧加载管线时，严禁把本可在 `factory` / 实例领出阶段同步触发的首帧指令拖延到下一帧 `LaunchedEffect`；同时，数据就绪后应立即呈现，严禁在内容已经就绪后再叠加人为延迟（如 120ms~200ms 幕布淡出或 `SettleHold` 保持期），并跳过空参数的无用首帧 IPC。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：factory 建完后空等下一帧 LaunchedEffect 才派发首帧，就绪后还盖 120ms 幕布淡出
  AndroidView(factory = { ctx -> acquireEngineView(ctx) })
  LaunchedEffect(engineReady) {
      controller.dispatchInitialContent() // 白白多等 1~2 帧
      controller.applySearchHighlight(emptyList()) // 空负载无用 IPC
  }
  val curtainAlpha by animateFloatAsState(if (stageReady) 0f else 1f, tween(120))

  // ✅ 规范做法：领出实例当场同步直推首帧，跳过空载指令，就绪即零延迟直出
  AndroidView(
      factory = { ctx ->
          acquireEngineView(ctx).also { view ->
              controller.attachAndDispatchImmediately(view)
          }
      }
  )
  // stageReady 为 true 时直接撤除占位，无多余淡出幕布与空载 IPC
  ```

---

## 规范三：测量契约与生命线防御（Measure Purity & Invariants）

### 3.1 测量阶段严禁状态副作用（Side-Effect-Free Measure Policy）
- **抽象要求**：`Layout` 的 Measure Policy 必须是纯函数。严禁在测量代码块内向任何外部 Compose State 写入数据（如 `state.value = height`），否则破坏快照隔离并可能引发重测循环。尺寸观测应交由 `Modifier.onSizeChanged` 在布局完成后规范回写。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：在 MeasurePolicy 内部修改 State，破坏快照隔离
  Layout(content = { ... }) { measurables, constraints ->
      val placeables = measurables.map { it.measure(constraints) }
      measuredHeightState.value = placeables.maxOf { it.height } // 严重反模式
      layout(constraints.maxWidth, constraints.maxHeight) { ... }
  }

  // ✅ 规范做法：Measure 阶段只做测量与放置；外部状态交由 onSizeChanged 捕获
  Layout(content = { ... }) { measurables, constraints ->
      val placeables = measurables.map { it.measure(constraints) }
      layout(constraints.maxWidth, constraints.maxHeight) {
          placeables.forEach { it.place(0, 0) }
      }
  }
  ```

### 3.2 复合多槽位布局必须定义语义常数字典（Semantic Slot Constants）
- **抽象要求**：在自定义多槽位 `Layout(contents = listOf(...))` 中，严禁使用裸数字索引解包 `measurables`。必须定义强语义命名常量字典，避免增删插槽时引发静默错位。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：裸数字索引极易在调整槽位顺序时静默错位
  val content = measurables[0]
  val topBar = measurables[2]

  // ✅ 规范做法：定义语义常数字典
  private const val SlotContent = 0
  private const val SlotFeather = 1
  private const val SlotTopBar = 2

  val contentMeasurables = measurables[SlotContent]
  val topBarMeasurables = measurables[SlotTopBar]
  ```

---

## 规范四：架构收敛、物理边界穿透与反微优化护栏（Architecture Consolidation）

### 4.1 合并分裂物理槽位，用 `zIndex` 替代多宿主状态膨胀（Slot Unification）
- **抽象要求**：同一重型目标界面（如全屏播放器、阅读器、编辑器）严禁因为进入方式不同（如共享元素封面展开 vs 常规路由推进）而拆成两个独立的组合槽位。槽位分裂会迫使状态机组合爆炸、衍生大量互斥布尔标志并诱发重型实例意外重建——必须合并为**单一稳定槽位**，仅通过 `Modifier.zIndex` 动态调控层级。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：同一目标分裂在两个槽位，状态机膨胀为 8 态并衍生 isHostA/isHostB 耦合
  Box {
      if (state.isCoverHost) TargetHost(route)   // 槽位 2
      RegularStack()                             // 槽位 3
      if (state.isNormalHost) TargetHost(route)  // 槽位 4
  }

  // ✅ 规范做法：合并为单一稳定槽位，按 zIndex 动态分层，状态机压回最小完备集
  Box {
      RegularStack(modifier = Modifier.zIndex(if (stage.isSuspendedUnderRegular) 2f else 0f))
      stage.activeRoute?.let { route ->
          TargetHost(
              route = route,
              modifier = Modifier.zIndex(if (stage.isSuspendedUnderRegular) 0f else 1f),
          )
      }
  }
  ```

### 4.2 突破父容器物理限制的层级提升（Layer Lifting）
- **抽象要求**：当子元素的动态视觉需要突破父容器不可穿透的物理限制（如 `Surface` 的 `clipToBounds` 裁剪、阴影溢出）时，严禁在父容器内做脆弱样式对抗。必须将该元素提升为与父容器平级的独立兄弟图层，交由根级脚手架统一编排。
- **配对示例**：
  ```mermaid
  flowchart TD
      subgraph AntiPattern["🚫 错误做法：受制于 TopAppBar 内部 Surface 裁剪"]
          TopBarWithTitle["TopAppBar (Surface clipToBounds=true)"] --> CollapsingTitle["大标题 (展开放大时被物理硬切裁断)"]
      end

      subgraph GoldenPattern["✅ 规范做法：层级提升为平级浮动图层"]
          ScaffoldRoot["Scaffold 根级 Layout"] --> FloatingTitle["独立浮层大标题 (SlotMorphingTitle)"]
          ScaffoldRoot --> TransparentTopBar["透明顶栏操作区 (SlotTopBar)"]
      end
  ```

### 4.3 核心生命周期与手势总线绝不耦合可选特性（Lifeline Decoupling）
- **抽象要求**：系统的核心事件总线（`NestedScrollConnection`、预测式返回拦截、生命周期监听）是维持交互不变式的基础设施，必须在根容器无条件挂载，严禁置于可选视觉开关的条件分支内。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：手势连接与视觉开关耦合，关闭特效时折叠手势随之失效
  val modifier = if (featherEnabled) {
      Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
  } else {
      Modifier
  }

  // ✅ 规范做法：手势总线无条件全局挂载，视觉特性独立按需渲染
  val scaffoldModifier = modifier
      .fillMaxSize()
      .nestedScroll(scrollBehavior.nestedScrollConnection)
  ```

### 4.4 禁止在高频列表项挂载投机性常驻指针协程（No Speculative Per-Item Pointer Coroutines）
- **抽象要求**：严禁为了博取几十毫秒的按压投机预热，在 `LazyColumn` / `LazyVerticalGrid` 的每张卡片上挂载 `Modifier.pointerInput` 监听 `ACTION_DOWN` 并跨多层 UI 透传预热回调。此类“因小失大”的微优化会在列表滚动时高频创建/销毁 `SuspendingPointerInputModifierNode` 协程、在滑动误触时触发无谓 IO，并在工程内扩散大量样板参数。预热应收敛至低频高确定性时机（如冷启动恢复、页面首次展示、高频最近项）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：每张列表卡片挂常驻 pointerInput 协程，滚动建毁开销大且 10+ 文件被迫透传回调
  BookCard(
      modifier = Modifier.pointerInput(book.id) {
          awaitEachGesture {
              awaitFirstDown(requireUnconsumed = false)
              onPressDownPrewarm(book.id) // 滑动起手即误触 IO，且换来的收益极微弱
          }
      }
  )

  // ✅ 规范做法：卡片零常驻协程、零预热透传；预热收敛至高确定性入口（如冷启/详情页）
  BookCard(onClick = { onOpenBook(book.id) })

  // 详情页展示时执行一次性后台纯 IO 数据预热
  LaunchedEffect(bookId) {
      prewarmBookData(bookId)
  }
  ```
