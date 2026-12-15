# HANDOFF — Create: Village Transit 完整交接（新会话直接读本文件即可接手）

> 本文件凝练了整个开发对话的技术事实、决策、进度与续做步骤。新会话请先读完本文件，再按文末「续做路线」继续，不需要翻旧对话。

## 0. 一句话现状
- 仓库：`D:\DSH\workspace\Create-Transporting`（git，分支 main）；模组 id `create_village_transit`；MC **1.21.1** / **NeoForge 21.1.228** / **Create 6.0.10**；可选前置 **Create: Aeronautics（Sable 2.0.6）**。
- 当前 HEAD：见 `git log -1`（v0.3 P2 进行中，`mod_version` 仍为 0.2.68）；工作区干净；最近一次 `gradlew build test` 通过（41 个单测）。
- 版本线：**v0.1.x 冻结**（截止 v0.1.17）；**v0.2.68 = 航空线 Beta 完成态（可发布）**；**v0.3.x = 餐饮系统（进行中，P0/P1 完成，P2 大部分完成）**。
- 新会话的工作区：**直接沿用本目录即可**（所有代码、文档、git 历史、`run/server` 与 `client-smoke` 测试环境都在里面）。

## 1. 环境（重装系统后已配置好）
- JDK：`E:\JavaDevelopmentKit\temurin-{8,17,21,25}`；用户 `JAVA_HOME` 与系统 PATH 首位 = `temurin-21`；`~/.gradle/gradle.properties` 已登记 4 个 JDK 给 toolchain。
- 构建：`gradlew build test --no-daemon`（依赖已缓存，通常 10–20s）。
  - 需联网下载时走 Clash 系统代理（端口 7897）：加 JVM 参数 `-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=7897 -Dhttps.protocols=TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2`（不强制 TLS1.2 会出现 `Remote host terminated the handshake`）。
- 测试服务端：`run\server`（`gradlew runServer`，RCON 通过 `tools\rcon.ps1`，端口 25575/25565；`run\server\mods` 里有 Sable + Aeronautics）。
- 隔离测试客户端：`client-smoke\`（纯 jar 隔离端，classpath 不含 Create；`gradlew -p client-smoke runClient`，已配 `--quickPlayMultiplayer 127.0.0.1:25565`；`client-smoke\run\mods` 需放：create-1.21.1-6.0.10、sable-neoforge-2.0.6、create-aeronautics-bundled-1.3.2、本模组 jar）。
- 生产客户端（玩家实际游玩，只读参考，切勿改）：`E:\Minecraft\.minecraft\versions\1.21.1-qsserver-PC`（299 mod，本模组 0.2.66；含 FD/FD 附属、Kaleidoscope 系列、Vinery、createfood、create-central-kitchen 等）。
- 实机验证：无人手动协助，用 RCON / `client-smoke` 自动跑；**结束务必关闭测试客户端与服务端进程**；同一时间只保留一个客户端；避免强杀（RCON stop 优先）。
- 习惯：每阶段 `gradlew build test` 通过 + commit + tag（v0.3 阶段 tag：`v0.3.0-p1`、`v0.3.0-p2`）。

## 2. v0.2.x 既定结论（不要回退）
- **可选航空依赖**：`AviationCompat`（检测 Sable+Simulated，缺失则纯列车玩法）；`SableBridge` 全程反射，不 import Sable 类。
- **渲染**：物理结构上的乘客由 `SeatBlockEntityRenderer`（座垫方块实体渲染）绘制，**无实体、无延迟**；`aeronautics.spawnSeatVillagers` 默认 false（仅用于清理旧存档遗留实体）；已删除 `villagersInPlotSpace` 死配置；旧方案见 `ARCHIVE.md`。
- **Sable 安全 API**：`LevelPlot.getLoadedChunks()` → `PlotChunkHolder.getChunk()` → `LevelChunk.getBlockEntities()` 可枚举结构内方块实体（**不要**用 `level.getChunk(plotPos)`/逐方块扫描——曾导致崩服）；`SubLevelIndex` 每 tick 缓存子层级枚举；`SableBridge` 反射方法全缓存。
- **服务端单更兼容**：0.2.67→0.2.68 未改 
etwork/`、`registry/`、`client/`、`mods.toml`，旧客户端可连（v0.3 起双端都要更新）。
- **经济默认值**（`VTConfig`）：`aeronautics.premium 1.5`、`classification.groundPremium 1.25`、`aeronautics.speedBonus 0.6`、`aeronautics.routeFatigueScale 0.4`、`aeronautics.hourlyCapPerStructure 20000`、`aeronautics.ownerShare 0.6`、`aeronautics.freeDistance 256`、`classification.aircraftThreshold 30`、`aeronautics.requireNameplateOwner true`。无乘客在车上时 100% 归铭牌主人；60/40 分账；铭牌主人离线也入账（先查持久化的 `WalletNames`，再回落 profile cache）。
- **载具分类**：行驶中采样离支撑面（含水）最大高度，≤阈值算车/船/地效飞行器（地面溢价、无速度系数），>阈值算航空器（航空溢价+速度系数）。
- **其它**：`AviationPassengerState` 暂停状态持久化（NBT `PausedStructures`）；分体/合并按每秒快照推断（`[split]`/`[merge]`），消失结构 10 分钟宽限后旅客回站；静态状态表周期 prune；时钟统一游戏 tick；`/cvtransit` 子命令含 status/sable/dock/dockbind/links/passengers/seatrescan/wallet/payouttest/patience/diag 等。
- 文档：`ARCHIVE.md`（废案）、`AERONAUTICS-TESTING.md`、`AERONAUTICS-ARCH.md`、`AERONAUTICS-ECONOMY.md`、`API.md`、`CHANGELOG.md`、`release-materials/`。

## 3. v0.3.x 餐饮系统（进行中）
### 3.1 已确认口径（用户拍板）
1. **支持范围**：原版（含药水、谜之炖菜、蜂蜜瓶、牛奶桶、蛋糕等）＋ Farmer's Delight 1.3.4 及其附属（corn_delight、culturaldelights、ends_delight、rusticdelight、storagedelight、trailandtales_delight）＋ createfood ＋ create-central-kitchen ＋ Kaleidoscope 系列（cookery/tavern/grilling/end/nether/dim_wine/bloodwine/flora/compat）＋ Let's Do: Vinery；**排除** “食用不消耗” 物品（`artifacts:eternal_steak` 等，黑名单 `#cvtransit:food_blacklist` + 内置）与纯装饰物。
2. **可放置食物口径 A**：折算为单人份（FD 大菜用 `FeastBlock.getServingItem(state)`；Kaleidoscope 盘/碗/竹筒饭、酒类本身即单人份）。
3. **食用**：复现原版数值与效果；**返还容器**（玻璃瓶/碗/桶）；容器回到同载具容器（置物台空位→保险库→其它容器→掉落），未加载时进队列。
4. **封装食物 = 数据组件**：原物品 + 自定义组件 `cvtransit:packaged` + `MAX_STACK_SIZE=1` + `CUSTOM_NAME` “封装的xxx”；解封=移除组件；GUI 橙框（NeoForge GUI 装饰事件优先，否则一 处 client mixin）。
5. **解封时机**：任何从 `ItemStackHandler#extractItem` 提取（溜槽/漏斗/动态物品接口）→ 先解封（窄 mixin，仅服务端、仅带组件时）；掉落/拆解（`Containers.dropItemStack`）→ 掉出即解封（第二处窄 mixin）。
6. **食物置物台**：`create:depot` 模型；顶部两个亮灰方框改橙黄；**运行时从 Create 贴图派生改色**（不复制/不提交 Create 素材，失败回退原贴图）；配方 `create:depot` + `minecraft:bread` 无序；世界内同普通置物台；仅列车（Contraption）与物理结构（Sable）上可食用/参与系统；物理结构归属同座垫（`BY_STRUCTURE`）；破坏掉内容物；扳手拆卸；右击顶部判定区食用（饱食已满且非 `canAlwaysEat` 则拒）。
7. **食物配发站**：16 色 `create:<color>_postbox` 模型（侧面/顶部黑框与旗杆改橙黄，主体保持 Create 16 色，染料转换/水洗）；配方 对应色邮箱 + `minecraft:bread` 无序；GUI 复用邮箱布局去掉两个包裹模式按钮；**绑定方式=邮箱式目标选择**（参考 Create `PackagePortBlockEntity.target` + `PackagePortTargetSelectionHandler` + `PackagePortConfigurationPacket`），一个目标：**列车站点** 或 **对接连接器**；受限存储（与邮箱一致，只存支持食物且不可堆叠）；到站/对接时配发：先填置物台 → 再塞空闲保险库（列车：Contraption；物理结构：`LevelPlot.getLoadedChunks()` 枚举保险库）。
8. **旅客进食**：列车行进（物理结构同理）每 10s（可配）一次；占位评分 = 营养 + 2×饱和 + 4×效果数；计入到站报酬（平衡后调）；喂完后检查整列保险库有无封装食物 → 解封放回置物台。
9. **跨未加载区块**：全部状态写入台账（`TrainManifest` / `VillageTransitData`，`DataVersion 1→2` 只增字段），BE 只是视口与交互层，不依赖 BE tick。
10. **v0.3 双端必须更新**（新增方块/物品/组件/mixin）。

### 3.2 已完成代码
- `FOOD-SPEC.md`（P0 调研：贴图名、模型、类名、钩子、Sable 枚举 API）。
- `food/FoodProfile`、`FoodEffect`、`FoodRules`（纯逻辑；黑名单、口径 A 折算、容器优先级、占位评分、canEat）、`FoodRegistry`（原版 FOOD / 药水 `POTION_CONTENTS` / 炖菜 `SUSPICIOUS_STEW_EFFECTS` / 蜂蜜 / 牛奶 / 蛋糕；反射 `getServingItem` 折算方块菜；Vinery 适配键；黑名单标签）、`FoodEating`（eat + containerOf）；单测 `FoodRulesTest`、`FoodProfileTest`。
- `food/FoodShelfBlockEntity`（1 格不可堆叠、NBT `Held`、同步、`BY_STRUCTURE` 结构登记、`hasFood/profile`）；`food/FoodShelfBlock`（世界内放/取、仅载具上可吃、破坏掉落内容物、玩家食用容器返还（先背包后掉落））；`client/FoodShelfRenderer`（置物台上方显示食物）；注册 `ModBlocks/ModItems/ModBlockEntities.FOOD_SHELF`；资源 blockstate/模型（直接引用 `create:block/depot_top`、`depot_side`、`andesite_casing`）/物品模型/战利表/配方/中英 lang。
- 注意 1.21.1 API 事实：无 `DataComponents.CONSUMABLE`/`USE_REMAINDER`；炖菜组件为 `DataComponents.SUSPICIOUS_STEW_EFFECTS`；`ItemRenderer.renderStatic` 为实例方法；`LootParams.Builder` 无 `getOptional`（掉落改走 `playerWillDestroy`）。
- 进度文档：`v0.3-PROGRESS.md`。

### 3.3 待做（按顺序）
**P2 剩余**
1. 列车归属：在 `TrainTracker` 扫描 contraption 时记录置物台本地坐标（`carriage + localPos`）写入 `TrainManifest`，并做 §3.1-9 的台账同步；
2. 橙黄改色：验证 NeoForge 1.21.1 sprite source 入口，运行时从 `create:textures/block/depot_top.png` 派生改色 sprite（失败回退原贴图）；`postbox` 纹理为 `create:textures/block/post_box/post_box_<color>.png(_closed)`；
3. 扳手拆卸（Create `IWrenchable`）与内容物保留；
4. 容器返还接入载具容器优先级（替代当前“背包/掉落”）。
**P3** 食物配发站（16 色、模型/改色、GUI 参考 `PostboxScreen`/`PackagePortMenu`、目标选择包、受限存储、到站/对接配发、`cvtransit:packaged` 组件 + 橙框、两处解封 mixin、配方）。
**P4** 进食活动（10s、占位评分、到站报酬加成）、`TrainManifest`/`VillageTransitData` 台账字段、`DataVersion 2`、跨未加载区块。
**P5** 打磨（JEI/本地化/配置/调试命令）、更新文档、实机验证（用 client-smoke + run/server，结束后关进程）、`v0.3.0-beta` 发布（首批客户端与服务端都要发新 jar）。
**P1 遗留**：Kaleidoscope 代码型效果/Kaleidoscope 可放置方块取餐入口细化；Vinery `applyEffects(ItemStack, Level, LivingEntity)` 反射调用实现。

## 4. 关键坑（务必避免）
- 绝不在 Sable plot 上用 `level.getChunk(...)` 或逐方块扫描（会触发生成/越界崩服）；用 `LevelPlot.getLoadedChunks()` 的方块实体枚举或 BE 自登记。
- `SubLevelContainer` 不能在专用服加载（含 ClientLevel 重载）；客户端类只在 `FMLEnvironment.dist.isClient()` 分支引用。
- 不要用 `System.currentTimeMillis()` 做游戏逻辑计时（统一 tick）；静态表要 prune。
- 旧版村民实体清理只清带 `create_village_transit_structure` 标签的，别误删列车村民（无结构标签）。
- Sable `Contraption.getBlockEntityNBT` 会带任意 BE（javap 验证），但列车上的 BE 不被常规 tick → 逻辑写台账。
- `gradlew` UTF-8 文件需无 BOM（曾因 BOM 导致 `settings.gradle` 解析失败）。

## 5. 新会话开场建议
“读 HANDOFF.md、FOOD-SPEC.md、v0.3-PROGRESS.md；从 §3.3 P2 剩余第 1 项开始继续做 v0.3 餐饮系统，每阶段 build test + commit + tag；可开 client-smoke/run-server 实机验证，结束后关闭进程。”
## 6. v0.3.0-beta 状态更新（第 31 轮后）

- 版本号已是 `0.3.0-beta`（`gradle.properties`），tag `v0.3.0-beta`；产物 `release-materials/create_village_transit-0.3.0-beta.jar`；`client-smoke/run/mods/` 已放好该 jar（无旧版）。
- 新增（相对上文 §3.2）：`FoodRegistry` 方块菜反射折算；`FoodEating` 代码型效果（honey/milk/Vinery `applyEffects` 反射）；`FoodShelfRenderer`；构建期改色任务 `recolorCreateTextures`（depot 顶 + 16 色 postbox → `build/generated/recolored`）；置物台扳手/掉落/容器返还 `ContainerReturn`（结构容器优先级）；列车置物台布局 `TrainManifest.shelfLayout`/`shelves`；`ModDataComponents.PACKAGED` + `Packaging` + `ItemStackHandlerMixin` + `ContainersMixin`；16 色配发站 `FoodDispenserBlock(Entity)`（9 格受限、染料/水洗、绑定目标字段）；`DispenserBindPayload` + `SelectionMode` 复用；`FoodDispensing`（站配发 `dispenseAtStation`、连接器配发 `dispenseAtConnectors`、补货解封 `refillShelvesFromStorage`、容器返还 `returnPendingContainers`）；`FoodFeeding`（每 10 s 喂食 + 占位评分）；`ArrivalSettlement` 结算加成；`DataVersion 2`；`CHANGELOG.md` 0.3.0-beta 条目。
- 已通过：`gradlew build test`（41 测试）、专用服务端烟测（`Done (4.065s)`，无配方/模组/mixin 错误，进程已关）。
- 未完成（beta 已知限制 / 续做项）：置物台 BE↔`manifest.shelves` 列车同步；物理结构侧喂食与航空结算并入 `mealBonus`；配发站 GUI；完整 Create 邮箱模型（当前 cube 占位）；封装食物 GUI 橙框；Kaleidoscope 取餐入口细化；喂食间隔配置项；`client-smoke` 客户端实机验证（jar 已就位；需同时起 runServer 与 client-smoke，结束关进程）。

## 7. v0.3.0-beta 最终增补（第 35-36 轮）
- 模型：构建期从 Create jar 派生 `food_shelf`（depot 几何）与 16 色 `food_dispenser`（postbox 几何）；配发站新增 `FACING`（16 色 blockstate 四向）。
- 配发站 GUI（`FoodDispenserMenu` + `FoodDispenserScreen`，空手右键开 GUI、潜行空手进绑定选择）；封装食物 GUI 橙框（`PackagedFoodDecorator`）。
- 列车置物台交互改由 `AbstractContraptionEntityMixin.handlePlayerInteraction` 处理（食物读写在 `manifest.shelves`）。
- 喂食间隔配置项 `food.feedIntervalTicks`（默认 200）。
- 已知限制：列车上置物台食物无视觉显示（交互可用）；Kaleidoscope 可放置食物走通用 FOOD 组件分支；GUI/右键点击未做自动化点击验证。
- 发布说明：`release-materials/RELEASE-0.3.0-beta.md`。

## v0.3 实机测试待办（第 44 轮记录）
- 已验证通过：贴图（置物台顶框/16 色配发站桶箍与旗杆）、置物台平躺渲染（2D 物品平摊）、置物台交互（顶面/侧底面/潜行）、配发站 GUI（Create 邮箱同款+地址栏）、配发站常规交互（空手/非食物开 GUI、Shift 放方块）、绑定流程（Create 列车站点/连接器选择与更新目标、HUD 提示、未选目标/超距拦截、放置绑定、Shift 贴站点放置、地址栏显示）。
- 自动化：`DispenserRecipeTest` 校验 16 基础 + 16 换色 + 15 水洗配方 + 标签 + 本地化键；`gradlew test` 64 项全绿。
- 待办测试（测试端无 JEI、远程操作不便暂略）：
  1. JEI/游戏内配方检查与工作台换色、鼓风机水洗实机；
  2. 封装食物：保险库内显示/取出解封（GUI、溜槽、漏斗、传送带、机械臂、移动式物品接口、破坏/拆解）；封装物品不可吃/不可放/不可存；
  3. 列车侧：置物台随车显示、玩家行进中吃/容器/立即补货、旅客喂食与计分上限、到站结算、列车重组；
  4. 物理结构（Sable）侧：结构置物台/保险库/配发/喂食/航空结算；
  5. 生产整合包：FD/Kaleidoscope/Vinery 食物分数与酒类、其它 mod 管道解封、方块菜处理。
- 发布前注意：开发测试配置（`feedIntervalTicks=100`、餐饮记录开关 true、独立日志开启）与正式默认不同，正式发布默认值已写回代码/注释，测试存档配置需还原。
