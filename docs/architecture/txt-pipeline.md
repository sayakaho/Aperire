# TXT 纯文本数据流与 HTML 管道 (TXT Pipeline)

[← 返回架构总览](overview.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **TXT 纯文本数据流处理、分章索引构建与终端 HTML 供给管道**。在统一阅读器架构下，TXT 与 EPUB 统一收敛至统一 Web Reader 引擎，TXT 管道专注于 **“高精编码探测、零内存暴涨流式分章、O(1) 字节寻址切片与终端规范 HTML 直出”**。

---

## 1. 系统边界与数据流拓扑图

本地 TXT 文件从导入、分章到转换为统一 Web Reader 可消费的规范章节流，整体经历以下管道：

```mermaid
flowchart TD
    DiskFile["本地 TXT 文件<br/>(SAF / 应用沙盒存储)"]
    ByteReader["ByteLineReader<br/>(智能编码嗅探 BOM / UTF-8 / GB18030)"]
    Splitter["TxtParser.extractChaptersWithCount<br/>(正则匹配章节标题 · 记录 ByteOffset)"]
    RoomDB["Room 数据库 (ChapterEntity)<br/>(startByteOffset / byteLength / resourcePath)"]
    AssetProvider["BookAssetProvider<br/>(虚拟网络请求拦截 https://reader.aperire.local/)"]
    HtmlPipeline["TxtParser.loadChapterHtml<br/>(FileChannel 零拷贝局部读取 · parseContentToHtml)"]
    WebEngine["Web Reader 渲染微内核<br/>(单章原子舞台 · CSS 分栏与垂直滚动)"]

    DiskFile --> ByteReader
    ByteReader --> Splitter
    Splitter -->|"持久化章节索引"| RoomDB
    WebEngine -->|"请求 chapter_X.html"| AssetProvider
    AssetProvider -->|"查询章节偏移量"| RoomDB
    AssetProvider -->|"指定偏移读取与包装"| HtmlPipeline
    HtmlPipeline -->|"供给标准 HTML 文档流"| AssetProvider
    AssetProvider -->|"200 OK 响应"| WebEngine
```

---

## 2. 内部处理模块架构图

TXT 数据管道源码由以下核心算法与服务组成：

```mermaid
flowchart TB
    subgraph IngestionStage ["1. 文件导入与索引构建期 (Ingestion & Indexing)"]
        CharsetDetector["detectCharset<br/>(BOM 匹配 / 采样贪婪探测)"]
        TitleMatcher["matchChapterTitle<br/>(中英文章节正则匹配矩阵)"]
        WordCount["WordCounter.countWords<br/>(密集词素统计)"]
    end

    subgraph ChannelServingStage ["2. 运行时章节截取与 HTML 包装 (Runtime Serving)"]
        FileChannel["FileChannel<br/>(系统调用级无锁并发读取)"]
        HtmlEscape["escapeHtml<br/>(XSS 字符转义)"]
        SectionWrapper["parseContentToHtml<br/>(包装为 <section class='mr-chapter'>)"]
        DocWrapper["wrapHtmlDocument<br/>(主帧完整 HTML 骨架包装)"]
    end

    subgraph CacheAndDelivery ["3. 缓存与拦截供给 (Caching & Delivery)"]
        ChapterCache["txtChapterCache (LruCache<Int, String>)<br/>(容量 64 的分章 HTML 缓存)"]
        SnippetLoader["loadChapterSnippet<br/>(首部 4KB 局部采样 O(1) 摘要提取)"]
        AssetInterceptor["BookAssetProvider.provideAsset<br/>(主子帧分流直出)"]
    end

    CharsetDetector --> TitleMatcher --> WordCount
    FileChannel --> HtmlEscape --> SectionWrapper --> DocWrapper
    SectionWrapper --> ChapterCache --> AssetInterceptor
    FileChannel --> SnippetLoader
```

---

## 3. 核心机制深潜

### 3.1 编码嗅探与流式分章
1. **智能编码嗅探 (`detectCharset`)**：
   - 优先检查 UTF-8 / UTF-16LE / UTF-16BE 的 BOM 签名；
   - 无 BOM 时，利用前 16KB 字节执行严格 UTF-8 解码验证；若探测到乱码或非法字节序列，自动回退至兼容中文最全的 `GB18030`。
2. **零内存暴涨行读取 (`ByteLineReader`)**：
   - 自研缓冲区行读取器，直接在字节数组上扫描 `\n`，自动处理 CRLF 跨块边界与 UTF-16 宽字符低位截断；
   - 边读边匹配章节正则，实时累加字节偏移（`startByteOffset`）与字节长度（`byteLength`），整个分章过程仅占用几 KB 内存，即便处理数百兆巨型文本也绝不发生 OOM。

### 3.2 虚拟资源路径与 $O(1)$ 局部切片
1. **确定性虚拟路径**：
   - 分章时为每个章节赋唯一资源路径：`resourcePath = "chapter_${chIndex}.html"`；
   - 映射至 Web Reader 虚拟请求 URL：`https://reader.aperire.local/books/${uuid}/chapter_${index}.html`。
2. **多线程并发无锁读取**：
   - 宿主 `BookAssetProvider` 持有单一 `FileChannel` 句柄；
   - 利用 `FileChannel.read(ByteBuffer dst, long position)` 系统调用本身的线程安全特性，Chromium 并发的预取 IO 请求无需加互斥锁，零竞态无开销。
3. **极速摘要提取 (`loadChapterSnippet`)**：
   - 书签与历史记录仅需提取章节前几十个字作为摘要；
   - 直接从 `startByteOffset` 处读取至多 4096 字节并截取首段非空文本，耗时 $< 0.1\text{ms}$，彻底杜绝全文加载。

### 3.3 规范终端 HTML5 包装与样式解耦
- `parseContentToHtml` 将纯文本段落直接转换为符合统一 Web Reader 舞台规范的终端 DOM 结构：
  - 外层统一包裹 `<section class="mr-chapter" id="chapter-$index" data-chapter-index="$index">`；
  - 章节标题包裹为 `<h2>${escapeHtml(title)}</h2>`；
  - 正文每行去除首尾空格后包裹为 `<p>${escapeHtml(line)}</p>`；
  - 坚决不硬编码全角空格 `　　`，正文段首缩进交由 Web Reader CSS `--reader-indent: 2em;` 全权动态接管。
