# HANDOFF — Create: Village Transit（给新会话的压缩上下文）

## 项目
- 仓库：`D:\DSH\workspace\Create-Transporting`；模组 `create_village_transit`；MC 1.21.1 / NeoForge 21.1.228 / Create 6.0.10。
- 版本线：v0.1.x 冻结；**v0.2.68 = 航空线 Beta 完成态（可发布）**；**v0.3.x = 餐饮系统（进行中）**。
- 构建：`JAVA_HOME=E:\JavaDevelopmentKit\temurin-21`；`gradlew build test --no-daemon`（需网络时加：`-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=7897 -Dhttps.protocols=TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2`，Clash）。
- 测试环境：服务端 `run\server`；隔离客户端 `client-smoke`（`gradlew -p client-smoke runClient`，自动连 127.0.0.1:25565）；生产客户端 `E:\Minecraft\.minecraft\versions\1.21.1-qsserver-PC`（299 mod，本模组 0.2.66）。验证后务必关掉客户端与服务端。

## 重要既定结论（v0.2.x，勿回退）
- 航空旅客由 `SeatBlockEntityRenderer`（座垫 BE 渲染）显示，**无实体**；`spawnSeatVillagers` 默认 false 仅清理旧实体；`villagersInPlotSpace` 配置键已删。
- 0.2.67→0.2.68 无网络/注册表/客户端类变更 → 旧客户端可连新服务端（仅服务端维护）。
- 经济默认：`premium 1.5`、`groundPremium 1.25`、`speedBonus 0.6`、`routeFatigueScale 0.4`、`hourlyCapPerStructure 20000`、`ownerShare 0.6`、`freeDistance 256`、`aircraftThreshold 30`、`requireNameplateOwner true`。无乘客在车 100% 归主人。
- 分体/合并靠每秒快照比对；时钟统一游戏 tick；静态状态表有 prune；暂停状态存 `VillageTransitData.pausedStructures`（NBT `PausedStructures`）。
- 反射全缓存于 `SableBridge`；子层级枚举统一走 `SubLevelIndex`（每 tick 缓存）。`LevelPlot.getLoadedChunks()→PlotChunkHolder.getChunk()→LevelChunk.getBlockEntities()` 可安全枚举结构方块实体。
- 文档：`ARCHIVE.md`（废案）、`AERONAUTICS-TESTING.md`、`CHANGELOG.md`。

## v0.3.x 餐饮系统（目标 goal-e3203d6e，已阻塞待续）
规格 `FOOD-SPEC.md`，进度 `v0.3-PROGRESS.md`。已确认口径：
- 食物范围：原版（含药水/炖菜/蜂蜜/牛奶/蛋糕）、FD 及附属、Kaleidoscope 系列、Vinery、createfood/中央厨房；黑名单 `artifacts:eternal_steak` 等不消耗物品（`#cvtransit:food_blacklist`）。
- 可放置食物口径 A：折算单人份（FD `FeastBlock.getServingItem`）。
- 食用：复现原版数值与效果 + 返还容器（玻璃瓶/碗/桶）；容器返还到载具容器，无位则掉落。
- 封装食物=数据组件（原物品+`cvtransit:packaged`+`MAX_STACK_SIZE=1`+`CUSTOM_NAME`“封装的xxx”+GUI 橙框）；提取（`ItemStackHandler#extractItem` 窄 mixin）或掉落/拆解（`Containers.dropItemStack`）时解封。
- 食物置物台 = `create:depot` 模型（运行时从 Create 贴图派生橙黄改色，不复制 Create 素材）；配方 `create:depot`+面包 无序；世界内同置物台，仅载具（列车 Contraption / Sable 结构）上可吃。
- 食物配发站 = 16 色 `postbox` 模型（同法改色）；对应色 postbox+面包；邮箱 GUI 去两按钮；**邮箱式目标选择绑定**（列车站点或对接连接器，参考 Create `PackagePortTargetSelectionHandler` + `PackagePortConfigurationPacket`）；受限不可堆叠存储；到站/对接配发：置物台 → 空闲保险库（封装）；物理结构保险库由配发站绑定连接器后塞入。
- 旅客进食：在途每 10 s（占位评分：营养 + 2×饱和 + 4×效果数）计入到站报酬；吃完从整列保险库补货解封。
- v0.3 双端必须更新；`DataVersion 1→2`（只增字段）。

已完成：P0 文档；P1（FoodProfile/FoodEffect/FoodRules/FoodRegistry/FoodEating + 41 单测）；P2 大部分（food_shelf 方块/BE/注册/模型/配方/战利/lang/BER 渲染/结构归属 `BY_STRUCTURE`/仅载具可吃/破坏掉落/玩家食用容器返还）。
剩余：P2（列车归属 `TrainManifest`、改色派生、扳手、容器返还接载具容器）；P3 全部；P4 全部；P5 发布。

## 续做顺序
1. P2 剩余 → 实机烟测（服务端+client-smoke，无人手动，用命令/RCON 验证，结束关进程）；
2. P3 配发站（含 mixin 解封、封装组件、GUI、目标选择）→ P4 进食/台账 → P5 `v0.3.0-beta`。