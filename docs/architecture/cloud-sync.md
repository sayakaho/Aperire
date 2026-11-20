# 多设备云同步与冲突协同网络 (Cloud Sync Architecture)

[← 返回架构总览](overview.md)

本文档遵循信息金字塔编排规范，详细阐述 Aperire 的 **多设备云同步与弱网协同网络架构**。本子系统承载于 `data/remote/` 与 `domain/system/`，在 Local-First（本地优先）设计哲学下，解决多设备间书籍元数据、阅读进度、批注笔记与大体积图书资产的无中心最终一致性协同。

---

## 1. 系统边界与数据流向拓扑 (L1 System Boundary)

云同步子系统横跨前台用户触发、系统级 WorkManager 后台周期调度、持久化数据库与远程云存储端点：

```mermaid
flowchart TD
    UserTrigger["用户主动交互<br/>(设置页即时同步 / 恢复快照)"]
    BgScheduler["WorkManager<br/>(CloudSyncWorker 周期调度)"]

    subgraph SyncCore ["同步协调中枢 (Sync Core)"]
        direction TB
        Mutex["syncMutex<br/>(全局排他互斥锁)"]
        Coordinator["SyncCoordinator<br/>(快照组装 / 冲突收敛引擎)"]
        AssetSync["RemoteAssetSynchronizer<br/>(二进制文件传输管理器)"]
        AutoSyncMgr["CloudAutoSyncManager<br/>(网络约束与频控门面)"]
    end

    subgraph LocalStorage ["本地单一真相源 (SSOT)"]
        RoomDB[("Room AppDatabase<br/>(Books, Progress, Annotations)")]
        DataStore[("DataStore Preferences<br/>(Settings, SyncPrefs)")]
        SandboxedFiles["应用沙盒存储<br/>(filesDir/books/, covers/)"]
    end

    subgraph Gateways ["云端抽象网关 (RemoteBinaryGateway)"]
        direction LR
        GDriveGate["GoogleDriveGateway<br/>(OAuth2 / appDataFolder)"]
        WebDavGate["WebDavGateway<br/>(HTTP Basic / REST)"]
    end

    subgraph CloudRemotes ["外部云存储端点"]
        GDriveCloud["Google Drive 云端"]
        WebDavCloud["WebDAV 私有云 (Nextcloud / InfiniCLOUD)"]
    end

    UserTrigger --> Mutex
    BgScheduler --> Mutex
    Mutex --> AutoSyncMgr --> Coordinator
    Coordinator <-->|"双向事务收敛"| RoomDB
    Coordinator <-->|"偏好读写"| DataStore
    Coordinator --> AssetSync
    AssetSync <-->|"二进制读写"| SandboxedFiles

    Coordinator <-->|"metadata 交互"| Gateways
    AssetSync <-->|"分块断点传输"| Gateways

    GDriveGate <--> GDriveCloud
    WebDavGate <--> WebDavCloud
```

---

## 2. 核心架构不变量与冲突收敛机制 (Convergence Invariants)

在无中心权威服务器（Decentralized Client-to-Storage）架构下，各客户端对同一文件的读写可能发生异步分叉。Aperire 确立了以下 6 大确定性协同不变量：

### 2.1 全局不可变内容寻址 (`fileHash` Anchoring)
- **拒绝易失数据库 ID**：本地自增 `book_id: Long` 仅属于设备局部。各设备导入书籍的先后顺序不同，本地 ID 必然冲突。
- **SHA-256 跨端身份基准**：所有云端同步实体（阅读进度、书签、划线笔记、分类绑定）一律以图书物理内容的 **`fileHash: String`** 作为全局唯一不可变锚点。跨设备只要阅读同一本书，即可实现确定性无锁对齐。

### 2.2 时钟漂移守卫与续读轨收敛算法 (Clock Drift Window LWW)
在多设备现实场景中，各硬件设备的物理时钟（Wall-clock）往往存在数秒至数十秒的系统时间偏差。纯粹的 `lastReadTime` 比较（LWW）会导致“时钟偏快的设备以更早的阅读进度覆盖时钟偏慢设备已读最新进度”。

`SyncCoordinator.mergeProgress` 实现了带有时钟漂移保护的改进型 LWW：

```text
Δt = remote.lastReadTime - local.lastReadTime

若 0 < Δt <= 60,000ms（处于 60 秒时钟漂移容忍窗口内）
且 (local.resumeProgressPercent - remote.resumeProgressPercent) >= 5%（远端进度明显滞后）:
    --> 判定为时钟漂移引发的假超前，拒绝覆写本地最新续读位置！
否则:
    --> 信任远端更新，覆写本地续读游标。
```

### 2.3 双轨阅读进度独立收敛 (Dual-Track Convergence)
配合持久化层的双轨进度模型，同步算法执行差异化收敛：
- **续读轨 (`resume*`)**：代表离开瞬间的瞬时视口，应用上述带时钟漂移保护的 LWW 策略；
- **已读轨 (`read*`)**：代表读者实际消费的最远内容边界，执行**严格单调递增最大值运算**：
  $$\text{mergedReadPercent} = \max(\text{local.readPercent}, \text{remote.readPercent}, \text{remote.resumePercent})$$
  即使读者在另一台设备跳回第一章复习，已读最远边界也绝不会倒退缩水。

### 2.4 批注与分类无损幂等集合并 (Idempotent Set Union)
- **书签与划线**：以 `(fileHash, chapterIndex, charOffset)` 为三元组自然键（或 UUID）去重。在远端拉取到新增书签时，执行无损集合并入（Union Merge），杜绝“A 设备整库上传覆盖导致 B 设备新增书签被静默删除”。
- **分类归属**：多端分类列表按名称执行去重并集，分类绑定关系按 `(fileHash, categoryName)` 幂等注入。

### 2.5 元数据轻量先行与二进制懒同步分离 (Decoupled Asset Sync)
- **元数据毫秒级交互**：全量阅读记录、批注与设置打包为单一紧凑快照 `sync_metadata.json`（数千本书通常 $< 1\text{MB}$），任何网络环境下均可在百毫秒内完成比对与落库。
- **二进制大文件按需传输**：`.epub` / `.txt` 物理书本与高清封面存放于云端专属子目录（`books/{fileHash}.*`、`covers/{fileHash}.*`）。由 `RemoteAssetSynchronizer` 在后台独立流式传输，支持 `syncBookFilesWifiOnly` 网络策略约束，防止耗尽移动网络流量。

### 2.6 敏感凭据硬件隔离与数据脱敏 (Zero-Leakage Security)
- 同步上传的 `SyncAppSettingsRecord` 经过严格安全脱敏：
  - 本地设备物理路径（如 `/data/user/0/...`）自动剔除；
  - WebDAV 登录账号密码与 Google OAuth Refresh Token 坚决不入快照（凭据通过 AndroidKeyStore TEE 硬件级加密托管于本地私有存储）；
  - 保证即使云端 `sync_metadata.json` 遭到第三方窃取，也绝不泄露用户服务器认证凭据。

---

## 3. 运行时全双工同步时序流图 (L3 Sequence Flow)

以下展示一次由前台触发或后台 WorkManager 发起的典型双向同步收敛完整闭环：

```mermaid
sequenceDiagram
    autonumber
    participant Worker as CloudSyncWorker / UI
    participant Mutex as syncMutex
    participant Coord as SyncCoordinator
    participant Gate as RemoteBinaryGateway
    participant Cloud as Remote Storage (Drive / WebDAV)
    participant DB as Room DB (Transaction)

    Worker->>Mutex: withLock 请求临界区
    activate Mutex
    Mutex->>Coord: executeSyncCycle()
    
    %% 第一阶段：拉取远端快照
    Coord->>Gate: downloadMetadata()
    Gate->>Cloud: GET /sync_metadata.json
    alt 远端存在元数据快照
        Cloud-->>Gate: 200 OK (Remote SyncMetadata)
        Gate-->>Coord: Parsed Metadata
        
        %% 第二阶段：本地事务原子合并
        Coord->>DB: db.withTransaction { mergeProgress, mergeAnnotations, mergeCategories }
        DB-->>Coord: 本地数据收敛完成
    else 远端首次初始化 (404 Not Found)
        Cloud-->>Gate: 404
        Gate-->>Coord: null (以本地数据为初始基准)
    end

    %% 第三阶段：组装最新全量快照并上报
    Coord->>DB: 提取收敛后的全量状态
    DB-->>Coord: Consolidated Entities
    Coord->>Coord: buildSnapshotPayload() (注入当前设备时间戳与新版本)
    Coord->>Gate: uploadMetadata(sync_metadata.json)
    Gate->>Cloud: PUT /sync_metadata.json (覆盖写入)
    Cloud-->>Gate: 200 / 204 OK

    %% 第四阶段：后台异步同步缺失二进制资产 (EPUB / TXT)
    opt 配置了开启图书文件同步
        Coord->>Coord: synchronizeMissingAssets(wifiOnlyCheck)
    end

    Coord-->>Worker: SyncResult.Success
    deactivate Mutex
```

---

## 4. 云端存储网关契约 (Gateways)

系统抽象出统一的 `RemoteBinaryGateway` 接口，底层驱动两大主流协议：

| 平台与协议 | 认证机制 | 远程目录拓扑 | 容错与限制策略 |
| :--- | :--- | :--- | :--- |
| **Google Drive**<br/>(RFC OAuth2) | Google Play Services<br/>`GoogleAuthManager` | 托管于用户的隐藏 **`appDataFolder`** 沙盒：<br/>• `sync_metadata.json`<br/>• `books/{hash}.epub`<br/>• `covers/{hash}.jpg` | • 不占用主网盘可见文件列表<br/>• 多部件分块断点上传 (`multipart/related`)<br/>• 卸载清理全由 Google Play Services 托管 |
| **WebDAV**<br/>(RFC 4918 REST) | HTTP Basic Auth<br/>(需配合应用独立密码) | 位于自定义根路径下的 Aperire 目录：<br/>• `MKCOL` 递归保障目录树存在<br/>• `PROPFIND` 检测 ETag 与文件修改时间<br/>• `PUT` 流式写入大文件 | • URL 严格强制以 `/` 结尾，规避反代 301 重定向<br/>• 401 触发独立密码提示<br/>• 409 Conflict 自动降级为逐级目录递归探针补齐 |
