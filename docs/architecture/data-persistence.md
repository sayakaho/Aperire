# 数据持久化与存储体系 (Data Persistence & Storage Architecture)

[← 返回架构总览](overview.md)

本文档详述 **Aperire** 处于核心数据流底层的存储、调度、解析与持久化体系，涵盖 SAF 零拷贝原位引用与沙箱隔离复制双模式、瘦身主表与 1:1 伴生清单隔离架构（方案 B `book_manifests`）、双轨阅读进度模型、Room 响应式数据库、7 大领域 DataStore 偏好存储、硬件级凭证加密（`CryptoEngine`）以及基于指纹的无冲突云同步编排。

---

## 1. 系统边界与总览图 (L1 System Boundary)

描绘外部文件系统、应用私有沙箱、入库解析管线、仓储防腐层、持久化数据库及配置中心的宏观数据流向：

```mermaid
flowchart TD
    SAF["外部存储 (SAF DocumentsContract)"]

    subgraph Core ["Aperire 核心数据中枢 (Data Core)"]
        direction TB
        Scanner["文件扫描 (BookScanner)"]
        Repo["仓储门面 (BookRepository / SSOT)"]
        Pipeline["解析流水线 (TxtParser / EpubPipeline)"]
        DB[("Room 数据库 (9 张核心表)")]
        Config[("DataStore 偏好 (7 个 Stores)")]

        Scanner -->|"导入"| Repo
        Repo <-->|"解析/舞台封装"| Pipeline
        Repo -->|"事务落库"| DB
        Repo <-->|"响应式配置"| Config
    end

    UI["表现层 (Compose UI / ViewModels)"]

    SAF -.->|"目录树"| Scanner
    SAF <-->|"I/O 流 / 探针"| Repo
    DB -->|"响应式 Flow"| UI
    UI -->|"用户操作"| Repo
```

---

## 2. 内部模块分层架构图 (L2 Subsystems Topology)

通过三层自顶向下的架构容器收敛网状依赖，使模块边界与依赖流向清晰呈现：

```mermaid
flowchart TD
    subgraph L1 ["1. 业务仓储与门面层 (Facade Layer)"]
        direction TB
        Provider["RepositoryProvider (全局单例定位器)"]
        BookRepo["BookRepository (业务总门面 · 缓存/探针自愈)"]
        SubRepos["专职仓储群<br/>CategoryRepo · AnnotationRepo · ContentLoader · CloudSyncRepo"]

        Provider --> BookRepo
        BookRepo --> SubRepos
    end

    subgraph L2 ["2. 解析与同步引擎层 (Engine Layer)"]
        direction LR
        Ingestion["本地解析流水线<br/>BookScanner · BookStorageHelper<br/>TxtParser · EpubChapterPipeline"]
        Sync["多端云同步网关<br/>SyncCoordinator · WebDavClient<br/>GoogleDriveClient"]
    end

    subgraph L3 ["3. 数据持久化与安全底座 (Storage & Security)"]
        direction LR
        RoomDB[("Room AppDatabase<br/>(9 张核心实体表 · 6 大 DAOs)")]
        DataStore[("DataStore Preferences<br/>(7 个配置域 Stores)")]
        Crypto["CryptoEngine<br/>(TEE 硬件加密)"]
        DataStore -.-> Crypto
    end

    L1 --> Ingestion
    L1 --> Sync
    Ingestion --> RoomDB
    Sync --> RoomDB
    L1 --> RoomDB
    L1 <--> DataStore
```

---

## 3. 核心设计准则与架构哲学

1. **大字段伴生隔离与防溢出原则 (Manifest Partitioning)**：
   - 彻底根治 SQLite 2MB `CursorWindow` 溢出与磁盘 I/O 放大；
   - 将 `description`（长简介）、`tocJson`（树状目录）、`illustrationsJson`（插图清单）等无上限大文本剥离至 1:1 伴生表 `book_manifests` 中，主表 `books` 仅保留轻量索引与元数据。书架列表查询绝不加载大 JSON，内存占用下降 80% 以上。
2. **双轨阅读进度模型 (Dual-Track Progress)**：
   - 严格物理隔离 **“恢复续读轨 (`resume*`)”** 与 **“单调已读轨 (`read*`)”**。前者记录用户离开时的瞬时视口用于下次打开精准复位，后者单调递增记录有效阅读的最远位置，根治了随意拖拽进度条误刷已读完成度的缺陷。
3. **级联安全不变量 (Cascading Invariants)**：
   - 所有附属表（章节、双轨进度、阅读历史、书签、高亮、分类交叉关联）均以 `bookId` 显式外键挂接在 `books(id)` 上，并配置 `ON DELETE CASCADE`。删除书籍时底层物理数据零残留。
4. **出版级单字加权与模糊锚点自愈 (Accurate Progress & Fuzzy Anchoring)**：
   - 章节表增加 `charCount`（有效纯文本字数），全书进度以字符数加权替代混杂 HTML 标签的粗糙字节估算；
   - 书签与划线笔记引入 `globalCharOffset` 与前后文各 15 字符的上下文锚点（`prefixText`/`suffixText`），配合 `FuzzyAnchoringEngine` 在重新分章或排版微调时实现 >99% 自动重定位。
5. **硬件级凭证安全隔离与防发呆设计**：
   - WebDAV 密码与云端令牌通过 AndroidKeyStore AES-256-GCM 硬件加密（`CryptoEngine`），密文带 `enc:v1:` 版本前缀，密钥托管于系统 TEE/StrongBox，严禁从沙盒导出；
   - 阅读历史表引入基于交互心跳累积的 `activeDurationMs`，彻底过滤亮屏发呆虚高时长。

---

## 4. 运行时时序流图 (L3 Sequences)

### 4.1 场景一：书籍双模导入与分级持久化 (`BookRepository.importBookLocked`)

```mermaid
sequenceDiagram
    participant SAF as External SAF URI
    participant Repo as BookRepository
    participant Helper as BookStorageHelper
    participant Parser as BookParser (Txt/Epub)
    participant DB as Room DB (AppDatabase)

    Note over SAF,Repo: importMutex.withLock 串行化临界区防并发竞争
    alt isReference = true (零拷贝原位引用)
        Repo->>SAF: openFileDescriptor(uri, "r")
        SAF-->>Repo: ParcelFileDescriptor
        Repo->>Repo: calculateFastFingerprint(pfd) (头尾64K+大小)
    else isReference = false (沙盒隔离拷贝)
        Repo->>SAF: openInputStream(uri)
        SAF-->>Repo: InputStream
        Repo->>Repo: copyTo(filesDir/books/{uuid}.ext)
        Repo->>Repo: calculateFastFingerprint(file)
    end

    Repo->>DB: 幂等查重 (sourceUri / originalFile+size / fileHash)
    opt 已存在同指纹记录
        Repo-->>Repo: 路径变动自愈 / 复用现有 bookId 并退出
    end

    Repo->>Parser: parseBook() (抽取元数据、目录树与分章)
    Parser-->>Repo: ParsedBook (含 charCount 与 tocTree)

    opt 提取封面图片
        Repo->>Repo: EpubParser.extractCover() -> covers/{bookUuid}.jpg
    end

    rect rgb(240, 248, 255)
        Note over Repo,DB: db.withTransaction 原子事务落库
        Repo->>DB: bookDao.insertBook(bookEntity) [轻量主表]
        Repo->>DB: bookManifestDao.upsertManifest(manifestEntity) [伴生表]
        Repo->>DB: bookDao.insertChapters(chaptersToInsert) [含 charCount]
        Repo->>DB: bookDao.upsertProgress(ReadingProgressEntity) [初始双轨]
        opt 指定了分类
            Repo->>DB: categoryDao.insertBookCategoryCrossRef()
        end
    end
    DB-->>Repo: 事务成功，返回 bookId
```

---

### 4.2 场景二：存量图书物理探针巡检与原位自愈 (`inspectAndHealAllBooks`)

```mermaid
sequenceDiagram
    participant Worker as Background / ViewModel
    participant Repo as BookRepository
    participant Helper as BookStorageHelper
    participant DB as Room DB

    Worker->>Repo: inspectAndHealAllBooks()
    Repo->>DB: bookDao.getAllBooks()
    loop 遍历全量书籍
        Repo->>Helper: probeFile(uri) (极速探针耗时小于 0.1ms)
        alt 探针返回 null (物理文件缺失)
            Repo->>Repo: 标记 missingBookIds (绝不静默删除，保护阅读数据)
        else probe.size 或 probe.lastModified 发生变化 (探测到原位修改)
            Repo->>Repo: calculateFastFingerprint() 重算指纹
            Repo->>Repo: 重新解析分章与纯文本字数
            Repo->>DB: 读取旧 reading_progress 与旧 chapters
            Repo->>Repo: 根据章节标题相似度/完全匹配智能重映射进度
            rect rgb(255, 245, 238)
                Note over Repo,DB: db.withTransaction 原子写回
                Repo->>DB: bookDao.deleteChaptersByBookId(bookId)
                Repo->>DB: bookDao.insertChapters(newChapters)
                Repo->>DB: bookDao.updateBook(updatedEntity)
                Repo->>DB: bookManifestDao.upsertManifest(updatedManifest)
                Repo->>DB: bookDao.upsertProgress(remappedProgress)
            end
            Repo->>Repo: evictCachedBook(bookId) 淘汰旧内存缓存
        end
    end
    Repo-->>Worker: 返回 BookshelfInspectionResult 巡检报告
```

---

### 4.3 场景三：书架列表 vs 详情阅读的分级按需加载

```mermaid
sequenceDiagram
    participant ShelfVM as BookshelfViewModel
    participant DetailVM as BookDetail / ReaderViewModel
    participant Repo as BookRepository
    participant DB as Room DB

    Note over ShelfVM,DB: 书架主屏场景 (高吞吐、零大字段)
    ShelfVM->>Repo: getAllBooks(): Flow
    Repo->>DB: bookDao.getAllBooks() (仅 SELECT * FROM books)
    DB-->>Repo: List of BookEntity (单行约 200B)
    Repo-->>ShelfVM: List of Book (manifest 为 null，零 JSON 开销)

    Note over DetailVM,DB: 进入阅读器或详情抽屉场景 (按需单本深度加载)
    DetailVM->>Repo: getBook(bookId) / ensureBookMetadata(bookId)
    Repo->>DB: bookDao.getBookById(bookId)
    Repo->>DB: bookManifestDao.getManifest(bookId) (按需异步加载)
    DB-->>Repo: BookManifestEntity (含 tocJson, illustrationsJson)
    Repo->>Repo: entity.toDomain(manifest) (拼装出完整 Book，惰性反序列化)
    Repo-->>DetailVM: 完整 Book 实体 (支撑目录抽屉与插图画廊)
```

---

## 5. 领域实体拓扑图 (ER Diagram)

数据库全量包含 **9 张物理实体表**：

```mermaid
erDiagram
    books ||--|| book_manifests : "1:1 (CASCADE 伴生隔离)"
    books ||--|| reading_progress : "1:1 (CASCADE 进度隔离)"
    books ||--o{ chapters : "1:N (CASCADE 线性目录)"
    books ||--o{ reading_history : "1:N (CASCADE 行为明细)"
    books ||--o{ bookmarks : "1:N (CASCADE 容错书签)"
    books ||--o{ highlights : "1:N (CASCADE 模糊划线)"
    books ||--o{ book_category_cross_ref : "1:N (CASCADE 多对多关联)"
    categories ||--o{ book_category_cross_ref : "1:N (CASCADE 分类归属)"

    books {
        INTEGER id PK "自增主键"
        TEXT bookUuid UK "全局业务唯一 UUID"
        TEXT title "书籍主标题"
        TEXT originalFileName "原始文件名 (与 fileSize 复合索引)"
        TEXT sourceUri "外部源持久化 URI (索引)"
        TEXT fileHash "极速内容指纹 (MD5 索引)"
        TEXT fileUri "沙箱绝对路径或 SAF 原位 URI"
        INTEGER fileSize "文件字节大小"
        TEXT format "图书格式 (txt / epub)"
        TEXT charset "字符集编码"
        INTEGER totalChapters "总章节数"
        TEXT author "作者"
        TEXT series "丛书/系列名称"
        REAL seriesPosition "系列中卷序号"
        TEXT coverPath "封面本地相对路径"
        INTEGER wordCount "出版级统计总字数"
        INTEGER createdAt "入库时间戳"
        INTEGER lastReadAt "最近阅读时间戳 (快照列，支持排序)"
        INTEGER fileLastModified "底层文件 mtime (原位自愈探针)"
    }

    book_manifests {
        INTEGER bookId PK, FK "所属书籍 ID (1:1 CASCADE)"
        TEXT description "书籍长文简介"
        TEXT tocJson "树状多级目录 JSON 缓存"
        TEXT illustrationsJson "插图清单 JSON 缓存"
    }

    chapters {
        INTEGER id PK "自增主键"
        INTEGER bookId FK "所属书籍 ID (复合索引: bookId + index)"
        INTEGER index "章节线性索引 (0-based)"
        TEXT title "章节标题"
        INTEGER startByteOffset "TXT 物理起始字节偏移"
        INTEGER byteLength "章节物理字节长度"
        INTEGER charCount "单章纯文本有效字数 (出版级加权依据)"
        TEXT resourcePath "EPUB 内部相对路径"
        TEXT anchorId "EPUB 内部精确 DOM 锚点 ID"
    }

    reading_progress {
        INTEGER bookId PK, FK "所属书籍 ID (1:1 CASCADE 独立主键)"
        INTEGER resumeChapterIndex "续读轨: 退出瞬间章节索引"
        INTEGER resumeCharOffset "续读轨: 章节内精确字符偏移"
        REAL resumeChapterProgress "续读轨: 章节内相对进度 (0~1)"
        REAL resumeProgressPercent "续读轨: 全书绝对进度百分比"
        INTEGER readChapterIndex "已读轨: 单调递增最远章节索引"
        INTEGER readCharOffset "已读轨: 单调递增最远字符偏移"
        REAL readChapterProgress "已读轨: 最远章节内相对进度"
        REAL readProgressPercent "已读轨: 单调递增全书绝对百分比"
        INTEGER updatedAt "进度最后落库时间戳"
    }

    reading_history {
        INTEGER id PK "自增主键"
        INTEGER bookId FK "所属书籍 ID (复合索引: bookId + startedAt)"
        INTEGER startedAt "会话开始时间戳"
        INTEGER endedAt "会话结束时间戳 (倒序历史索引)"
        INTEGER activeDurationMs "有效活跃阅读时长 (心跳累计)"
        INTEGER readCharCount "本次会话实际消费有效字数"
        INTEGER startChapterIndex "起始章节索引"
        INTEGER endChapterIndex "结束章节索引"
    }

    bookmarks {
        INTEGER id PK "自增主键"
        TEXT bookmarkUuid UK "跨端云同步唯一 UUID"
        INTEGER bookId FK "所属书籍 ID (复合索引: bookId + chapterIndex)"
        INTEGER chapterIndex "章节索引"
        INTEGER charOffset "章节内相对字符偏移量"
        INTEGER globalCharOffset "TXT 全书绝对字符偏移 (防错位)"
        TEXT resourcePath "EPUB 内部相对文件与锚点"
        TEXT title "书签标题"
        TEXT snippet "正文上下文摘录片段"
        INTEGER createdAt "创建时间戳"
    }

    highlights {
        INTEGER id PK "自增主键"
        TEXT highlightUuid UK "跨端云同步唯一 UUID"
        INTEGER bookId FK "所属书籍 ID (复合索引: bookId + chapterIndex)"
        INTEGER chapterIndex "章节索引"
        INTEGER startCharOffset "章节内划线起始字符偏移"
        INTEGER endCharOffset "章节内划线结束字符偏移"
        INTEGER globalStartCharOffset "TXT 全书绝对起始字符偏移"
        INTEGER globalEndCharOffset "TXT 全书绝对结束字符偏移"
        TEXT prefixText "前文上下文锚点 (~15字, W3C 模糊自愈)"
        TEXT suffixText "后文上下文锚点 (~15字, W3C 模糊自愈)"
        TEXT selectedText "选中的原文文本"
        TEXT note "读者思考笔记批注"
        INTEGER styleType "样式多态 (0:背景高亮 1:下划线 2:波浪线)"
        INTEGER colorToken "主题语义色号 (1~5 映射主题色盘)"
        TEXT colorHex "向后兼容展示色值"
        INTEGER createdAt "创建时间戳"
        INTEGER updatedAt "最后编辑时间戳"
    }

    categories {
        INTEGER id PK "自增主键"
        TEXT name UK "分类名称 (唯一索引)"
        INTEGER displayOrder "展示排序序号"
        INTEGER createdAt "创建时间戳"
    }

    book_category_cross_ref {
        INTEGER bookId PK, FK "书籍 ID (CASCADE, 单列索引)"
        INTEGER categoryId PK, FK "分类 ID (CASCADE, 单列索引)"
    }
```

---

## 6. 物理数据表详细规格说明

### 6.1 `books` —— 图书主表（轻量化核心）
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `id` | INTEGER | PRIMARY KEY AUTOINCREMENT | 本地内部自增主键 |
| `bookUuid` | TEXT | UNIQUE NOT NULL | 全局业务唯一 UUID，跨端/跨库标识 |
| `title` | TEXT | NOT NULL | 书籍显示主标题 |
| `originalFileName` | TEXT | INDEX (`originalFileName`, `fileSize`) | 原始文件名，用于同名同体积极速防重 |
| `sourceUri` | TEXT | INDEX | SAF `content://` 或外部文件源持久化 URI |
| `fileHash` | TEXT | INDEX | 极速内容指纹（MD5 采样前/后 64KB + 大小） |
| `fileUri` | TEXT | NOT NULL | 沙箱私有存储绝对路径或 SAF 原位 URI |
| `fileSize` | INTEGER | NOT NULL | 文件物理总字节大小 |
| `format` | TEXT | NOT NULL | 格式标识（`txt`, `epub` 等） |
| `charset` | TEXT | NOT NULL | 字符编码（`UTF-8`, `GB18030`, `UTF-16` 等） |
| `totalChapters` | INTEGER | NOT NULL | 全书解析章节总数 |
| `author` | TEXT | NULLABLE | 作者 |
| `series` | TEXT | NULLABLE | 系列/丛书名称 |
| `seriesPosition` | REAL | NULLABLE | 系列卷序号（支持浮点，如 1.5 卷） |
| `coverPath` | TEXT | NULLABLE | 封面本地相对路径（如 `covers/{uuid}.jpg`） |
| `wordCount` | INTEGER | NOT NULL DEFAULT 0 | 全书出版级统计有效字数 |
| `createdAt` | INTEGER | NOT NULL | 本地图书收录/导入时刻（资产属性，恒定） |
| `lastReadAt` | INTEGER | NOT NULL DEFAULT 0 | 最近阅读时刻（快照排序列，驱动书架极速排序） |
| `fileLastModified`| INTEGER | NOT NULL DEFAULT 0 | 底层物理文件 mtime，用于原位自愈探针 |

### 6.2 `book_manifests` —— 深度元数据伴生表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `bookId` | INTEGER | PK, FK $\to$ `books(id)` CASCADE | 1:1 伴生主键 |
| `description` | TEXT | NULLABLE | 书籍完整长文简介 |
| `tocJson` | TEXT | NULLABLE | 多级树状目录结构序列化 JSON 缓存 |
| `illustrationsJson`| TEXT | NULLABLE | 书籍全量插图清单列表 JSON 缓存 |

### 6.3 `chapters` —— 线性阅读章节表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `id` | INTEGER | PRIMARY KEY AUTOINCREMENT | 内部自增主键 |
| `bookId` | INTEGER | FK $\to$ `books(id)` CASCADE | 所属书籍外键 |
| `index` | INTEGER | INDEX (`bookId`, `index`) | 章节线性逻辑序号（0-based） |
| `title` | TEXT | NOT NULL | 章节标题 |
| `startByteOffset`| INTEGER | NOT NULL DEFAULT 0 | TXT 物理起始字节偏移量 |
| `byteLength` | INTEGER | NOT NULL | 章节物理字节长度 |
| `charCount` | INTEGER | NOT NULL DEFAULT 0 | **单章有效纯文本字数**（出版级加权依据） |
| `resourcePath` | TEXT | NULLABLE | EPUB 内部相对路径（多分卷用 `\|` 连接） |
| `anchorId` | TEXT | NULLABLE | EPUB 内部精准 DOM 锚点 ID |

### 6.4 `reading_progress` —— 双轨阅读进度表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `bookId` | INTEGER | PK, FK $\to$ `books(id)` CASCADE | 1:1 物理强隔离主键 |
| `resumeChapterIndex` | INTEGER | NOT NULL | **续读轨**：离开瞬间章节索引 |
| `resumeCharOffset` | INTEGER | NOT NULL | **续读轨**：章节内精确字符偏移 |
| `resumeChapterProgress`| REAL | NOT NULL DEFAULT 0.0 | **续读轨**：章节内相对进度（0.0 ~ 1.0） |
| `resumeProgressPercent` | REAL | NOT NULL | **续读轨**：全书绝对百分比 |
| `readChapterIndex` | INTEGER | NOT NULL DEFAULT 0 | **已读轨**：单调递增有效最远章节 |
| `readCharOffset` | INTEGER | NOT NULL DEFAULT 0 | **已读轨**：单调递增有效最远字符 |
| `readChapterProgress` | REAL | NOT NULL DEFAULT 0.0 | **已读轨**：最远章节内相对进度 |
| `readProgressPercent` | REAL | NOT NULL DEFAULT 0.0 | **已读轨**：单调递增全书绝对百分比 |
| `updatedAt` | INTEGER | NOT NULL | 进度落库时间戳 |

### 6.5 `reading_history` —— 阅读行为明细表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `id` | INTEGER | PRIMARY KEY AUTOINCREMENT | 内部自增主键 |
| `bookId` | INTEGER | FK $\to$ `books(id)` CASCADE | 所属书籍外键 |
| `startedAt` | INTEGER | NOT NULL | 阅读行为开始时间戳 |
| `endedAt` | INTEGER | INDEX | 阅读行为结束时间戳 |
| `activeDurationMs` | INTEGER | NOT NULL DEFAULT 0 | **有效活跃交互时长**（心跳累计防发呆） |
| `readCharCount` | INTEGER | NOT NULL DEFAULT 0 | **本次会话实际消费有效字数** |
| `startChapterIndex` | INTEGER | NOT NULL | 起始章节序号 |
| `endChapterIndex` | INTEGER | NOT NULL | 结束章节序号 |

### 6.6 `bookmarks` —— 书签表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `id` | INTEGER | PRIMARY KEY AUTOINCREMENT | 内部自增主键 |
| `bookmarkUuid` | TEXT | NOT NULL DEFAULT '' | 跨端云同步唯一标识 |
| `bookId` | INTEGER | FK $\to$ `books(id)` CASCADE | 所属书籍外键 |
| `chapterIndex` | INTEGER | INDEX (`bookId`, `chapterIndex`) | 所属章节索引 |
| `charOffset` | INTEGER | NOT NULL | 章节内相对字符偏移 |
| `globalCharOffset` | INTEGER | NOT NULL DEFAULT 0 | **TXT 全书绝对字符偏移**（防重断章错位） |
| `resourcePath` | TEXT | NULLABLE | EPUB 内部相对路径与锚点 |
| `title` | TEXT | NOT NULL | 书签标题 |
| `snippet` | TEXT | NOT NULL DEFAULT '' | 正文上下文摘录片段 |
| `createdAt` | INTEGER | NOT NULL | 创建时间戳 |

### 6.7 `highlights` —— 划线高亮与笔记表
| 字段名 | 类型 | 约束 / 索引 | 业务职责与说明 |
| :--- | :--- | :--- | :--- |
| `id` | INTEGER | PRIMARY KEY AUTOINCREMENT | 内部自增主键 |
| `highlightUuid` | TEXT | NOT NULL DEFAULT '' | 跨端云同步唯一标识 |
| `bookId` | INTEGER | FK $\to$ `books(id)` CASCADE | 所属书籍外键 |
| `chapterIndex` | INTEGER | INDEX (`bookId`, `chapterIndex`) | 所属章节索引 |
| `startCharOffset` | INTEGER | NOT NULL | 章节内选区起始字符偏移 |
| `endCharOffset` | INTEGER | NOT NULL | 章节内选区结束字符偏移 |
| `globalStartCharOffset`| INTEGER | NOT NULL DEFAULT 0 | TXT 全书绝对起始字符偏移 |
| `globalEndCharOffset` | INTEGER | NOT NULL DEFAULT 0 | TXT 全书绝对结束字符偏移 |
| `prefixText` | TEXT | NOT NULL DEFAULT '' | **W3C 前文上下文锚点**（约 15 字符） |
| `suffixText` | TEXT | NOT NULL DEFAULT '' | **W3C 后文上下文锚点**（约 15 字符） |
| `selectedText` | TEXT | NOT NULL | 划线选中的原文文本 |
| `note` | TEXT | NULLABLE | 读者的思考笔记批注 |
| `styleType` | INTEGER | NOT NULL DEFAULT 0 | 样式类型（0:背景高亮 1:下划线 2:波浪线） |
| `colorToken` | INTEGER | NOT NULL DEFAULT 1 | **主题语义色号 (1~5)**（适配深浅色与水墨屏） |
| `colorHex` | TEXT | NOT NULL DEFAULT '#FFEB3B' | 兼容展示色值 |
| `createdAt` | INTEGER | NOT NULL | 划线创建时间戳 |
| `updatedAt` | INTEGER | NOT NULL DEFAULT 0 | 笔记最后编辑时间戳 |

### 6.8 `categories` 与 `book_category_cross_ref` —— 书架分类与关联交叉表
- **`categories`**：
  - `id`: INTEGER PK AUTOINCREMENT
  - `name`: TEXT UNIQUE NOT NULL（分类名唯一索引）
  - `displayOrder`: INTEGER NOT NULL DEFAULT 0（排序权重）
  - `createdAt`: INTEGER NOT NULL
- **`book_category_cross_ref`**：
  - `PRIMARY KEY(bookId, categoryId)` 复合主键
  - 双向级联外键：`bookId` $\to$ `books(id)` (CASCADE)，`categoryId` $\to$ `categories(id)` (CASCADE)
  - 索引：`INDEX(bookId)`，`INDEX(categoryId)`

---

## 7. 复合索引与性能优化矩阵

| 目标表 | 索引列定义 | 索引类型 | 针对场景与性能收益 |
| :--- | :--- | :--- | :--- |
| `books` | `(originalFileName, fileSize)` | 复合 B-Tree | 本地扫描导入极速查重，耗时 < 0.1ms |
| `books` | `sourceUri` | 单列 B-Tree | SAF 原位选择幂等判断 |
| `books` | `fileHash` | 单列 B-Tree | 跨路径/重命名文件极速防重与云同步锚定 |
| `books` | `bookUuid` | UNIQUE B-Tree | 跨端业务主键全局唯一校验 |
| `chapters` | `(bookId, index)` | 复合 B-Tree | 覆盖按书籍加载连续目录与二分寻址 |
| `reading_history`| `(bookId, startedAt)` | 复合 B-Tree | 单书阅读明细按时间高效倒序检索 |
| `reading_history`| `endedAt` | 单列 B-Tree | 全局时光轴历史流分页加载 |
| `bookmarks` | `(bookId, chapterIndex)` | 复合 B-Tree | 目录抽屉打开时按当前章节秒级筛选书签 |
| `highlights` | `(bookId, chapterIndex)` | 复合 B-Tree | 阅读器翻页渲染时按章注入高亮 DOM |

---

## 8. 复杂统计 SQL 下推模型 (`BookshelfCounts.kt`)

为了避免在 Android 内存中加载成百上千本图书实体并进行低效的 `filter`/`count`，数据库层设计了专用的 SQL 下推投影实体：

1. **`BookshelfBuiltInCounts`（内建分类聚合）**：
   ```sql
   SELECT COUNT(*) AS totalBooks,
          COALESCE(SUM(CASE WHEN TRIM(IFNULL(author, '')) <> '' THEN 1 ELSE 0 END), 0) AS booksWithAuthor,
          COALESCE(SUM(CASE WHEN TRIM(IFNULL(series, '')) <> '' THEN 1 ELSE 0 END), 0) AS booksWithSeries
   FROM books
   ```
   由 `BookDao` 执行单个 SQL 语句配合 `COUNT(*)` 一次性输出。
2. **`CategoryBookCount`（自定义分类下推计数）**：
   ```sql
   SELECT c.id AS categoryId, COUNT(ref.bookId) AS bookCount
   FROM categories c
   LEFT JOIN book_category_cross_ref ref ON c.id = ref.categoryId
   GROUP BY c.id
   ```
   通过 `CategoryDao` 执行 `LEFT JOIN` 在数据库层完成分组聚合统计，响应式 Flow 驱动书架 Tab 徽标数字。

---

## 9. 模块职责矩阵与代码实现映射表

| 核心领域组件 | 真实类名 | 源码文件路径 | 核心架构职责与规范约束 |
| :--- | :--- | :--- | :--- |
| **Registry** | `AppDataRegistry` | `data/AppDataRegistry.kt` | 全局单例持有器，DCL 双重检查锁与 Application 上下文绑定，防状态分裂。 |
| **Book Repo** | `BookRepository` | `data/repository/BookRepository.kt` | 核心图书、伴生清单、章节、进度与历史持久化；内聚 `BookMemoryCache` 热缓存；正文块读取与封面采样解码。 |
| **Library Service** | `BookLibraryService` | `data/repository/BookLibraryService.kt` | 目录扫描、多维指纹查重、`importMutex` 串行化入库、探针巡检与原位修改自愈。 |
| **Category Repo** | `CategoryRepository` | `data/repository/CategoryRepository.kt` | 分类增删改查、排序维护、SQL 级聚合计数下推。 |
| **Annotation Repo** | `AnnotationRepository` | `data/repository/AnnotationRepository.kt` | 书签与划线笔记的读写、计数与章节检索。 |
| **Scanner** | `BookScanner` | `data/scanner/BookScanner.kt` | 基于 DocumentTree 与本地路径递归检索，过滤黑名单与小文件。 |
| **Storage Helper** | `BookStorageHelper` | `data/repository/BookStorageHelper.kt` | 透明化 SAF 流、PFD 文件描述符与物理文件探针（`probeFile`）。 |
| **Txt Parser** | `TxtParser` | `data/parser/TxtParser.kt` | 流式正则分章，计算物理字节偏移与真实纯文本有效字数（`charCount`）。 |
| **Epub Pipeline** | `EpubChapterPipeline`| `data/parser/epub/EpubChapterPipeline.kt` | 终端结构化输出：多卷 XHTML 合并、URL 绝对变基、注入 `<section class="mr-chapter">` 舞台。 |
| **Database** | `AppDatabase` | `data/db/AppDatabase.kt` | Room 数据库，严格版本控制，管理全量 DAO 与完整数据库迁移链路。 |
| **Security** | `CryptoEngine` | `data/security/CryptoEngine.kt` | AndroidKeyStore AES-256-GCM 硬件加密，带 `enc:v1:` 前缀与容错解密。 |
| **Cloud Sync** | `SyncCoordinator` | `data/remote/sync/SyncCoordinator.kt` | 以 `fileHash` 为全局锚点的无冲突快照组装与增量合并，支持 WiFi 限制。 |

---

## 10. 数据库版本演进与迁移历史 (Migration History v1 $\to$ v16)

| 迁移版本 | 核心结构变动说明 |
| :--- | :--- |
| **v1 $\to$ v4** | 引入初始 `format`, `author`, `description`, `series`, `resourcePath` |
| **v4 $\to$ v5** | 引入 `categories`, `book_category_cross_ref`, `bookmarks`, `highlights` |
| **v5 $\to$ v6** | 增加 `originalFileName`, `sourceUri`, `fileHash` 及复合防重索引 |
| **v6 $\to$ v7** | `books` 主表全量重构重建，引入 `bookUuid` 唯一索引 |
| **v7 $\to$ v8** | `reading_progress` 增加 `chapterProgress` |
| **v8 $\to$ v12** | 逐步扩展出版元数据、`fileLastModified`、`tocJson`、`illustrationsJson` |
| **v12 $\to$ v13** | 引入 `reading_sessions` 会话表，回填存量阅读历史数据 |
| **v13 $\to$ v14** | **双轨进度重塑**：解耦 `resume*` 续读轨与 `read*` 已读轨 |
| **v14 $\to$ v15** | **伴生表与字数加权升级**：<br/>1. 瘦身 `books` 主表，大文本移入 1:1 伴生表 `book_manifests`；<br/>2. `chapters` 引入 `charCount` 与 `anchorId`；<br/>3. `bookmarks`/`highlights` 引入全局绝对偏移、W3C 前后文与色号；<br/>4. `reading_sessions` 支持防挂机活跃时长与字数。 |
| **v15 $\to$ v16** | **阅读会话表命名收敛**：将 `reading_sessions` 安全重命名为 `reading_history`，建立高频查询复合索引。 |
