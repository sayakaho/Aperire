# Aperire 软件架构与核心系统设计

本文档详细阐述 **Aperire** 的软件架构、领域模型设计、单轨阅读器渲染引擎、数据持久化机制与 Material 3 Expressive (MD3E) 设计系统的工程落地规范。

---

## 模块文档索引 (Subsystems & Modules)

本项目架构文档遵循信息金字塔编排准则，将各子模块的架构设计、数据流、时序图与实现规范独立拆分为专项文档。请根据需要查阅对应子域：

| 模块序号 | 模块名称 | 专项架构文档 | 核心职责与关键抽象 | 涉及核心路径 |
| :---: | :--- | :--- | :--- | :--- |
| **00** | **物理代码架构** | [directory-structure.md](directory-structure.md) | 全局物理目录拓扑、包级设计不变式、选址决策树与测试镜像规范 | `domain/`, `data/`, `ui/`<br/>`web-reader/` |
| **01** | **TXT 数据流与 HTML 管道** | [txt-pipeline.md](txt-pipeline.md) | TXT 字符集嗅探、流式分章、O(1) 字节寻址与终端 HTML5 包装 | `data/parser/txt/`<br/>`domain/book/` |
| **02** | **统一 Web 阅读引擎** | [web-reader-engine.md](web-reader-engine.md) | 跨端 WebView 渲染微内核、单章原子舞台、双层缓存、终端结构契约与全双工手势阻尼 | `web-reader/src/`<br/>`ui/reader/` |
| **03** | **数据持久化与存储** | [data-persistence.md](data-persistence.md) | SAF 沙箱隔离存储、Room 响应式数据库 (伴生表/双轨进度/全量 ER)、DataStore 与硬件加密 | `data/repository/`<br/>`data/db/`, `data/parser/` |
| **04** | **多设备云同步网络** | [cloud-sync.md](cloud-sync.md) | 弱网多端最终一致性、时钟漂移保护 LWW、双轨进度收敛与 Google Drive / OneDrive / WebDAV / S3 协同 | `data/remote/`<br/>`domain/system/` |
| **05** | **官方扩展与发现引擎** | [extensions.md](extensions.md) | TypeScript 扩展 SDK、QuickJS 沙箱运行时、域名白名单、加密 Cookie 登录、EPUB3 离线缓存与 CDN 热更新 | `extensions/`<br/>`data/extension/`, `ui/discover/` |

---

## 0. 架构文档图表编排准则

为避免技术文档陷入“全知视角综合征”（Kitchen-Sink Diagram）导致图表节点爆炸与连线蜘蛛网化，本项目技术文档严格遵循**信息金字塔三层编排规范**：

```text
┌────────────────────────────────────────────────────────┐
│  L1. 系统边界总览图                                    │
│      • 目标：8~12 个节点，回答“全局由谁组成、跨端怎么交界”│
│      • 约束：只画系统/端边界与粗粒度组件，绝对禁止写实现细节│
├────────────────────────────────────────────────────────┤
│  L2. 内部模块分层架构图                                 │
│      • 目标：12~18 个节点，回答“内部代码子域如何划分与分层”│
│      • 约束：用 Subgraphs 分层收敛连线，禁止跨层蜘蛛网连线 │
├────────────────────────────────────────────────────────┤
│  L3. 运行时时序流图                                     │
│      • 目标：用 Sequence Diagram 专门表达动态生命周期与锁 │
│      • 约束：动静彻底分离，绝对禁止在静态拓扑图里画时序流   │
├────────────────────────────────────────────────────────┤
│  L4. 模块实现细节矩阵                                   │
│      • 目标：节点回归“纯符号化”，实现细节交还给正文表格/列表 │
│      • 约束：节点里最多放名字与一行职责，禁止塞具体实现逻辑 │
└────────────────────────────────────────────────────────┘
```

1. **L1. 系统边界总览图**：单图控制在 8～12 个节点，回答“全局由哪些子系统/端边界组成，粗粒度跨端如何协作”。只展示系统/分层边界与主要门面，绝对禁止堆叠底层类名与实现细节。
2. **L2. 领域模块分层架构图**：单图控制在 12～18 个节点，回答“内部代码子域如何划分、职责分工与依赖单向流”。**用分层容器 (Subgraphs) 代替全网状连线**。子模块间的交叉依赖由所在逻辑层（如 Rendering Pipeline / Support Layer）统一对外交互，杜绝跨层直接全互联。
3. **L3. 运行时时序流图**：使用 `sequenceDiagram` 专门表达一次完整业务操作（如跳章、加载、状态锁）的异步生命周期与回执闭环。**动静彻底分离**，绝对禁止在静态拓扑图里画时序步骤或混淆调用流。
4. **L4. 符号化节点与正文细节下沉**：节点仅保留名称（如 `StageManager`、`Container`），具体的方法名、CSS 属性、算法逻辑一律下沉至 Markdown 正文的表格或列表中维护，兼顾图表呼吸感与文字高可读性。

---

## 1. 宏观系统架构与分层设计

### 1.1 系统边界与总览图

```mermaid
flowchart LR
    Host["Host Env<br/>(MainActivity)"]
    WebReader["Web Reader Engine<br/>(TS / WebView)"]
    Extensions["Extension Engine<br/>(SDK / QuickJS)"]

    subgraph App ["Aperire App"]
        direction TB
        UI["Presentation Layer<br/>(Compose / ViewModel)"]
        Nav["Navigation<br/>(NavGraph)"]
        Domain["Domain Layer<br/>(Pure Kotlin)"]
        Data["Data Layer<br/>(Room / DataStore)"]

        UI <--> Nav
        UI -->|"StateFlow / Intent"| Domain
        Domain -->|"Format Contracts"| Data
    end

    Host --> UI
    Host -.->|"Pre-warm & Bridge"| WebReader
    UI -.->|"Virtual Domain Bridge"| WebReader
    Data <-->|"Sandboxed Host Bridge"| Extensions
```

### 1.2 内部模块分层架构图

```mermaid
flowchart TD
    subgraph Presentation ["Presentation Layer (ui)"]
        direction TB
        MainUI["MainScreen / Tabs"]
        NavGraph["Type-Safe NavGraph<br/>(kotlinx.serialization)"]
        ReaderUI["ReaderScreen / ReaderCanvas"]
        ViewModels["ViewModels<br/>(Bookshelf / Reader)"]

        MainUI --> NavGraph
        ReaderUI --> NavGraph
        NavGraph --> ViewModels
    end

    subgraph Domain ["Domain Layer (domain)"]
        direction TB
        Models["Core Models<br/>(Book / Settings)"]
        Math["Math Operators<br/>(SeekMath / TapZoneMath)"]
        Protocol["Bridge Protocol<br/>(EpubBridgeProtocol)"]
    end

    subgraph Data ["Data Layer (data)"]
        direction TB
        Repo["BookRepository (SSOT)"]
        DB["Room Database"]
        Store["DataStore Preferences"]
        Parser["Parser Pipeline<br/>(Txt / Epub / Mobi)"]

        Repo --> DB
        Repo --> Store
        Repo --> Parser
    end

    subgraph WebReader ["Web Reader (TypeScript)"]
        TSBridge["TS Bridge (protocol.ts)"]
        Stage["Stage Orchestrator"]
        TSBridge --> Stage
    end

    Presentation -->|"User Intent"| Domain
    Presentation -->|"Observes StateFlow"| Data
    Domain -->|"Format Rules"| Data

    ReaderUI -.->|"Web Bridge & Virtual Domain"| TSBridge
```

### 1.3 运行时时序流图

```mermaid
sequenceDiagram
    participant UI as Compose UI
    participant VM as BookshelfViewModel
    participant Repo as BookRepository
    participant DB as Room DB (DAO)

    %% 加载阶段
    UI->>VM: 初始化 / init
    VM->>Repo: flowBooks()
    Repo->>DB: SELECT * FROM books
    DB-->>Repo: Flow<List<BookEntity>>
    Repo-->>VM: Flow<List<BookModel>>
    VM-->>UI: StateFlow 更新驱动重组 (Recomposition)

    %% 交互阶段
    UI->>VM: onOpenBook(bookId)
    VM->>UI: Navigate to ReaderRoute

    %% 修改阶段（例如更新进度）
    UI->>VM: updateProgress(bookId, chapter, progress)
    VM->>Repo: saveProgress()
    Repo->>DB: UPDATE reading_progress
    DB-->>Repo: 触发 Room Invalidation Tracker
    Repo-->>VM: 自动下发新 Flow 节点
    VM-->>UI: 同步更新所有关联界面的阅读进度
```

### 1.4 模块职责矩阵与实现规范

| 层级 (Layer) | 真实代码目录 | 核心职责 | 输入 / 输出形态 | 核心架构红线 (Architectural Invariants) |
| :--- | :--- | :--- | :--- | :--- |
| **Presentation** | `app/src/main/.../ui/` | 声明式渲染，路由分发，StateFlow 订阅 | 输入: ViewModel StateFlow<br/>输出: User Intent Events | 严禁直接访问 DAO 或底层文件 I/O。动画与物理交互 100% 由原生 Compose 统管。 |
| **Navigation** | `ui/navigation/` | 安全类型路由定义，转场动画 | 输入: Navigation Events<br/>输出: Route / Screen | 严格使用 `kotlinx.serialization` 定义 Route，维护 SharedTransitionLayout 拓扑。 |
| **Domain** | `app/src/main/.../domain/` | 纯业务领域模型 (`book/`, `library/`, `system/`)、数学与手势算子 (`reader/math/`)、领域服务 (`reader/service/`)、跨端通信契约 (`reader/protocol/`) | 输入: Data Layer Entities<br/>输出: Pure Kotlin Models / Math Results | **100% 纯 Kotlin**，零 Android SDK 平台依赖（无 Context、无 View、无 Bitmap）。 |
| **Data** | `app/src/main/.../data/` | SSOT 真相源，Room / DataStore 持久化，文件解析与清洗管道，QuickJS 扩展运行时与热更管理 | 输入: Domain Intent<br/>输出: StateFlow / Terminal Structures | 严禁输出半成品结构。解析管道 (EpubChapterPipeline, TxtParser, ExtensionHtmlBridge) 必须产出开箱即用的终端结构 (`<section class="mr-chapter">`)。外部 SAF 文件导入时强制复制到沙盒私有存储；扩展请求严格受清单域名白名单限制。 |
| **Web Reader** | `web-reader/src/` | 全格式 (EPUB / MOBI / AZW3 / TXT / 在线连载) 排版栅格化与虚拟画布 | 输入: TS Protocol Message<br/>输出: DOM Rendering / Scroll Events | 不维护持久化状态源。纯受控组件，完全听从 Native 调度，零运行期 DOM 节点洗牌。 |
| **Extensions** | `extensions/` | 官方开源书源扩展与 TypeScript SDK（构建期打包 IIFE + SHA-256 清单，支持 CDN 热更） | 输入: Manifest & Source Site HTML/JSON<br/>输出: Typed RemoteWork / Chapter DTO | 零直接网络或存储权限，所有 HTTP / HTML / KV 操作必须经 Native 宿主桥接与域名白名单审查。 |

### 1.5 宿主环境与边到边全屏避让

宿主层 ([`MainActivity.kt`](../../app/src/main/java/com/dollchestra/aperire/MainActivity.kt)) 作为整个应用的根容器，承担了极简但关键的环境初始化与底层硬件分发职责。其核心架构设计完全遵循“轻量启动、异步预热、全浸润避让”的原则：

1. **Edge-to-Edge 全浸润避让与 SplashScreen**:
   - 启动时立即通过 `installSplashScreen()` 接管系统启动屏，随后调用 `enableEdgeToEdge()`，确保 Compose 根视图完全延伸至状态栏与导航栏下方。
   - 各子屏幕（如 `MainScreen` 的底部悬浮药丸）通过读取 `WindowInsets.navigationBars` 与 `mandatorySystemGestures` 的最大值，动态计算安全的 Bottom Padding，防止被系统手势小白条遮挡。
2. **硬件按键分发器 (VolumeKeyDispatcher)**:
   - 定义了 `VolumeKeyDispatcher` 接口并通过 `CompositionLocalProvider` (即 `LocalVolumeKeyDispatcher`) 将其提供给 Compose 树。
   - `MainActivity` 拦截 `onKeyDown` 与 `onKeyUp` 的音量键事件，分发给当前处于前台的阅读引擎（例如用于音量键翻页），避免违背 Compose 纯声明式设计范式的单例滥用。
3. **空闲期资源预热 (`AppWarmupCoordinator` / `ReaderEngineWarmup`)**:
   - 彻底摒弃在主线程直接初始化 WebView 造成的卡顿。由 [`AppWarmupCoordinator.kt`](../../app/src/main/java/com/dollchestra/aperire/AppWarmupCoordinator.kt) 统筹冷启动预热，在主线程空闲期调用 `ReaderEngineWarmup.warmupOnIdle(appContext)` 预启动 Chromium 内核并缓存持久化 App Shell (`shell.html`)，确保首次打开图书时“立等可取”。
4. **静态资源与首书异步预载**:
   - 在后台 IO 协程中异步预热静态资产与最近阅读书籍的数据分片（`ReaderEngineWarmup.warmupStaticAssets` / `prewarmBookData`），消除首开阅读器时的阻塞抖动。
5. **内存压力响应与回收**:
   - 在 `MainActivity.onTrimMemory(level)` 中调用 `ReaderEngineWarmup.trimMemory(level)`，在系统内存紧张时按级别回收预热池中的空闲 WebView 实例。
