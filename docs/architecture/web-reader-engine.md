# 统一 Web 阅读引擎与跨端渲染架构 (Web Reader Engine)

[← 返回架构总览](overview.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **Web 富文本与纯文本统一阅读引擎与跨端渲染架构**。该系统将 **Android 原生宿主中枢**（`ReaderCanvas`, `ReaderWebCanvas`, `ReaderCoverCanvas`, `BookAssetProvider`, `WebEngineController`, `WebEngineBridge`）与 **Web 渲染微内核**（`web-reader/src/` 编译产物 `reader-bridge.js`）熔铸为一个完整的闭环系统，实现全格式本地图书（EPUB / MOBI / AZW3 / TXT）与官方扩展在线连载的高性能光栅化渲染、分页/滚动/竖排 RTL 无刷新实时热重排与无缝手势交互。

---

## 1. 终端结构直出与章节舞台契约 (Terminal Structured Output & Stage Contract)

为杜绝二次 DOM 重排与中间转换带来的内存开销与跨平台表现漂移，Aperire 摒弃了基于 Kotlin 内存对象树的块级中间表达，全面推行 **数据层终端结构直出原则 (Terminal Structured Output)**。

### 1.1 核心设计准则

1. **数据层终结清洗**：所有格式（EPUB、MOBI、AZW3、TXT）的解析管道在 Data 层完成编码嗅探、分章、正文清洗、绝对路径变基与排版结构包装，向下游直接供给开箱即用、无须二次重组的合法 HTML5 文档流。
2. **排版样式绝对收敛**：正文节点不携带内联展示样式（如禁止硬编码全角空格缩进 `　　` 或裸像素间距），所有字号、行距、段距、首行缩进由 Web Reader CSS 全局变量系统统一调度。

### 1.2 标准章节节点规范 (`<section class="mr-chapter">`)

所有章节的顶层容器必须严格包装为统一格式：

```html
<section class="mr-chapter" id="chapter-$chapterIndex" data-chapter-index="$chapterIndex">
    <!-- 章节标题 (可选) -->
    <h2>第一章 标题文本</h2>
    
    <!-- 正文段落 -->
    <p>段落内容一...</p>
    <p>段落内容二...</p>
    
    <!-- 插图容器 (EPUB 或富文本) -->
    <div class="mr-image-container mr-block-img">
        <img class="viewport-img" src="/images/illus_1.jpg" width="1200" height="1600" alt="" />
    </div>
</section>
```

#### 属性契约：
- **`class="mr-chapter"`**：Web Reader 舞台管理器据此执行精准章节切片提取与单章舞台原子替换。
- **`id="chapter-$chapterIndex"` 与 `data-chapter-index`**：为 Web 微内核提供 $O(1)$ 的章节 DOM 索引，支持跨章寻址校验。
- **固有尺寸注入**：对于图片节点，必须在 Data 层通过图片头嗅探提取真实宽高并注入 `width` / `height` 属性，彻底根除渲染期的累积布局偏移（CLS）。

### 1.3 数据管道直出落地
- **EPUB 管道 (`EpubChapterPipeline`)**：
  - *多分卷正文合并*：当逻辑章节由多个 XHTML 文件组成时，在内存中完成 DOM 归并，并对锚点 ID 进行命名空间隔离。
  - *相对路径绝对化变基*：将所有 CSS `@import`、图片 `src`、音视频路径转换为以 `/` 开头的绝对沙盒根路径，由 `BookAssetProvider` 原位拦截流式供给。
  - *SVG 与脚本清洗*：剥离单图 SVG 冗余包装为标准 `<img>`，剥离全部第三方 `<script>` 注入，杜绝 XSS 与未知 JS 阻塞。
- **TXT 管道 (`TxtParser`)**：
  - *零拷贝字节寻址*：依据章节起始偏移量与长度，利用 `FileChannel` 直接读取字节切片。
  - *HTML 快速流式包装*：首行匹配标题转义为 `<h2>`，后续非空行转义为 `<p>`，外层包裹 `<section class="mr-chapter">`。
  - *确定性资源路径*：自动赋予虚拟相对路径 `chapter_${index}.html`，无缝接入虚拟域名拦截网关。
- **在线连载管道 (`ExtensionHtmlBridge` + `BookAssetProvider`)**：
  - *按需拉取与本地缓存命中*：阅读远程作品时，优先读取 `remote_chapter_cache` 命中的本地缓存文件；未命中时经 `ExtensionRepositoryManager` 拉取远程章节、通过 `ExtensionHtmlBridge` 清洗危险标签并保留 `<ruby>` 与着重号语义，包装为标准 `<section class="mr-chapter">` 写入缓存并返回。
  - *保守预加载策略*：对在线流式书籍限制激进的相邻章节并发预取，避免触发源站限流或浪费流量。

---

## 2. 系统边界、物理拓扑与端到端八大核心模块

### 2.1 跨端物理实体拓扑图

从宏观视角看，Android 原生宿主、Chromium 沙箱与底层沙盒归档三大物理实体跨越边界形成闭环：

```mermaid
flowchart LR
    subgraph UserInput ["用户交互入口"]
        Touch["用户屏幕触控<br/>(滑动 / 翻页 / 轻触)"]
        HardwareKey["物理音量键<br/>(硬件按键)"]
    end

    subgraph NativeContainer ["Android 原生宿主容器 (Compose / Native)"]
        MainActivity["按键拦截入口<br/>(音量键事件分发)"]
        Controls["辅助交互控件<br/>(悬浮控制坞 / 原生状态栏)"]
        CanvasCoord["画布协调器<br/>(原生封面与正文转场编排)"]
        CoverLayer["原生封面层<br/>(Chapter 0 原生封面)"]
        HostCanvas["渲染宿主容器<br/>(极薄 AndroidView 渲染底座)"]
        Indicator["悬浮阻尼指示器<br/>(全双工边界拉伸指示)"]

        subgraph L2Engine ["状态与引擎中枢"]
            ReaderVM["业务状态中枢<br/>(业务 SSOT / 进度防抖持久化 / 生命周期)"]
            EngineController["引擎调度控制器<br/>(WebEngineController · 寻址状态机 · 切片调度)"]
            BridgeHandler["跨端事件网关<br/>(WebEngineBridge · JNI 边界防穿透)"]
        end

        AssetGate["本地资产网关<br/>(BookAssetProvider 虚拟域拦截供给)"]
        ZipArchive["沙盒归档句柄<br/>(EpubArchive / 沙盒文件流)"]
    end

    subgraph WebSandbox ["Chromium 沙箱"]
        WebKernel["Web Reader 渲染微内核<br/>(reader-bridge.js / L0~L6 架构)"]
    end

    %% 交互流
    Touch -->|"水平模式捕获"| WebKernel
    Touch -->|"垂直正文 120fps 滚动"| WebKernel
    Touch -->|"垂直边界越界截断"| HostCanvas
    HardwareKey --> MainActivity --> CanvasCoord -->|"TurnPage"| EngineController --> BridgeHandler --> WebKernel
    WebKernel -->|"TAP_CENTER 唤醒"| BridgeHandler --> EngineController --> ReaderVM --> Controls
    CoverLayer -.->|"150ms 淡出消融"| HostCanvas

    %% 跨端通信流与状态驱动
    EngineController --> BridgeHandler -->|"Inbound 指令 (JS 评估)"| WebKernel
    WebKernel -->|"Outbound 事件 (ReaderBridge)"| BridgeHandler -->|"事件派发"| EngineController
    EngineController -->|"寻址完成 Ack / 切章"| ReaderVM
    WebKernel -->|"水平 DampedPull 进度"| BridgeHandler --> EngineController --> Indicator
    HostCanvas -->|"垂直 EdgeEffect & 阻尼"| Indicator

    %% 资产流
    ReaderVM -->|"持有并管理生命周期"| ZipArchive
    WebKernel <-->|"虚拟 HTTP GET 请求"| AssetGate <-->|"安全预检读取"| ZipArchive
```

---

### 2.2 端到端八大核心功能模块协作拓扑图

```mermaid
flowchart TB
    subgraph UIChromeSpace ["外壳与沉浸域 (Shell & Presentation)"]
        M2["<b>M2 外壳控制与沉浸视口</b><br/>(Shell & Immersion)"]
        M8["<b>M8 零白屏启动与共享转场</b><br/>(Cover & Transition Engine)"]
    end

    subgraph CoreEngineSpace ["核心排版与状态控制中枢 (Core Engine & State)"]
        M1["<b>M1 手势与交互控制</b><br/>(Gestures & Input) [基准]"]
        M3["<b>M3 统一画布与排版渲染</b><br/>(Unified Layout & Canvas)"]
        M4["<b>M4 寻址导航与防倒流状态机</b><br/>(Navigation & Epoch Watchdog)"]
        M6["<b>M6 样式主题与动态排版</b><br/>(Theme & Dynamic Typography)"]
    end

    subgraph HostGatewaySpace ["跨端通信与资产管道 (Host Gateways & Pipeline)"]
        M5["<b>M5 跨端通信与切片调度</b><br/>(IPC Bridge & Slice Dispatcher)"]
        M7["<b>M7 本地资产供给与沙盒流式管道</b><br/>(Asset Pipeline & Virtual Host)"]
    end

    M1 -.->|"手势意图 / 阻尼进度"| M2
    M1 -->|"翻页动作 (0ms 本地/跨端)"| M3
    M1 -->|"阻尼越界切章"| M4
    M8 -->|"150ms 渐隐消融转场"| M3
    M4 <-->|"代际锁 / 寻址 Ack"| M5
    M6 -->|"CSS 变量切片下发"| M5
    M5 <-->|"强类型 Inbound / Outbound"| M3
    M7 -->|"虚拟网络 https://reader.aperire.local/ 流式拦截"| M3
```

---

### 2.3 八大核心功能模块 ✕ 全链路文件映射矩阵

| 模块代号与名称 | Native 端核心文件 | Web 微内核核心文件 | 核心契约与职责边界 |
| :--- | :--- | :--- | :--- |
| **M1 手势与交互控制**<br/>*(基准模块)* | [`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt)<br/>[`ReaderGestureMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderGestureMath.kt)<br/>[`DampedPullOverlay.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/DampedPullOverlay.kt)<br/>[`ReaderWebView.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderWebView.kt)<br/>[`ReaderHardwareEffects.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderHardwareEffects.kt) | [`web-reader/src/gestures.ts`](../../web-reader/src/gestures.ts) `[L5]` | **SSOT 纯数学模型 + 跨端对齐**<br/>Native 掌管物理常量（`72dp`）与垂直 120Hz 越界截断；Web 掌管水平拖拽、动画防抖与 0ms 本地热区判定；双端单元测试黄金矩阵防漂移。 |
| **M2 外壳控制与沉浸视口** | [`ReaderScreen.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderScreen.kt)<br/>[`ReaderDock.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderDock.kt)<br/>[`ReaderStatusBar.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderStatusBar.kt)<br/>[`ReaderDockMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderDockMath.kt)<br/>[`ReaderUiState.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderUiState.kt)<br/>[`ReaderNavigationSheet.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/chrome/ReaderNavigationSheet.kt)<br/>[`ReaderSettingsPanel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/settings/ReaderSettingsPanel.kt) | *(无)* | **100% 原生 Compose 纯外壳**<br/>全屏 Insets 避让、屏幕常亮、带有退场动画生命周期的防穿透遮罩、悬浮 Dock、原生状态栏（电量/时钟广播监听与标准页换算）。 |
| **M3 统一画布与排版渲染** | [`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt)<br/>[`ReaderWebCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderWebCanvas.kt) | [`stage/paged-layout.ts`](../../web-reader/src/stage/paged-layout.ts) `[L4]`<br/>[`stage/scroll-layout.ts`](../../web-reader/src/stage/scroll-layout.ts) `[L4]`<br/>[`stage/cache.ts`](../../web-reader/src/stage/cache.ts) `[L4]`<br/>[`stage/types.ts`](../../web-reader/src/stage/types.ts) `[L4]`<br/>[`utils.ts`](../../web-reader/src/utils.ts) / [`motion.ts`](../../web-reader/src/motion.ts) `[L1]` | **正文排版光栅化**<br/>全格式（EPUB / MOBI / AZW3 / TXT）统一多栏分页、垂直滚动与竖排 RTL 装载（纯净单章原子替换 + 阻尼过冲切章）；单章独占活跃舞台与双级内存缓存（`ChapterCache`）。 |
| **M4 寻址导航与防倒流** | [`ReaderViewModel.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderViewModel.kt)<br/>[`ReaderUiState.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderUiState.kt)<br/>[`ReaderSeekMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderSeekMath.kt)<br/>[`ReaderPathMath.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/ReaderPathMath.kt)<br/>[`WebEngineController.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/WebEngineController.kt) | [`stage/index.ts`](../../web-reader/src/stage/index.ts) `[L4]` (`StageManager`)<br/>[`index.ts`](../../web-reader/src/index.ts) `[L6]` (`Mediator` 路由) | **代际状态锁与幂等寻址**<br/>自增 `seekRequestId` 状态锁防倒流，5.0s 看门狗超时兜底，进度 60ms 节流合并上报，SPA 异步跨章滑动平移。 |
| **M5 跨端通信与切片调度** | [`EpubBridgeProtocol.kt`](../../core/domain/src/main/java/com/dollchestra/aperire/domain/reader/EpubBridgeProtocol.kt)<br/>[`WebEngineBridge.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/WebEngineBridge.kt) | [`web-reader/src/bridge.ts`](../../web-reader/src/bridge.ts) `[L3]`<br/>[`web-reader/src/types.ts`](../../web-reader/src/types.ts) `[L0]` | **强类型 IPC 通信与防重排调度**<br/>Palette / Typography / Mode / Gestures 4 类快照 Hash 差量过滤，未就绪指令队列缓冲（`isClientReady`），JNI 边界异常熔断。 |
| **M6 样式主题与动态排版** | [`ReaderTheme.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/ReaderTheme.kt) | [`web-reader/src/theme.ts`](../../web-reader/src/theme.ts) `[L3]`<br/>[`web-reader/src/store.ts`](../../web-reader/src/store.ts) `[L2]` | **0 刷新即时 CSS 变量重排**<br/>响应式监听 `:root` 变量，暗色图片压暗系数映射，章节内联 CSS 垃圾回收机制。 |
| **M7 资产供给与沙盒管道** | [`EpubArchive.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubArchive.kt)<br/>[`EpubChapterPipeline.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubChapterPipeline.kt)<br/>[`EpubTocParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubTocParser.kt)<br/>[`EpubMetadataParser.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubMetadataParser.kt)<br/>[`BookAssetProvider.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookAssetProvider.kt)<br/>[`BookWebViewClient.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/BookWebViewClient.kt)<br/>[`ReaderEngineWarmup.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderEngineWarmup.kt) | *(无)* | **零落盘内存流式供给**<br/>TOC Range Slicing 权威目录分卷聚合、绝对路径变基、TXT 并发零锁切片、`https://reader.aperire.local/` 虚拟网络拦截供给、50MB 内存过载预检保护、预热池复用。 |
| **M8 零白屏启动与共享转场** | [`ReaderCoverCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCoverCanvas.kt)<br/>[`EpubCoverSniffer.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/parser/epub/EpubCoverSniffer.kt)<br/>[`ReaderCanvas.kt`](../../app/src/main/java/com/dollchestra/aperire/ui/reader/engine/ReaderCanvas.kt) | *(无)* | **首屏极致视觉连续性**<br/>书架卡片共享元素展开，Chapter 0 原生位图 120fps 瞬时呈现，后台静默预热正文，150ms 渐隐消融无缝交接。 |

---

### 2.4 Android 原生单向分层依赖规范与四大红线

```mermaid
flowchart TD
    UI["<b>视图与展现层 (UI Layer)</b><br/>ReaderScreen · chrome/ · engine/"]
    Controller["<b>业务状态与调度层 (Controller Layer)</b><br/>ReaderViewModel · WebEngineController"]
    Domain["<b>领域契约与纯算法 (Domain Layer)</b><br/>domain/reader/"]
    Data["<b>数据与资产管道 (Data Layer)</b><br/>data/parser/epub/ · Repository"]

    UI -->|"观察只读状态流 / 派发用户意图"| Controller
    Controller -->|"依赖协议契约 / 执行无状态数学计算"| Domain
    Controller -->|"驱动章节寻址 / 读取归档资产"| Data
    Data -.->|"交付终态结构化内容并映射为实体"| Domain
    UI -.->|"消费无状态纯数学与度量实体"| Domain
```

系统严格恪守以下四条架构红线（Architectural Invariants）：

1. **领域纯计算层（Domain）零框架依赖红线**：
   - 必须保持 100% 纯 Kotlin 逻辑，具备 100% 纯 JVM 单元测试覆盖率；
   - 严禁引入任何 Android 平台或 UI 框架类（无 `Context`、无 `View`、无 `Bitmap`、无 Compose UI 类型）。
2. **展现层（UI Layer）零越权 I/O 红线**：
   - Composable 视图树与 ViewModel 严禁直接执行底层 SAF 文件流或 Zip 归档 I/O，所有资产读写一律通过 Data 仓储管道隔离；
   - 禁止在 Composable 内部执行高耗时二分查找或断点计算。
3. **数据访问层（Data Layer）终态输出红线**：
   - 数据处理管道（`EpubChapterPipeline` 与 `TxtParser`）必须直接向虚拟网关输出已完成多分卷聚合、绝对路径变基与 `<section class="mr-chapter">` 包装的**终态结构化内容**，严禁将 DOM 二次拼装或重排负担留给下游 Web 引擎。
4. **状态与调度层（State Layer）代际锁与看门狗红线**：
   - 跨端异步切章寻址必须严格绑定单调递增的 `seekRequestId` 状态锁，在未收到 Web 端 `NavigationAck` 确认前锁定持久化以彻底防倒流；
   - 所有跨端异步握手必须配备超时自愈看门狗（默认 5.0s 超时兜底释放），杜绝死锁。

---

### 2.5 Web 渲染微内核单向无环编译 DAG 与三大导入禁令

```mermaid
flowchart TD
    L6["<b>L6 入口装配层 (index.ts)</b><br/>Mediator 路由 · 首屏配置注入 · 启动引导"]
    L5["<b>L5 交互调度层 (gestures.ts)</b><br/>触控状态机 · 阻尼物理量测 · 本地热区判定"]
    L4["<b>L4 舞台排版层 (stage/)</b><br/>StageManager 中枢 · 分页动效回弹闭环 · 垂直单章滚动流"]
    L3["<b>L3 呈现与通信网关 (bridge.ts / theme.ts)</b><br/>IPC 缓冲队列 · 纯 DOM 呈现 (:root 变量 / Class)"]
    L2["<b>L2 响应式状态中枢 (store.ts)</b><br/>SSOT 全局状态机 · 不可变切片 · subscribeKey 订阅"]
    L1["<b>L1 无状态工具与动效 (utils.ts / motion.ts)</b><br/>DOM 容器探查 · 位图 GPU 解码 · WAAPI 物理弹性曲线"]
    L0["<b>L0 底层契约与常量 (types.ts)</b><br/>数据模型 · 物理常量哨兵 · 纯枚举"]

    L6 --> L5 & L4 & L3 & L2
    L5 --> L4 & L3 & L2 & L1
    L4 --> L3 & L2 & L1
    L3 --> L2 & L0
    L2 --> L0
    L1 --> L0
```

三大导入禁令：
1. **L4 排版层彻底剥离 Bridge 禁令**：排版引擎自身 100% 剥离 Bridge，所有切章、跨端进度统一经回调由 `StageManager` 汇报，禁止直接 import `bridge.ts`。
2. **L3 单向呈现层严禁增设状态写入代理**：`theme.ts` 纯响应式订阅 Store 更新 DOM，严禁反向向 Store 注入修改。
3. **L0 底层契约绝对纯净零依赖**：只收归强类型接口声明与无副作用常量，严禁引入任何业务实现或 DOM 运行时操作。

---

## 3. L4 排版引擎内部协作与两级缓存 (`ChapterCache`)

```mermaid
flowchart TB
    StageManager["<b>StageManager (stage/index.ts)</b><br/>全局章节 SSOT 索引 · 视口尺寸/滚动监听 · 跨端切章统一汇报"]

    subgraph Engines ["排版执行引擎 (Layout Engines)"]
        Paged["<b>paged-layout.ts</b><br/>水平多栏分页 · fromX 平滑拖拽翻页 · 边界弹性回弹自闭环"]
        Scroll["<b>scroll-layout.ts</b><br/>垂直单章滚动 · 平滑按屏滚动 · 视口段落二分探查"]
    end

    subgraph Pipelines ["舞台流水线与隔离机制"]
        Cache["<b>cache.ts (ChapterCache)</b><br/>L1 内存原始清洗 HTML 字符串 (常驻)<br/>L2 活跃与邻章 StageEntry (滑动窗口 · 样式作用域提取)"]
    end

    StageManager --> Paged
    StageManager --> Scroll
    StageManager --> Cache
```

### 两级内存缓存机制 (`ChapterCache`)：
- **L1 纯字符串缓存**：常驻全书原始已清洗 HTML 字符串（零 DOM 树开销，极小内存占用）。
- **L2 活跃 StageEntry 缓存**：仅为当前活跃章节与前后相邻章节构建真实 DOM 解析产物及 Stage 状态，结合滑动窗口自动淘汰非相邻章节，配合图片异步预先 GPU 解码，防止长篇阅读时 DOM 树无界膨胀导致 OOM。

---

## 4. 运行时核心时序流图

### 场景 A：零白屏启动与双层画布转场时序

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Screen as ReaderScreen
    participant Cover as ReaderCoverCanvas
    participant WebCanvas as ReaderWebCanvas
    participant Warmup as ReaderEngineWarmup
    participant Web as Web Reader Kernel (TS)
    participant VM as ReaderViewModel

    User->>Screen: 点击书架卡片进入
    Screen->>Screen: 0ms 立即执行 hide(systemBars) 锁定沉浸视口

    par 前台：原生封面 120fps 共享展开 (若含封面章)
        Screen->>Cover: 挂载并渲染封面位图
        Cover-->>User: 极速承接 SharedTransition 展开动画
    and 后台：ReaderWebCanvas 静默预热正文
        Screen->>WebCanvas: 挂载 effectiveWebChapter = chapter[1]
        WebCanvas->>Warmup: acquire(context) 从预热池获取 WebView
        Warmup-->>WebCanvas: 返回已就绪的 ReaderWebView 实例
        WebCanvas->>Web: evaluateJavascript(APPLY_PALETTE / APPLY_TYPOGRAPHY & NAVIGATE_TO chapter[1])
        Note over Web: 消费内联 __initialReaderConfig 并通过 initReaderState 注入 L2 Store
        Web->>Web: 构建单章舞台并确保位图 GPU 解码
        Web->>WebCanvas: jsBridge.onNativeEvent("NAV_ACK")
        WebCanvas->>VM: onNavigationAck() 解锁就绪状态
    end

    User->>Cover: 点击右侧区域触发下一页
    Cover->>VM: switchChapter(1)
    VM->>Cover: 触发 AnimatedVisibility 150ms 淡出消融
    Note over Cover,WebCanvas: 封面渐隐离场，后台已预渲染完成的 WebCanvas 立等可取，实现 0 白屏瞬时转场
```

### 场景 B：排版设置实时热更新与 CSS 变量重排时序

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Dock as ReaderDock / Panel
    participant VM as ReaderViewModel
    participant Controller as WebEngineController
    participant Index as L6 index.ts
    participant Store as L2 readerStore
    participant Theme as L3 theme.ts

    User->>Dock: 调整字号 / 行距 / 主题色 / 翻页模式
    Dock->>VM: updateSettings(newSettings)
    VM->>VM: 持久化至 ReadingSettingsStore
    VM-->>Controller: 响应 settingsFlow 广播
    Controller->>Index: sendCommand(APPLY_PALETTE / APPLY_TYPOGRAPHY / SET_PAGE_MODE)
    Index->>Store: readerStore.update('palette' / 'typography' / 'layout')
    Store-->>Theme: 响应式切片通知 (subscribeKey)
    Theme->>Theme: 更新 :root CSS 变量与 HTML/Body Class (零 reload、不露白、保持滚动位)
    Dock-->>User: 弹簧动画平滑过渡至新排版
```

### 场景 C1：水平分页模式——全双工手势阻尼与跨端震动时序

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant Gestures as L5 gestures.ts
    participant Bridge as L3 bridge.ts
    participant WebCanvas as ReaderWebCanvas
    participant Indicator as DampedPullOverlay (Native)
    participant Haptic as Android HapticFeedback

    User->>Gestures: 在章首边界向右滑动 (触碰物理边界)
    Gestures->>Gestures: 触控状态机锁定为 'damped'，逐帧累积 72px 阻尼拉满进度 (0.0 ~ 1.0)
    Gestures->>Bridge: Bridge.onDampedPullProgress(progress, direction)
    Bridge->>WebCanvas: ReaderBridge.onNativeEvent("DAMPED_PULL", progress)
    WebCanvas->>Indicator: 驱动 Native 悬浮指示器平滑展开与弹性形变
    opt 达到 72px 临界阈值 (progress >= 1.0)
        Gestures->>Bridge: Bridge.onHaptic('boundary')
        Bridge->>WebCanvas: ReaderBridge.onNativeEvent("HAPTIC")
        WebCanvas->>Haptic: 触发系统轻柔触觉微震动
    end
    User->>Gestures: 松手释放触控 (touchend)
    Gestures->>Bridge: Bridge.onDampedPullRelease(triggered, direction)
    Bridge->>WebCanvas: ReaderBridge.onNativeEvent("DAMPED_RELEASE")
    WebCanvas->>Indicator: 触发弹簧物理回弹收起或执行切章跳转
```

### 场景 C2：垂直滚动模式——Android 12+ 原生 Stretch EdgeEffect 与手势截断闭环

```mermaid
sequenceDiagram
    autonumber
    participant User as 用户
    participant WebView as ReaderWebView (Native)
    participant Chromium as Chromium 合成器
    participant EdgeEffect as Android 12+ Stretch EdgeEffect
    participant Indicator as DampedPullOverlay (Compose)
    participant Haptic as Android HapticFeedback
    participant VM as ReaderViewModel

    User->>Chromium: 垂直上滑滚动正文 (120Hz 硬件加速，零 JS 拦截)
    Chromium-->>WebView: overScrollBy(deltaY > 0, scrollY >= scrollRangeY) 触底越界
    WebView->>WebView: 捕获 boundY，激活 isDampedActive = true

    loop 后续手指上滑拖拽 (isDampedActive 锁定)
        User->>WebView: MotionEvent.ACTION_MOVE
        Note over WebView,Chromium: 截断并 return true！绝不下发 Chromium，正文完全锁定不滚动
        WebView->>WebView: 累积 accumulatedOverscroll 与 progress (0.0 ~ 1.0)
        WebView->>EdgeEffect: onPullDistance(deltaDistance, displacement)
        EdgeEffect-->>WebView: draw(canvas) 触发 RenderNode Stretch Shader 行间距物理拉伸
        WebView->>Indicator: onOverscrollProgress(progress, "up") 指示器同步生长
        opt 达到阈值 (progress >= 1.0)
            WebView->>Haptic: performHapticFeedback(LongPress) 边界触感反馈
        end
    end

    alt 用户反向下滑取消
        User->>WebView: MotionEvent.ACTION_MOVE (反向下滑)
        WebView->>WebView: accumulatedOverscroll 严格递减，progress 减少
        WebView->>EdgeEffect: onPullDistance(负值增量) 行间距拉伸平滑反向缩回
        WebView->>Indicator: onOverscrollProgress(减少后 progress) 指示器同步回退
        opt 手指滑回触底原点 (rawPull <= 0)
            WebView->>EdgeEffect: finish() 彻底归零
            WebView->>WebView: isDampedActive = false，交还控制权，Chromium 恢复正文滚动
        end
    else 用户松手释放 (ACTION_UP)
        User->>WebView: MotionEvent.ACTION_UP
        WebView->>EdgeEffect: onRelease() 激活系统弹簧动画平滑弹平拉伸
        WebView->>Indicator: onOverscrollRelease(triggered) 驱动指示器淡出或切章
        opt 触发跨章 (triggered = true)
            WebView->>VM: currentOnNextChapter() 执行单章平滑切章
        end
    end
```

### 场景 D：全双工跨端通信与代际防倒流锁

```mermaid
sequenceDiagram
    autonumber
    participant Native as ReaderViewModel<br/>(业务中枢)
    participant Controller as WebEngineController<br/>(调度控制器)
    participant Bridge as WebEngineBridge<br/>(IPC 网关)
    participant Provider as BookAssetProvider<br/>(资产网关)
    participant Chromium as Chromium<br/>(V8 / JNI)
    participant TS as Web 微内核<br/>(bridge.ts / stage)

    Note over Native,TS: 阶段 1：首屏同步注入（无闪烁启动）
    Chromium->>Provider: 请求首屏 HTML (虚拟域)
    Provider-->>Chromium: 返回外壳，head 预埋 __INITIAL_CONFIG__ (含 chapterUrls 与 seekRequestId) 与 reader-bridge.js
    Chromium->>TS: DOMContentLoaded 前同步执行脚本
    TS->>TS: consumeInitialConfig()，注入 readerStore 并同步 :root CSS 变量
    TS->>TS: bootstrap() 离线构建首屏舞台，调用 markInboundReady()
    opt 存在有效首屏 requestId
        TS->>Bridge: ReaderBridge.onNativeEvent("NAV_ACK", {requestId, chapterIndex})
        Bridge->>Controller: 派发 NavigationAck，解锁 Native 就绪状态
    end

    Note over Native,TS: 阶段 2：入站指令差量分发
    Native->>Controller: Settings 切片广播 / 跨章 Seek (携带 seekRequestId)
    Controller->>Controller: 对 Palette / Typography / Mode / Gestures 四类切片做 Hash 比对
    opt 切片变更或主动寻址
        Controller->>Bridge: sendCommand(InboundCommand)
        Bridge->>Chromium: evaluateJavascript(window.onReaderCommand(quotedJson))
        alt 微内核已就绪
            Chromium->>TS: window.onReaderCommand(json)，带 try-catch 保护
            TS->>TS: handleReaderCommand() 更新 readerStore 或驱动 stageManager 跳转
        else 微内核未就绪
            Chromium->>TS: 写入 window.__mr_queue，待 markInboundReady() 时回放
        end
    end

    Note over Native,TS: 阶段 3：出站事件与闭环
    TS->>TS: 排版计算 / 触控 / 章节就绪
    par 进度 60ms 节流合并上报 (IPC 频次降低 >85%)
        TS->>Chromium: Bridge.onProgressUpdate(percent, block, chIdx, curPage, totPage)
    and 寻址完成确认
        TS->>Chromium: Bridge.notifyNavAck(requestId, chapterIndex)
    end
    Chromium->>Bridge: ReaderBridge.onNativeEvent(type, payloadJson) (JavaBridge 后台线程)
    Bridge->>Bridge: parseEvent() 反序列化为 ReaderOutboundEvent
    Bridge->>Controller: dispatchToMain，在主线程执行 onEvent(event)
    Controller->>Native: onProgressUpdate / onPageProgressChanged，更新 UiState
    Controller->>Native: onNavigationAck(requestId)，释放 activePendingEpoch 进度锁
```

---

## 5. 核心跨端运行机制深潜

1. **[M7 资产供给] 上下文动态置换与预热池复用 (`MutableContextWrapper`)**：
   - 为兼顾长按文本选择系统菜单所需的 Activity WindowToken 与避免后台持有引起的 Activity 内存泄漏，`ReaderWebCanvas` 配合预热池采用 `MutableContextWrapper` 方案。
   - 在应用启动或空闲阶段（`IdleHandler`），预热池使用 `ApplicationContext` 初始化 `ReaderWebView` 并预载 `about:blank` 激活 V8 与 GPU 管线；在挂载时动态将 `baseContext` 替换为当前 Activity；当 Composable 销毁时，立即断开 Activity 引用并重新挂载 `ApplicationContext`。
2. **[M3 排版渲染] 单章独占活跃舞台与双级内存缓存 (`#mr-active-stage` & `ChapterCache`)**：
   - 主舞台处于自然文档流中，高度完全随当前章节内容自适应伸缩，末尾留白精确为 0；
   - 改由轻量纯内存双级缓存架构托管：L1 全书常驻原始清洗 HTML 字符串（零 DOM 占用），L2 维护当前与邻章 StageEntry，结合滑动窗口自动回收与图片异步解码，消除无效重排并防止长篇内存膨胀。
3. **[M5 跨端通信] 入站通信缓冲队列机制 (Inbound Command Queue)**：
   - 在 Web 端微内核挂载与 DOM 完全就绪前，Android 宿主可能已提前发出 `NAVIGATE_TO` 或排版设置指令。
   - `bridge.ts` 内部引入 `isClientReady` 哨兵与 `pendingCommands` 队列：未就绪阶段接收的所有原生指令一律推入队列缓存；当首屏 DOM 就绪或 `bootstrap()` 运行完毕后，调用 `markInboundReady()` 依次执行冲刷（Flush），防止首屏加载期间由于时序竞态丢失指令。
4. **[M4 寻址导航] 单页应用 SPA 章节切换与单调递增 Epoch 状态锁**：
   - 跨章跳转统一由 `WebEngineController` 调度发送 `NavigateTo` 指令，驱动 Web 端内部执行 SPA 异步 Fetch 与单章舞台原子置换（Atomic Stage Swapping）。
   - 每次主动跳转携带单调递增的代际标识 `seekRequestId`。在 Web 端完成 DOM 挂载、图片 GPU 提前解码并回传 `NavigationAck` 之前，Native 锁定进度持久化，防止切章瞬间的瞬态旧滚动位置覆盖新章节进度。配合 5.0s 看门狗超时兜底机制，防止网络或脚本异常导致死锁。
5. **[M7 资产供给] 数据层终态结构化输出与本地虚拟域（`https://reader.aperire.local/`）供给**：
   - **TOC Range Slicing 规范分桶**：在 `EpubTocParser.kt` 中以 EPUB 2 NCX / EPUB 3 Nav 目录为唯一权威边界，彻底摒弃脆弱的启发式文件名连续性推导，将两个目录项之间的全部物理分卷无损聚合归入当前逻辑章节。
   - **绝对路径变基 (`rebaseRelativeUrls`)**：数据层预先将多分卷内的 `img[src]`、SVG `image[href]`、CSS `link[href]` 转换为以 `/` 开头的绝对沙盒根路径，彻底杜绝跨目录引用导致的 404；同时为 `<style>` 注入 `data-chapter-index` 作用域标记。
   - **零解压、首屏直出与内存保护**：底层 Data 管道在 XHTML `<head>` 预埋初始参数，Web 端在 `DOMContentLoaded` 前同步消费，实现首屏零闪烁瞬时呈现；所有的静态资产请求均被 `BookAssetProvider` 拦截并直接从 EPUB 压缩归档或 TXT `FileChannel` 中以流形式读取，单文件条目内置 50MB 预检防护，归档句柄生命周期由业务中枢收敛管理。
6. **[M1 手势交互] 双模手势仲裁、垂直滚动解耦与 Android 12+ 原生 Stretch EdgeEffect 闭环**：
   - **水平分页模式就地闭环**：短触由 `gestures.ts` 结合 L2 Store 本地通过几何算法裁决，0ms 极速翻页；滑动识别满足阈值就地驱动翻页动效并自闭环回弹。
   - **垂直滚动模式原生硬核闭环**：正文滚动彻底解耦，Web 端 `touchmove` 零拦截、零 `preventDefault()`，释放 Chromium 120Hz 硬件加速自主滚动；越界触底/触顶由 Native `ReaderWebView` 第一帧捕获后截断后续 `ACTION_MOVE`，正文冻结原位彻底防漂移；自持 `topEdgeEffect`/`bottomEdgeEffect` 驱动行间距物理拉伸，反向滑动平滑缩回，空手松开弹簧弹平。
7. **[M3 排版渲染] 统一舞台收敛与模式无缝即时切换机制**：
   - 将水平多栏分页与垂直滚动收敛至单一的 `StageManager` 统一控制器中，全局仅维护一套 `cache` 内存条目与并发队列。
   - 切换“翻页模式”与“垂直滚动”时零网络请求，直接复用内存中已解析好的 `StageEntry`，在 DOM 层面重新组织容器排版并精确恢复可见段落位置，毫秒级平滑瞬切。
8. **[M6 样式主题] 章节样式生命周期管理与内联 CSS 垃圾回收机制**：
   - 出版物各章节内联 CSS 在挂载 `<style>` 时绑定 `data-chapter-index`。
   - 在单章舞台原子置换、非连续跳章清理以及引擎销毁等全部阶段，自动触发 `removeChapterStyles(idx)`，彻底解决内联样式跨章污染与内存泄漏。
9. **[M1 手势交互 / M3 排版渲染] 阻尼物理切章与边缘遮罩渲染**：
   - 废除侵入正文 DOM 的分割线与多章拼接，统一由物理阻尼手势承载跨章流转，支持低 (56dp) / 中 (72dp) / 高 (96dp) 三档灵敏度；
   - 垂直滚动模式提供 28dp 顶部/底部边缘渐隐遮罩，自然柔化内容视口边缘硬切。
10. **[M2 外壳 / M3 画布] Native 状态分层与调度控制解耦**：
    - 调度控制器全面移交纯 Kotlin 的 `WebEngineController`，`ReaderWebCanvas` 降维为纯净的 AndroidView 渲染底座；跨端网关 `WebEngineBridge` 建立 JNI 边界异常熔断，确保主进程健壮性。
