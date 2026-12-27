# Astra 子代理使用方式（Create: Village Transit 适配版）

> 依据：`docs/astra/SKILL.md`（Astra 提供商使用守则原文，SHA-256 `35a8e45ae8c389d878f570f770998b55f498cb7a24a0911390192da482c52f79`）
> 更新时间：2026-12-27；本文件与 `HANDOFF.md` 一起作为上下文压缩/新会话后的持久记忆。

## 1. 守则核心要求（速查）

1. **同一会话端到端完成开发与验证**：每个独立会话要从改代码走到跑测试；至少 2 轮用户对话，助手回复与工具调用合计至少 15 轮。单轮问答、只查一行或不用工具的短活并入主会话，不要单独开会话或凑轮数。
2. **多 Agent 不重复派发**：并行时各会话负责独立、互不重叠的模块/子任务；禁止把同一道题或完全相同的提示词发给多个会话反复跑。
3. **不压缩上下文，不中途换模型**：关闭自动压缩，不手动 `/compact`；同一会话不要切到非本站模型继续开发。
4. **用官方编程客户端接入**：优先 Codex CLI、Claude Code、OpenCode、Cline；支持 Responses 的客户端走 `/v1/responses`；审批交给用户，不使用未开放的自动审批模型。
5. **保护密钥、凭据与私有代码**：提示词、命令输出、日志、测试、交接文件中不得出现真实 API Key、Token、PEM 私钥、个人敏感信息、公司私仓或客户保密资料。
6. **提前交接**：接近 78~80 轮或上下文 180K~200K tokens 时，写 `HANDOFF.md` 并提醒用户开新会话；不要等到调用/上下文上限，也不要点撤回。

## 2. 本项目中的具体做法（以后一律遵守）

### 2.1 什么时候才允许创建 Astra 子会话

- 只有当子任务是**独立、可端到端交付的编程模块/子系统**（需要实际改代码并构建/测试，预计至少 2 轮交互、助手+工具 ≥15 轮）时，才创建 Astra 子会话。
- 以下情况**一律留在主会话**，不新开子会话：
  - 验证模型是否可用、确认 provider/model（不再创建 `model-probe-astra` 这类探针会话）；
  - 单轮问答、读一行代码、只查状态、只解释、只写文档；
  - 简单的构建/测试命令执行或短小修复。
- 子会话必须被要求“端到端”：分析 → 修改 → 构建/测试 → 汇报，不得只做只读探测就结束。

### 2.2 派发规则（禁止重复）

- 同一任务同一时间只派发一个 Astra 会话。
- 后续指导、补充约束、修复要求、验证请求，全部用 `send_message` 发给**同一个会话**，不要新开一个会话重发同一任务。
- 若确需并行：先按互不重叠的目录/模块切分（例如 `freight/service` 与 `client/` 分给不同会话），在各自提示词里明确 ownership 和禁止触碰的路径；不要把“整个模组优化”这种同一道题重复派给多个会话。
- 之前的 `astra-optimizer` / `astra-optimizer-2` / `model-probe-astra` 等重试或探针会话属于历史做法，**以后不再重复**。

### 2.3 会话连续性与上下文

- 一个 Astra 子会话启动后保持同一模型、同一会话直到任务完成；**不中途切换模型、不重启分身、不手动 `/compact`**。
- 持续关注会话进度（DSH 会话日志可统计 `step/start`、`tool/call`）：
  - 接近 **78~80 轮**（或上下文估计接近 180K~200K tokens）前，指示子代理**安全收尾**：只改完当前单个文件，不开启新批次；
  - 更新项目根目录 `HANDOFF.md`（按第 3 节模板），确认不含敏感信息；
  - 提示用户开新会话，并发送：`请阅读项目根目录的 HANDOFF.md，核对当前代码与进度后继续未完成任务。`
- **主会话保留压缩，只有 pirten Astra 会话不压缩**：
  - 主会话的 `mcmod` preset 保持 `compaction-basic` / `command-compact` / `tool-result-pruner` 启用（不关闭主会话压缩）；
  - 额外注册了不含压缩的专用 preset `mcmod-astra`（`D:\DSH\profiles\desktop\node_modules\dsh-minecraft-mod-dev\dsh.patch.yml`；克隆 mcmod 并将三项压缩插件设为 `disabled: true`）；
  - `tool-subagent` 的 `allowedAgentPresets` 已加入 `mcmod` 与 `mcmod-astra`；创建 **pirten/Astra 子代理时必须传 `agent_preset: "mcmod-astra"`**（同时显式传 `provider: "pirten"`、`model: "gpt-6.3-astra"`）；其他非 Astra 子代理保持继承/`mcmod` 压缩行为；
  - 上述配置需重启 DSH 后对新会话生效；生效前以及任何情况下，Astra 会话仍须在 78~80 轮/上下文上限前用 `HANDOFF.md` 交接，不依赖压缩后的记忆。
- 本主会话已经历过 DSH 上下文压缩；**不要相信旧对话记忆**，以 `git diff`、`CHANGELOG.md`、`HANDOFF.md` 和本文件为准。

### 2.4 模型与参数

- 仅在需要特定模型时显式指定，使用：
  - `provider`: `pirten`
  - `model`: `gpt-6.3-astra`
  - `agent_preset`: `mcmod-astra`（无压缩专用 preset）
- 模型选择能力已配置在 DSH：`D:\DSH\profiles\desktop\node_modules\dsh-minecraft-mod-dev\dsh.patch.yml` 的 `tool-subagent` 配置 `modelSelection: true`、`modelDiscovery: true`；白名单在 `D:\DSH\profiles\desktop\cordis.patch.yml`。
- 不为了“确认模型”新建子会话；需要核对时读子会话日志里的 `model/selection` 即可。
- DSH 中 `pirten` 路由使用 `openai-responses` API；保持官方/兼容客户端与用户审批策略，不使用自动审批模型。

### 2.5 子会话提示词必须包含

1. 工程绝对路径、当前分支、基线提交、工作区是否干净；
2. 允许修改的目录/模块和**禁止触碰**的路径（`run/`、日志、测试世界、备份、客户端配置等）；
3. 不能破坏的行为清单（尤其货运/交易/包裹/Mixin/数据兼容/既有客运餐饮航空等）；
4. 不允许修改/删除测试，不允许改 NBT/网络/注册 ID/配置 key/资源语义（除非明确申请并说明兼容）；
5. 不允许 commit / push / 切分支 / 启动服务端客户端；
6. 必须运行真实构建/测试（`gradlew.bat build --offline --no-watch-fs --console=plain`，或 `mcdev_build`），并如实报告结果；
7. 必须逐文件说明改动目的、收益、风险、未改变的行为、未做项；
8. 接近 78~80 轮或上下文接近上限时：安全收尾并汇报，不开启新批次；
9. 提示词/汇报中不得包含任何密钥、Token、PEM、个人敏感信息或私有代码。

### 2.6 安全与隔离

- 不把 API Key / Token / 密码 / PEM 私钥写入提示词、命令输出、日志、测试或 `HANDOFF.md`；
- 不复制公司/客户的私有或保密代码；如需日志证据，只保留必要片段并脱敏；
- 建议在隔离环境/仅开放该项目目录的启动方式中运行外部 Agent（参考守则中的隔离启动脚本）。

## 3. 交接模板（项目根目录 `HANDOFF.md`）

```markdown
# 任务交接单（HANDOFF）

## 1. 任务目标与验收口径
- 目标：...
- 验收标准：...

## 2. 已完成改动
- `path/to/fileA`：...

## 3. 已验证状态
- 已运行命令：`...`
- 当前结果：通过 / 剩余失败点...

## 4. 下一步立刻执行
1. ...
2. ...

## 5. 关键约束与已排雷事项
- 不要修改 ...
- 已排除假设 ...
```

交接后提示用户新开会话并发送：
`请阅读项目根目录的 HANDOFF.md，核对当前代码与进度后继续未完成任务。`

## 4. 当前已做的合规调整

- 停止创建一切“模型验证/探测”短会话，后续只在主会话或已有子会话里核对日志与配置；
- 停止把同一优化任务重发给多个 Astra 会话；正在进行的 `astra-perf-all` 是唯一一个全模组优化会话，后续收尾/续做都通过同一会话或 `HANDOFF.md` 的新会话完成；
- 主会话保留 DSH 压缩；新增 `mcmod-astra` preset（关闭压缩插件），以后 pirten Astra 子代理通过 `agent_preset: "mcmod-astra"` 启动；
- 子会话保持 `pirten / gpt-6.3-astra`，不中途切模型、不手动压缩；
- 已检查 `astra-perf-all` 接近 78~80 轮阈值（约 68 步/96 次工具调用），已发送安全收尾指示；本文件与 `HANDOFF.md` 在其收尾期间落盘；
- 新会话续做时按 `HANDOFF.md` 第 4 节执行，不再重复已审核通过的第一、二批优化。
