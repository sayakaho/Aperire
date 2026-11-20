# Jetpack Compose 架构与性能优化规范指南

> 本指南为 `code-optimizer` 通用方法论在 **Jetpack Compose** 技术栈下的工程特化实战规范。每一个规范均由**抽象架构要求**与**正反对比代码示例**配对构成，用于指导声明式 UI 的架构解耦、防重组优化与高频交互性能保障。

---

## 规范一：状态提升与单一事实源（State Hoisting & SSOT）

### 1.1 区分独立状态与纯计算派生（Derived State vs. Duplicated State）
- **抽象要求**：严禁在组件中开辟额外的 `MutableState` 存储可由现有输入或状态计算得出的数据。凡能通过纯计算属性或简单表达式推导的结果，坚决不进行状态持久化或在事件回调中反向回写，杜绝状态分裂（Split-Brain）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：维护双重数据源并在回调中同步更新，引发二次重测与抖动
  val topBarHeightState = remember { mutableIntStateOf(0) }
  AperireTopAppBar(
      modifier = Modifier.onSizeChanged { size ->
          topBarHeightState.intValue = size.height // 破坏单一真实源
      }
  )

  // ✅ 规范做法：基于契约确定性计算，保持单一定义源 (SSOT)
  val topBarHeight = windowInsets.getTop(density) + TopAppBarDefaults.ContainerHeight
  ```

### 1.2 动态参数下沉与重组穿透隔离（Deferred State Reads）
- **抽象要求**：对于高频或动态变化的参数（如随软键盘或手势伸缩的内边距），严禁将原始值直接传给整个子树。必须封装在实现了稳定接口的对象内部（如使用属性委托实现的 `PaddingValues`），将状态读取推迟到 Layout 或 Draw 阶段，阻止状态变更穿透引发大范围整树重组。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：直接传递数值，每次高度变化都导致 content 内部子树全部重组
  @Composable
  fun Scaffold(topPadding: Dp, content: @Composable () -> Unit)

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

---

## 规范二：三阶段隔离与管线单向性（Pipeline Phase Isolation）

### 2.1 高频手势动效下沉至渲染阶段（Render-Phase Animation）
- **抽象要求**：任何随手势拖拽、滚动或连续事件变化的视觉属性（位移、缩放、透明度），必须在 Draw/Render 阶段执行（使用 `Modifier.graphicsLayer`）。严禁在高频手势过程中动态更新 `Modifier.padding()` 或 `Modifier.size()`，杜绝逐帧触发 Compose 的 Measure & Layout（重排）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：在滑动事件中修改 padding，每一帧都强制触发 Layout 重排
  val scrollOffset = scrollState.value
  Box(modifier = Modifier.padding(top = (baseTop - scrollOffset).dp))

  // ✅ 规范做法：利用 graphicsLayer 纯图层变换，零重组、零重排
  Box(
      modifier = Modifier.graphicsLayer {
          translationY = (baseTopPx - scrollOffsetPx).coerceAtLeast(minTopPx)
          scaleX = computeScale(scrollOffsetPx)
          scaleY = scaleX
      }
  )
  ```

### 2.2 实时遮罩与动态笔刷的数学同步（Zero-Latency Draw Cache）
- **抽象要求**：随手势直接联动的视觉效果（如滚动羽化、阴影衰减、动态蒙版），必须在绘制缓存修饰符（`Modifier.drawWithCache`）内直接通过纯数学函数将手势 Offset 映射为绘制参数。严禁引入协程驱动的调度器（如 `LaunchedEffect + Animatable`），消除 1~2 帧的调度延迟（相位差与白边暴露）。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：协程调度引发相位差，快速滑动时内容暴露穿帮
  LaunchedEffect(scrollOffset) {
      featherAlpha.animateTo(computeAlpha(scrollOffset))
  }

  // ✅ 规范做法：在 Draw 阶段纯数学实时映射，并在首行进行短路防御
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

---

## 规范三：测量契约与生命线防御（Measure Purity & Invariants）

### 3.1 测量阶段严禁状态副作用（Side-Effect-Free Measure Policy）
- **抽象要求**：`Layout` 的 Measure Policy 必须是纯函数。严禁在测量代码块内向任何外部 Compose State 写入数据（如 `state.value = height`），否则会破坏快照隔离，甚至引发重测循环。尺寸更新应交由 `Modifier.onSizeChanged` 在布局完成后规范回写。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：在 MeasurePolicy 内部修改 State，破坏快照隔离
  Layout(content = { ... }) { measurables, constraints ->
      val placeables = measurables.map { it.measure(constraints) }
      measuredHeightState.value = placeables.maxOf { it.height } // 严重反模式
      layout(constraints.maxWidth, constraints.maxHeight) { ... }
  }

  // ✅ 规范做法：Measure 阶段只做测量与放置；外部状态交由 onSizeChanged 布局后捕获
  Layout(content = { ... }) { measurables, constraints ->
      val placeables = measurables.map { it.measure(constraints) }
      layout(constraints.maxWidth, constraints.maxHeight) {
          placeables.forEach { it.place(0, 0) }
      }
  }
  ```

### 3.2 复合多槽位布局必须定义语义常数字典（Semantic Slot Constants）
- **抽象要求**：在自定义多槽位 `Layout(contents = listOf(...))` 中，严禁使用裸数字索引（Magic Numbers）解包 `measurables`。必须统一定义强语义的命名常量字典，防止增删插槽或调整顺序时引发静默错位。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：使用裸数字索引解包，极其脆弱且不可读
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

## 规范四：架构解耦与物理边界穿透（Decoupling & Boundary Lifting）

### 4.1 突破父容器物理限制的层级提升（Layer Lifting）
- **抽象要求**：当子组件的视觉表现在动态过程中需要突破父容器尺寸或硬件边界（如裁剪、阴影溢出、跨层级折叠），而父容器存在不可穿透的限制（如 Surface 的 `clipToBounds`）时，严禁在父容器内部进行脆弱的样式对抗。必须将该元素提升为与父容器平级的独立兄弟图层，交由根级脚手架统一编排与放置。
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

### 4.2 核心生命周期与手势总线绝不偶联可选特性（Lifeline Decoupling）
- **抽象要求**：系统的核心事件总线（如 `NestedScrollConnection`、物理返回拦截、生命周期监听）是维持系统交互不变式的基础设施，必须在根容器无条件挂载，严禁置于可选特性（如视觉羽化、背景开关）的条件分支内。
- **配对示例**：
  ```kotlin
  // 🚫 错误做法：手势连接与羽化开关耦合，导致关闭羽化时标题折叠手势中断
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
