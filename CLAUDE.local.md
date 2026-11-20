# Local Workspace Overrides & Domain Rules (Aperire)

> 本文件为当前仓库（Aperire）的强约束覆写规则，任何 Agent 编写或排查代码时必须严格遵守。
> **优先级声明**：凡与 [`AGENTS.md`](AGENTS.md) 存在冲突处，**严格以本文件中的 `[Override]` 规则为最高准则**。

---

## 1. Architecture & Exploration Overrides (架构与排查边界覆写)

- **[Override] 三方依赖与外部源码绝对封印（Hard Black-Box Boundary）**：
    1. **严禁刺探外部源码**：严禁以任何手段解压（如 `unzip`、`unar`、`tar`）、搜索、读取或反编译外部依赖文件（包括 `~/.gradle/caches`、`jar`、`aar`、`sources.jar`、`node_modules` 等任何非本项目仓库的外部路径）。
    2. **公开参数即为契约终点**：使用或排查三方库及系统组件时，其暴露的公开类定义、构造函数、方法签名与参数契约即为全部信息边界。严禁以“求证计算逻辑”、“验证算法细节”或“探究底层为什么不生效”为由下钻阅读私有实现。
    3. **业务闭环严格自限**：所有代码排查、缺陷定位与功能修改 **100% 局限在当前仓库项目业务文件内**。
- **[Override] 开发期零包袱，拒绝降级兼容**：
  本项目处于纯粹开发阶段，无线上历史数据或向后兼容负担。任何设计、Room 数据库 Schema 与架构均可彻底推倒重来。严禁编写防御性降级逻辑、迁移过渡垫片（shims）、兼容回退分支或保留废弃（`@Deprecated`）冗余代码。重构或修复缺陷时必须直击源头彻底替换，并同步改写所有内部调用方。
- **排查轮次硬上限**：单次调研或排查任务的工具调用往返严格控制在 **20 轮以内**。若连续 3 轮工具调用未获取实质性新信息，必须立即停止发散，基于已有充分证据收敛并交付确定性结论。

---

## 2. Device Profiling & Kernel-Safe Tracing Discipline (真机性能分析与内核安全准则)

- **真机开发环境已知风险**：开发设备运行 Android 16（测试版内核 5.15）+ KernelSU-Next 3.1.0（基于内核动态 Tracepoint 与 Kprobe 拦截系统调用）。
- **严禁使用的危险 Profiling 选项（绝对禁令，防止手机崩溃重启）**：
    1. **严禁启用内核级调度追踪（ftrace sched）**：严禁在 Perfetto / Atrace 参数中传入 `sched`、`sched/*`（如 `sched_switch`、`sched_wakeup`）或 `raw_syscalls/*`（如 `sys_enter`）。在内核调度器（`schedule()`）持锁上下文中触发 ftrace 事件，会与 KernelSU-Next 动态 Hook 产生递归重入死锁，瞬间引发 Linux 内核 Panic 导致手机硬件复位硬重启。
    2. **严禁分配过大环形缓冲区**：严禁使用 `-b 16mb` 或更高大内存分配，避免在调度上下文触发连续物理内存锁页竞争。单次缓冲区大小严格限制在 `size_kb: 4096`（4MB）以内。
- **三步极简高效 Profiling SOP（单次交互必须控制在 3 轮内收敛，严禁碎片化试探）**：
    1. **Step 1: 一行命令前置就绪 (One-Shot Preflight)**：
       必须同时激活应用与系统级 Atrace 标签（避免第三方普通 App 的 View/Choreographer 切片静默丢失）：
       ```bash
       adb shell "setprop debug.atrace.app_cmdlines com.dollchestra.aperire && setprop debug.atrace.tags.enableflags 0xffffffff"
       ```
       配置固定使用 `.agents/skills/runtime-debugger/configs/safe_jank_config.pftxt`（已内嵌 4MB 环形缓冲、0 个内核 sched、开启 `record_thread_names: true` 以及 `gfx view am wm input dalvik res database` 和 `frametimeline`）。
    2. **Step 2: 明确时间窗口与协同单次录制 (Synchronized Single Recording)**：
       严禁在未与用户确认前盲目录制空跑。通过 AskUserQuestion 确认“手机已停在目标界面，启动后立即操作”，设置 10~12 秒充裕窗口，单次录制直达目标：
       ```bash
       record_android_trace -c .agents/skills/runtime-debugger/configs/safe_jank_config.pftxt -n -o /tmp/target.perfetto-trace
       ```
    3. **Step 3: 聚合 SQL 单次穿透分析 (Single-Round Aggregated SQL Diagnostic)**：
       严禁进行“查进程 -> 查线程 -> 查切片 -> 逐层找 parent_id”的十几轮挤牙膏式低效试探。必须直接运行现成的一键聚合脚本：
       ```bash
       trace_processor -q .agents/skills/runtime-debugger/scripts/profile_jank_summary.sql /tmp/target.perfetto-trace
       ```
       该脚本一次性并发提取：FrameTimeline 卡顿与丢帧分布、Input 触摸抬手时间锚点（ACTION_UP）、主线程 Top 耗时切片（`Recomposer:recompose` / `applyChanges`）、RenderThread 管线耗时与锁争用，单轮即可交付端到端因果诊断结论。
