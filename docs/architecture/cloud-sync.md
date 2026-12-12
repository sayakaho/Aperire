# 本地 `.aperire` 备份与多设备云同步架构 (Backup & Cloud Sync Architecture)

[← 返回架构总览](overview.md)

本文档详述 **Aperire** 的统一快照与多端收敛体系：本地手动/定时备份（`.aperire` 自包含冷备归档）与多设备云同步（Google Drive / OneDrive / WebDAV / S3 兼容存储高频热同步）共用同一套 `SnapshotPayload` 契约与 `SyncCoordinator` 收敛内核，按存储介质分流传输封装。

---

## 1. 统一内核与介质分流拓扑

```mermaid
flowchart TD
    Engine["统一快照与合并内核 (SyncCoordinator / SyncMetadata)"]

    subgraph Local ["本地冷备 (.aperire ZIP 归档)"]
        ArchiveIO["AperireArchiveIO"]
        AutoBackup["LocalAutoBackupManager (WorkManager)"]
        ManualBackup["StorageSettingsViewModel (手动导出/恢复)"]
    end

    subgraph Cloud ["多端热同步 (CloudSyncRepository)"]
        SnapJson["sync_snapshot.json (纯 JSON 毫秒级双向收敛)"]
        CoverDelta["按 coverHash 增量同步封面 (WebDAV / S3 covers/ · GDrive / OneDrive 封面同步)"]
    end

    subgraph LocalSSOT ["本地单一真相源 (Room + 沙盒封面库)"]
        DB[("AppDatabase (books / book_sources / book_fingerprints / tombstones / progress / history / bookmarks / categories)")]
        Covers["filesDir/covers/{coverHash}.webp"]
    end

    ManualBackup --> ArchiveIO
    AutoBackup --> ArchiveIO
    ArchiveIO --> Engine
    Cloud --> Engine
    Engine <--> DB
    ArchiveIO <--> Covers
    CoverDelta <--> Covers
```

---

## 2. `.aperire` 归档规范（Cold Snapshot）

本地手动备份与定时自动备份统一导出为 **`.aperire`**（标准 ZIP 容器，`application/zip`）：

```text
Aperire_Backup_yyyyMMdd_HHmmss.aperire
├── manifest.json             # DEFLATE (<1KB)，恢复预检毫秒级读取摘要
├── snapshot.json             # DEFLATE，全量业务快照 (SnapshotPayload)
└── covers/                   # 可选 (scope.includeCovers = true，默认开启)
    └── {coverHash}.webp      # STORED 原样存储，最长边 <= 640px WebP
```

### 安全与脱敏边界
- **严禁写入快照**：本地沙箱绝对路径 `localFileUri`、设备专属 SAF `content://` URI、扫描目录配置、WebDAV 密码、S3 Secret Access Key 与 Google / OneDrive OAuth Token。
- **保留便携远端源**：`WEBDAV` / `GOOGLE_DRIVE` / `ONEDRIVE` / `S3` / `ONLINE_PLUGIN` 的规范化 `originUri` 与 `originDisplayPath` 随 `SnapshotPortableSource` 写入快照，换机恢复后云端书籍即可一键拉取正文。

---

## 3. 确定性多端冲突收敛机制

| 维度 | 收敛策略 | 说明 |
| :--- | :--- | :--- |
| **书目身份对齐** | 二级对齐：`bookUuid` 优先，未命中时用 `fingerprints.fileHash` 反查本地 `book_fingerprints` | 两台设备独立导入同一文件产生不同 UUID 时，按 `createdAt` 更早者（平手取字典序更小者）确定性收敛至同一 `bookUuid`。 |
| **彻底删除墓碑** | `book_tombstones`（90 天自动修剪） | 若 `purgedAt > max(lastReadAt, metadataUpdatedAt, shelfStateUpdatedAt, createdAt)` 则清理本地记录；新重新导入的书自动覆盖旧墓碑。 |
| **在架意图** | `shelfStateUpdatedAt` LWW | 在架（`ON_SHELF`）与归档（`ARCHIVED`）双向同步，互不破坏历史与进度。 |
| **书目详情** | `metadataUpdatedAt` LWW + 空字段互补 | 较新的用户编辑胜出，同时补全空白字段。 |
| **封面资产** | `coverUpdatedAt` LWW + 按 `coverHash` 差量传输 | 本地 `.aperire` 恢复直接落盘；云同步阶段 2 仅下载本地缺失封面、仅上传远端缺失封面，单张失败不阻塞主元数据同步。 |
| **双轨阅读进度** | 续读轨 `resume*` 走 60 秒时钟漂移守卫 LWW；已读轨 `read*` 走严格单调最大值 | 无本地源文件时依然完整落库，后续导入或关联源文件时无缝续读。 |
| **阅读历史** | `(bookId, startedAt)` 并集 + 同主键时长/章节名补全 | 绝不覆盖丢失另一端阅读会话。 |
| **书签** | `bookmarkUuid` + `(bookId, chapterIndex, charOffset)` 双重去重并集 | 随快照保留 `chapterTitle` 快照。 |
| **分类与规则** | 按 `name` 对齐，`displayOrder` 与 `autoRuleJson` 按 `updatedAt` LWW；归属并集 | 完整备份并同步分类排序及自动归类规则。 |

---

## 4. 核心代码映射

| 组件 | 源码文件 |
| :--- | :--- |
| **统一快照模型** | [`SyncMetadata.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/SyncMetadata.kt) |
| **`.aperire` 归档编解码** | [`AperireArchiveIO.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/AperireArchiveIO.kt) |
| **快照构建与收敛引擎** | [`SyncCoordinator.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/SyncCoordinator.kt) |
| **统一本地备份与云同步门面** | [`CloudSyncRepository.kt`](../../core/data/src/main/java/com/dollchestra/aperire/data/remote/sync/CloudSyncRepository.kt) |
