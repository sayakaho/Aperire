---
name: locate-bug
description: >-
  针对具体缺陷、异常报错、状态死锁或未预期行为进行定向根因溯源（RCA）。
  派发专属的 bug-investigator 子代理在隔离沙箱中执行假设驱动的因果验证，配合边际收益（ROI）自检 Hook 防止钻牛角尖与低价值空转。
  触发时机：当用户要求定位 Bug 根因、排查报错、分析崩溃原因或排查异常行为时。
---

# Locate Bug Workflow (`/locate-bug`)

本技能是一个高信噪比的缺陷根因定位（Root-Cause Analysis）编排工作流。它将繁琐的日志过滤与跨文件调用链追踪隔离在专属的 **`bug-investigator`** 子代理（`.claude/agents/bug-investigator.md`）中，确保主会话上下文干净，并通过底层 ROI 巡检 Hook 杜绝钻牛角尖与无意义的漫游。

---

## 1. 核心流程与职责分工

```mermaid
flowchart TD
    UserQuery["用户提出定位 Bug / 异常分析诉求"] --> Prep["步骤 ①: 梳理前置线索 (现象描述 / 候选文件 / 单次只读 Logcat)"]
    Prep --> Dispatch["步骤 ②: 派发 Agent(subagent_type: 'bug-investigator')"]
    Dispatch --> SubagentRun["bug-investigator 执行假设驱动的因果追踪 (充足视窗读取 + 因果闭环即停)"]
    SubagentRun --> HookGuard{"investigator_guard ROI 巡检 Hook"}
    HookGuard --"每满 5 次调用"--> ROICheck["注入操作轨迹与边际收益 (ROI) 自检提示，阻断死胡同与碎片读取"]
    ROICheck --> SubagentRun
    SubagentRun --> DeliverReport["子代理产出三段式收敛报告 (根因 + 证据链 + 最小根治蓝图)"]
    DeliverReport --> MainRelay["步骤 ③: 主会话向用户呈现根因结论与可点击代码锚点"]
```

---

## 2. 标准执行步骤

### 步骤 ①：整理前置线索
在派发子代理前，快速整理已知上下文（不要在主会话中自行展开多轮代码搜索）：
1. **异常现象与复现路径**：用户描述的失效表现或报错信息。
2. **候选代码范围**：用户提及的文件、模块或路由名称。
3. **运行时错误快照（仅在用户要求结合日志排查时）**：可在主会话执行一次非侵入式日志提取（如 `adb logcat -d --pid=$(adb shell pidof com.dollchestra.aperire) | tail -n 120`）并将关键片段传入子代理，或直接交由子代理拉取。

### 步骤 ②：派发 `bug-investigator` 子代理
调用 `Agent` 工具，指定 `subagent_type: "bug-investigator"`：

```json
{
  "subagent_type": "bug-investigator",
  "description": "定位 <具体缺陷简述> 根因",
  "prompt": "请排查以下缺陷并定位源头根本原因（Root Cause）：\n\n【现象描述】：...\n【相关文件/模块线索】：...\n【已知日志/上下文】：...\n\n请遵循假设先行与 ROI 准则，一旦验证完整因果链条立即收敛并返回三段式报告。"
}
```

### 步骤 ③：主会话交付结论
接收 `bug-investigator` 的结构化报告后，直接向用户清晰呈现：
1. **根本原因（Root Cause）**：一句话点透物理机制。
2. **代码与时序证据**：保留可点击的 `file_path:line_number` 引用与时序闭环。
3. **最小化根治建议**：说明源头修复方案，供用户确认是否立即实施修复。
