# 任务交接单（HANDOFF）

> 更新时间：2026-12-27（Asia/Shanghai）
> 新会话先读本文件，再读 `docs/astra/ASTRA-USAGE.md` 与 `docs/astra/SKILL.md`；以 `git status` / `git diff` 为最终事实，不依赖旧对话或压缩后的记忆。

## 1. 任务目标与验收口径

- 目标：在 `D:\DSH\workspace\Create-Transporting` 的 **`astra-perf`** 分支上，由单个 Astra 子代理（`pirten / gpt-6.3-astra`，`astra-perf-all`）对 **Create: Village Transit 全模组所有部分** 做性能、代码效率、可维护性与可理解性优化；主代理全程指导、逐文件审核并独立构建/测试。
- 基线：`main` / `v0.4.0` 合并提交 `fbc3882`；`astra-perf` 从该提交创建，远端 `origin/astra-perf` 同步于 `fbc3882`。
- 验收标准：
  1. 现有功能/数据/NBT/网络协议/注册 ID/配置 key/Mixin 目标/测试语义不变；
  2. 全部 357 个单元/性能测试通过，`gradlew.bat build --offline --no-watch-fs --console=plain` 成功；
  3. 每批改动由主代理审核，保留逐文件收益/风险说明；子代理不 commit/push；
  4. 全部完成后由主代理提交到 `astra-perf`，经用户确认后再考虑合并/推送；
  5. 严格遵守 Astra 守则：不重复派发、不中途换模型、不手动压缩、78~80 轮前交接。

## 2. 已完成改动

### 2.1 已发布/归档（远端已同步）

- `v0.4.0` 已合并入 `main`：`fbc3882`（含 `v0.4.x` 全部提交、文档收尾与最终构建）；
- 标签已推送：`v0.4.0`、`archive/v0.4.x` → `8f06c0e`、`archive/Astra-work` → `7f37d79`；
- 远端分支 `v0.4.x`、`Astra-work` 已删除；当前远端只保留 `main` 与 `astra-perf`；
- 测试服务端 r83 与客户端已关闭（RCON 停止、客户端窗口退出、数据已保存）。

### 2.2 `astra-perf` 工作区未提交改动（`astra-perf-all` 产出，待最终审核/提交）

第一批（主代理已审通过）：
- `src/main/java/com/experiencedbutter/villagetransit/service/VillageTransitService.java`：去掉每 tick `new ArrayList<>(entries())`，live entrySet 上只原地改 record，broken key 循环后移除；
- `src/main/java/com/experiencedbutter/villagetransit/freight/service/VillageMailboxService.java`：每个 `afterMailTransfer` 钩子取一次 `orders()` 快照复用；
- `src/main/java/com/experiencedbutter/villagetransit/freight/box/ReceivingBoxBlockEntity.java`：`processPackages` 每次处理懒加载一次订单快照；
- `src/main/java/com/experiencedbutter/villagetransit/food/FoodFeeding.java`：每个食物只解析一次 `FoodProfile`，抽出 `scoreFood(food, profile, server)` 复用。

第二批（主代理审阅通过，附两项收尾要求）：
- `client/TrainTracker.java`：`trainShelfStorages` 只保留食物架排序（**待改**：当前仍全量复制 entries 再 removeIf，应直接单次遍历只收集 `FoodShelfMountedStorage` 条目再按 Y 稳定排序）；
- `client/FoodDispenserTargeting.java` + `ReceivingBoxTargeting.java`：action-bar 提示同文案/同颜色 20 tick 内节流、缓存 placementState；**待改**：节流条件加 `now >= lastStatusTick` 防 gameTime 回退，`clear()` 同时清 `lastStatusColor`；
- `client/ClientEvents.java`：`ClientPlayerNetworkEvent.LoggingOut` 清理 `ClientStationCache` / `ClientLampCache`；
- `client/MarketStationScreen.java`：自动接单配置行解析缓存（按 `configsList + filter`，随行缓存失效）；
- `client/ReceivingBoxScreen.java`：市场行解析与过滤视图缓存（按 `marketsList + filter`）；
- `network/ModNetwork.java`：`sendData` 单次捕获 `gameTime` 与 `VTConfig` 快照，去掉重复 import。

第三批/收尾中（出现于最近 `git status`，主代理尚未审核）：
- `src/main/java/com/experiencedbutter/villagetransit/food/FoodRegistry.java`（请按当前 `git diff` 核对）；
- 可能还有子代理安全收尾产生的后续 hunk；**以当前 `git diff` 为准**。

主代理已新增文档：
- `docs/astra/SKILL.md`：Astra 提供商守则原文副本（SHA-256 `35a8e45ae8c389d878f570f770998b55f498cb7a24a0911390192da482c52f79`）；
- `docs/astra/ASTRA-USAGE.md`：本项目适用的 Astra 子代理使用方式。

## 3. 已验证状态

- 2026-12-27 最终 clean build 通过：`gradlew clean build --offline --no-watch-fs --console=plain` → BUILD SUCCESSFUL；44 个测试套件、**357 个测试全部通过**；
- 0.4.0 最终产物：`build/libs/create_village_transit-0.4.0.jar`，1,208,467 字节，SHA-256 `ED6536B032AAF522402EAEF81485F2266C09499D130AEC819028DFC78BF5F60A`（基线 main）；
- `astra-perf-all` 报告：
  - 第一批 `mcdev_build` exitCode=0，BUILD SUCCESSFUL；
  - 第二批 `mcdev_build` exitCode=0，BUILD SUCCESSFUL，`compileJava`/`compileTestJava`/`test` 执行，仅既有弃用警告；
- 主代理**尚未**在第三批/FoodRegistry 改动后独立重跑最终构建/测试；
- `astra-perf-all` 会话（32 位 ID 前缀 `68d6d533`）在 2026-12-27 约 68 个 step / 96 次工具调用，已发送“按 Astra 守则安全收尾（78~80 轮前交接）”指示；当前未 commit/push；运行中状态请用 `list_agents` 与 `git status` 核实。

## 4. 下一步立刻执行

1. 确认 `astra-perf-all` 已停止/收尾完成（`list_agents`；如仍在运行，可等待或让它只完成当前单个文件并汇报，不再开新批次）；
2. 审核 `git diff`（12+ 文件，务必包含 `FoodRegistry.java` 及任何新 hunk），逐项确认：
   - 行为/NBT/网络/注册/配置/Mixin/测试不变；
   - 落实两处收尾：`TrainTracker` 单次遍历只收集食物架条目；两个 Targeting 的节流 `now >= lastStatusTick` 且 `clear()` 清 `lastStatusColor`；
   - 无遗漏的未审核改动/非预期文件；
3. 独立运行 `gradlew.bat build --offline --no-watch-fs --console=plain`（必要时 `test --rerun-tasks`），确认 357 测试通过并核对 jar；
4. 在 `astra-perf` 上提交审核通过的优化（不 push）；更新必要说明后向用户汇报；
5. 按用户决定合并/推送；若继续更多全模组优化，按 Astra 守则：
   - 新会话只做一个独立完整模块，不与已完成部分重叠；
   - 显式 `provider=pirten`, `model=gpt-6.3-astra`；
   - 不建探针/短会话；不重复派发；不中途换模型；不 `/compact`；
   - 接近 78~80 轮/180K~200K tokens 前按本文件模板再次更新 `HANDOFF.md` 并提示用户开新会话。

## 5. 关键约束与已排雷事项

- 不要修改/删除测试来通过；不要改 NBT 字段/结构、网络包字段语义、注册 ID、lang key、配方模型、配置 key/默认值、Mixin 目标签名/注入点、既有命令语法；
- 不要触碰 `run/` 世界数据、测试世界、日志、备份、客户端配置；不要启动服务端/客户端（当前已关闭）；
- 子代理不得 commit/push/切分支；主代理审核前不得直接合并；未获用户授权不得 push 或上传发布；
- 已修复且不能回退的 0.4.0 关键内容：未加载区块村间交易（`PendingWaybills`/`Mailboxes` + `GlobalStationMailMixin`）、组织交易自动接单双模式、3 格 StockTicker/创造板条箱、部分交付多包累计、原包 `cv_settled` 保留、错误包裹保留/红旗、交易站隐藏终态/`refreshOnly`/payload 压缩、压缩存档/终态历史 500/legacy DELIVERED 兼容；
- 已排雷：`pwsh` 子代理调用不要传 `justification`（空字符串也会触发 `invalid escalation`），应省略该键或同时给 `sandbox_permissions`；优先 `read/glob/grep` 与 `mcdev_build`；
- 模型选择配置：`D:\DSH\profiles\desktop\node_modules\dsh-minecraft-mod-dev\dsh.patch.yml` 的 `tool-subagent` 已设置 `modelSelection: true`、`modelDiscovery: true`（需 DSH 重启后在当前会话生效）；白名单在 `D:\DSH\profiles\desktop\cordis.patch.yml`；不要为验证模型再开探针子会话；
- 压缩配置（用户确认）：**主会话保留压缩**；`dsh.patch.yml` 恢复主 `mcmod` preset 的 `compaction-basic` / `command-compact` / `tool-result-pruner` 启用；新增克隆 preset `mcmod-astra`（仅该 preset 将三项压缩插件设为 `disabled: true`），并在 `tool-subagent` 的 `allowedAgentPresets` 加入 `mcmod` 与 `mcmod-astra`。以后 pirten/Astra 子代理必须传 `provider: "pirten"`、`model: "gpt-6.3-astra"`、`agent_preset: "mcmod-astra"`（需 DSH 重启后生效）；其他会话/子代理保持原压缩行为；
- 安全：本文件与提示词/日志中不得出现真实 API Key、Token、PEM、个人敏感信息或私有代码；提交前再次检查；
- 代码/测试/工作区当前状态以 `git status`、`git diff` 和 `list_agents` 为准。
