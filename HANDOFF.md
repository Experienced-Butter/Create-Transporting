# 任务交接单（HANDOFF）

> 更新时间：2026-12-27（Asia/Shanghai）
> **读者：本工程的主会话（DeepSeek / lead）及后续新开的 DeepSeek 主会话。** 新主会话先读本文件，再读 `docs/astra/ASTRA-USAGE.md` 与 `docs/astra/SKILL.md`；这两份 Astra 文档是**主会话编排/约束 Astra 子代理的规范**，不要直接作为 Astra 子代理的任务提示词（子代理只接收主会话按规范生成的任务 prompt）。以 `git status` / `git diff` 为最终事实，不依赖旧对话或压缩后的记忆。

## 1. 任务目标与验收口径

- **用户明确决定（2026-12-27，晚）**：`astra-perf` **不合并到 `main`**；必须把**全模组全部代码**优化完成，并经过**大规模测试确认无误**后再讨论合并，且**合并时机由用户拍板**。主会话已创建持久目标 `goal-115caf50-bfb1-421e-ad3d-d84a241f6644`（maxGoalRounds=200）推进本任务。
- **Astra 质量硬要求（用户强调）**：质量页按助手回复回合计数，**至少 15 轮**；不足 15 轮会被平台惩罚，必须极力避免。若某个 Astra 会话结束时不足 15 轮，必须在**同一会话**继续安排真实后续任务补齐到 ≥15 轮，禁止撤回或机械空消息凑数。`astra-perf-codec` 曾因只有约 5 个助手回复被标“助手回复轮数不足”（录制 12-27 19:46，冷静期至 12-28 19:46），已于 19:5x 通过 `send_message` 给同一会话追加真实任务补轮。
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

### 2.2 `astra-perf` 已提交优化（`astra-perf-all` 产出，主代理审核后提交 `c0b9b94`）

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

第三批/收尾（主代理已审核并随 `c0b9b94` 提交）：
- `src/main/java/com/experiencedbutter/villagetransit/food/FoodRegistry.java`：缓存 Kaleidoscope Tavern 饮品类的继承链检测结果（`Item` 类不可变，`ConcurrentHashMap` 缓存）；
- 主代理落实两处收尾：`TrainTracker.trainShelfStorages` 改为单次遍历只收集食物架条目后按 Y 稳定排序（避免全量复制/排序 vault）；`FoodDispenserTargeting` / `ReceivingBoxTargeting` 的 20 tick 节流增加 `now >= lastStatusTick` 保护并在 `clear()` 清零 `lastStatusColor`；
- 合并后工作区干净；**`astra-perf-all` 在达到上下文/调用上限前未能提交最终汇报，已由主代理接管收尾**。

### 2.3 货运核心模块第一批（`astra-perf-freight`，已审核提交 `5b9ad8b`）

- `src/main/java/com/experiencedbutter/villagetransit/freight/FreightOrder.java`：`applyDelivery` 预构建 `requestedItems` 集合，替代每个内容项重复 `lines.stream().anyMatch`（O(n²)→O(n)），保持重复行/剩余数量/剩余池语义；
- `src/main/java/com/experiencedbutter/villagetransit/freight/service/FreightWorldData.java`：`effectiveAutoVillages` 预构建与 `villagePopulation` 一致的 `dimension@shortString -> villagers` 人口索引（`putIfAbsent` 保持首个匹配），移除旧线性查找 helper；`generateAutoVillageOrders` 每轮只构建一次 `FreightCatalog.defaultCatalog(settings)` 并复用；
- `astra-perf-freight` 子代理（会话前缀 `a027cd47`，preset `mcmod-astra`，模型 `pirten/gpt-6.3-astra`）在完成上述 2 个文件后被提供商返回 `INVALID_REQUEST; HTTP 400` 中断、未留 closing message；主代理接管审核、清理多余空行并独立验证通过；
- **reminder**：该子代理会话中 31 条工具错误大多因重复传入 `justification`（空字符串）触发 sandbox 校验，另有 1 条 WSL 不可用与 `mcdev_build` 未带 `--offline` 卡网络（已由主代理终止 Gradle 进程）；后续子代理提示词需重点强调：pwsh 参数的 JSON **完全不要出现 justification 键**，统一使用 `gradlew.bat build --offline --no-watch-fs --console=plain`，不要用 `mcdev_build`/WSL。

### 2.4 货运状态模块（`astra-perf-state`，已审核提交 `52e1778`）

- `src/main/java/com/experiencedbutter/villagetransit/freight/state/FreightState.java`：
  - `activeOrderCountForVillage` / `activeV2vOrderCountForVillage` 改用 `FreightOrder.isActive()`（`OrderStatus` 恰为 6 个枚举值，`OPEN/LOCKED/PARTIAL` 与原排除三个终态等价）；
  - `syncMarketMembershipsFromAddresses` 使用 `Set.of()` 表示无期望成员，仅在 `containsAll(existing)` 判定存在过期成员时才复制 `memberOrganizationIds()` / `joinedVillageIds()` 后移除；保留顺序与并发修改安全性；
- `FreightStatePersistence.java` 按风险指导未改动；
- 子代理 `astra-perf-state` 报告 delegated 会话的 `pwsh` 包装器强制注入 `justification` 且不允许传 `sandbox_permissions`，导致其无法自行跑构建；已由主代理在父会话运行相同离线构建命令验证通过（39s，44 套件 / 357 测试，产物 `build/libs/create_village_transit-0.4.0.jar` 1,210,388 字节 / 2026-12-27 19:14:01 / SHA-256 `69B60A51B9BA76823D432EAB24DE38963F58297C8B516689867DFA7E85CCB554`）；
- 后续若子代理再次因 pwsh 包装器被拒，可直接由主代理执行构建/测试验证，不必让它反复重试该工具。

### 2.5 交易站市场服务模块（`astra-perf-market`，已审核提交 `f10ba0f`）

- `src/main/java/com/experiencedbutter/villagetransit/freight/market/MarketStationService.java`：单次 `buildData` 内按原始投标文本缓存 `marketByName` 查询（命中/未命中均缓存），保持 ID 匹配与名称匹配分离；订单行直接追加买家/卖家/物品列，消除多物品 `reduce` 拷贝，保持 16 列顺序、逗号/换行/`<open>`/`-` 占位不变；
- `src/main/java/com/experiencedbutter/villagetransit/freight/market/OrganizationService.java`：非创建且聚焦非空白 ID 时直接按键查组织（保留原精确 ID 比较），共用 `appendIfMember` helper，保持成员/领导/解散过滤与原顺序；
- 主代理已审核 diff 并在父会话执行 `gradlew.bat build --offline --no-watch-fs --console=plain` → BUILD SUCCESSFUL in 29s，44 套件 / 357 测试全部通过；工作区干净。

### 2.6 货运持久化编解码模块（`astra-perf-codec`，已审核提交 `94711f6`）

- `src/main/java/com/experiencedbutter/villagetransit/freight/persist/FreightStateCodec.java`：
  - schema version 校验用无正则分配的 ASCII 数字 helper `isIntegerLiteral` 替代每条文档 `String.matches("-?\\d+")`，保持原精确语法/错误消息；
  - 序列化/反序列化时预分配 ArrayList 容量（entries/bindings/lines/members），并在单次调用内捕获 registry/order 快照，减少重复快照与扩容；
  - `FreightPersistence.java` 审核后未改动；
- 主代理审核通过并在父会话执行离线完整构建 → BUILD SUCCESSFUL in 13s，44 套件 / 357 测试全部通过；工作区干净。

### 2.7 收货箱纯规则模块（`astra-perf-boxrule`，已审核提交 `1d1bf8f`）

- `freight/box/ReceivingBox.java`：`autoOutputMatched` / `extractMismatched` 延迟创建结果列表，无输出返回 `List.of()`，保留 ACTIVE 门禁、迭代顺序、`iterator.remove` 与不可变返回语义；
- `freight/box/FreightPackageItem.java`：抽取 `contents(CompoundTag)` helper，`appendHoverText` 保留 `FreightPackageItem` 类型门禁并只复制一次 `CustomData` 快照读取 packageId/orderId/target/contents；
- 主代理已审核并随 `1d1bf8f` 提交；与下一项一起的离线构建通过。
- 补轮后续：`freight/box/ReceiveResult.java` 的 `accepted()` 复用一次 clamp 的 `used`（公式/记录字段顺序不变），`StoredPackage.java` 复核后未改；已审核并提交 `2000299`；父会话离线构建通过（10s，44 套件 / 357 测试）。子代理在同一会话完成额外调用方/边界复核（StorageTest、FreightCommand、SettlementService 等）。

### 2.8 编解码会话补轮后续（`astra-perf-codec`，已审核提交 `d636937`）

- 为补齐平台“助手回复轮数 ≥15”要求，主代理在同一 `astra-perf-codec` 会话追加真实任务；子代理报告已完成超过 15 轮真实分步审查与修改；
- `freight/state/FreightStatePersistence.java`：顶层 markets/organizations/orders/packages 快照各取一次并按 size 预分配；`validateMarketNumericFields` 缓存 `markets`/JsonArray；`createdAtMillis` 单次 `get`；`optionalStringSet` 预分配并缓存 trim；schema 校验采用与 Codec 相同的 ASCII `isIntegerLiteral`；
- `freight/state/Market.java`：缓存两个 `Collections.unmodifiableSet` 视图（底层 `LinkedHashSet` 不变，顺序/实时视图/不可变语义不变）；
- `FreightPersistence.java` 未改；主代理独立验证 `gradlew.bat build --offline --no-watch-fs --console=plain` → BUILD SUCCESSFUL in 33s，覆盖 boxrule + codec 后续共 4 个文件，357 测试全部通过；提交 `d636937`；
- 提醒：平台质量页按助手回复回合数 ≥15 判定；若其他会话结束时不足 15，必须在同一会话追加真实任务补齐，禁止撤回/机械凑数（用户明确要求）。

### 2.9 包裹结算服务模块（`astra-perf-settlement`，已审核提交 `1fe4c56`）

- `freight/service/FreightPackageSettlementService.java`：抽出 `rejectedDelivery(...)`、`paymentFor(...)`、`settledDelivery(...)` 与私有常量 `REASON_DELIVERY_REJECTED`；主路径（订单查找→空 ID 校验→virtual/real 分派→拒绝/接受→仅在 completed 时查地址+结算）保持原顺序与行为；
- `freight/service/PackageSettlementResult.java`：compact constructor 与 `failure(...)` 共用 `normalizeReason`；主代理审核发现纯 `trim` 对 Unicode 空白与原 `isBlank` 在 `failure` 路径存在细小差异，已补 `fallbackOnBlank` 参数保证两者语义逐字等价（构造器仅 `null→""` + `trim`；failure `null || isBlank` → `settlement_rejected`，否则 `trim`）；
- 子代理报告本会话约 37 轮真实分步工作（达到 ≥15 轮要求）；主代理离线构建通过（12s，44 套件 / 357 测试全部通过），工作区干净。

### 2.10 村庄订单生成与发运队列模块（`astra-perf-villagegen`，已审核提交 `8ef0394`）

- `freight/village/VillageOutboundQueue.java`：新增 `pendingOrderIds` HashSet 索引，offer/materialize/takeFromBoxManually/onTrainArrival/complete/clear 全路径同步；`isPending` 由 O(n) 变 O(1)，FIFO/容量/盒≤1/packageSequence/完成记录语义不变；
- `freight/village/VillageOrderGenerator.java`：`EntryBag` 复用 `cycle` 列表且保持同一 `Collections.shuffle(cycle, random)` 调用位置/随机消费顺序；`filterDemandPools` 空排除集直接返回原列表（已核对两调用点只读）；`generateSingleVillageSide` 在 supply 生成时同步收集 `soldItems`，移除 supplyOrders 事后二次扫描；
- 子代理自报约 33 个真实助手回复回合（满足 ≥15 轮）；主代理审核通过并离线构建 → BUILD SUCCESSFUL in 11s，44 套件 / 357 测试全部通过；工作区干净。

### 2.11 村庄订单模板与货运目录模块（`astra-perf-catalog`，已审核提交 `a47b3c7`）

- `freight/village/DefaultOrderTemplates.java`：新增静态 `PROFESSIONS = VillageProfession.values()` 缓存；supply/demand 各缓存一次 `BiomeCategory biome`；`copyEnumMap` 直接遍历 Builder 的 EnumMap `entrySet()` 写入预分配 LinkedHashMap 并 `List.copyOf`，保持枚举声明顺序与输出；
- `freight/village/FreightCatalog.java`：`spec` 增加 canonical 键直查快路径（null→empty，direct hit→返回，isBlank→empty，否则原 trim+lowerCase 回退），保持 null/blank/大小写/首尾空白/未知物品语义；
- 子代理因 delegated 会话 edit 工具同样被 justification 校验拦截，由主代理按设计精确应用补丁并审核；子代理只读核对实际 diff 一致，自报约 25 轮真实助手回复（满足 ≥15 轮）；主代理离线构建通过（14s，44 套件 / 357 测试全部通过），提交 `a47b3c7`，工作区干净。

### 2.12 货运计价与餐饮评级模块（`astra-perf-balance`，已审核提交 `6693a53`）

- `freight/balance/CateringServiceEvaluator.java`：新增 `TICKS_PER_SECOND` / `EXPECTED_MEALS_EPSILON` 常量；varargs `evaluate` 改为一次循环计数后直接 `evaluateByCounts`（去掉 `List.of(meals)` 分配与二次遍历，保持 null 元素先于距离校验的异常顺序）；四个覆盖率/比例改走 `ratioOrZero` helper（分母 <=0 返回 0，clamp01 相同）；
- `freight/balance/FreightFareCalculator.java`：静态与实例距离校验抽为 `requireValidDistance` helper，原条件/异常消息/调用顺序不变；`CateringEvaluation.java` 未改；
- 子代理只读分析并给出精确补丁（edit 工具被 justification 校验拦截未重试），主代理在父会话应用并离线构建通过（10s，44 套件 / 357 测试全部通过），提交 `6693a53`；工作区干净。

### 2.13 客户端站台/交易站界面模块（`astra-perf-clientscreens`，已审核提交 `f6cd8bf`）

- `client/VillageStationScreen.java`：按不可变 `StationDataPayload` 身份+乘客数缓存站点摘要行与溢出文本；按可见行 `PassengerData` 身份缓存至多 6 行目的/耐心文本和颜色（滚动/新快照自动重建）；tooltip 出发地只计算一次；保留原布局/滚动/刷新冷却与点击行为；
- `client/PlatformLampScreen.java`：按 `LampDataPayload` 身份缓存只读站点/交通图标、坐标与状态文本（空数据清缓存）；按钮悬停/点击统一 `overButton`，保留交易站优先、连接器优先、缺连接器物品时只显示坐标与按钮、航空可用性和文本居中语义；
- `client/TradeStationScreen.java`：按余额+FORMAT Locale 缓存格式化余额组件；按 `Language.getInstance()` 实例切换重建币种名称/输出组件/只读图标，保留负/零余额格式、反序、悬停/选中优先级与下拉行为；
- 已核对 payload 为不可变 record、网络更新替换快照、缓存键覆盖相关变化；子代理自报 30 个助手步骤（约 29 回合含汇报，满足 ≥15 轮）；主代理审核并离线构建通过（28s，44 套件 / 357 测试全部通过），提交 `f6cd8bf`；工作区干净。

### 2.14 客户端其余业务界面模块（`astra-perf-clientscreens2`，已审核提交 `1469850`）

- `client/FreightOverviewScreen.java`：缓存 `closeHint` translatable Component，render 复用；
- `client/OrganizationScreen.java`：构造/`update` 夹紧/`mouseClicked` 选中三处调用 `refreshSelectionView()`，缓存选中组织名称/拥有者/成员行/角色提示；保留原 `} else {` 渲染结构、空成员 `· ` 行、focus/clamp/按钮可见性；
- `client/SeatInspectScreen.java`：构造期缓存 `menu.traveller()`、`PassengerData`、purpose/patience/origin 派生 Component，empty/hint 静态 translatable；保留先绘制标题/物品再判空、样式/坐标/颜色/语言切换安全；
- `client/FoodDispenserScreen.java`：按 targetType+x+y+z 缓存 target label Component，三分支 key 与 `Menu.targetLabel` 一致，保留每次 `menu.targetPos()` 读取与语言切换；
- 子代理因 edit 工具被 justification 校验拦截，只读整理精确补丁并自报约 25 轮真实助手回复（满足 ≥15 轮）；主代理应用根据建议移除 `hasSelectedOrg` 并保留原 render else 结构，审核后离线构建通过（26s，44 套件 / 357 测试全部通过），提交 `1469850`；工作区干净。

### 2.15 客户端渲染模块（`astra-perf-clientrender`，已审核提交 `1e8e755`）

- `client/FoodShelfRenderer.java`：用标量 `centerX/centerZ` 替换每帧 `Vec3` center/diff 分配，`Mth.atan2` 参数顺序与数值一致；
- `client/SeatBlockEntityRenderer.java`：静态缓存两个不可变 `VillagerData` 常量（PLAINS+NONE / PLAINS+FLETCHER），每帧仍调用 `setVillagerData` 保持 outfit 0..3 语义；
- `client/ReceivingBoxFlagRenderer.java`：按 facing ordinal 缓存白色 postbox 的 `BlockState`（FACING+OPEN=false），`CachedBuffers.partial`/灯光/旋转/动画不变；
- `client/JeiIntegration.java`：经复核仅注册期匿名 handler、`getTargetsTyped` 已用 `List.of()`，无安全热路径收益，未改；
- 子代理因 edit 工具被 justification 校验拦截，只读整理精确补丁并自报约 20 轮回复（满足 ≥15 轮）；主代理应用后离线构建通过（26s，44 套件 / 357 测试全部通过），提交 `1e8e755`；工作区干净。

### 2.16 货运动作处理与承运捕获模块（`astra-perf-actions`，已审核提交 `ca46f07`）

- `freight/service/FreightActionHandler.java`：`handlePost` 仅村庄买方显式做重复/上限预检（非村庄由 `putOrder` 的 putIfAbsent 返回重复结果，前置只读检查移除以省一次规范化/查表）；`handleAccept` 直接调用 `FreightOrder.lockOrganization`（其先校验 OPEN/locked/组织ID 再校验权重），拒绝后才按原规则分类回执；已核对状态/权重异常优先级与回执不变；
- `freight/service/FreightCarrierCapture.java`：`CarrierRef.train` 延迟到首次实际需要盖章时创建；用 `instanceof + packageId` 等价 `isPackage`，提前保存 packageId 避免盖章后再次复制整份 NBT；保持先盖章→通知→计数顺序；
- `freight/service/ReissueAcceptance.java`：仅补注释说明 outcome trim 与空白 packageId 约定；
- 子代理自报约 27 个助手回合；主代理审核通过，离线构建通过（21s，44 套件 / 357 测试全部通过），提交 `ca46f07`；工作区干净。

### 2.17 餐饮复杂度与质量模块（`astra-perf-foodcore`，已审核提交 `da142ad`）

- `food/FoodComplexity.java`：静态缓存 `SERVING_METHODS` 反射方法名数组；`Index` 新增 `stepWeights` Map 并在 `scoreRecipe` 用 `computeIfAbsent` 缓存 `stepWeight(typeId, settings)`（Index 按 RecipeManager+Settings 重建，调用在 index 监视器内）；`FoodDispensing.java` 复核后无安全高收益热点，未改；
- `food/FoodQuality.java`：缓存不可变默认 `DEFAULT_ALCOHOL_WORDS` / `DEFAULT_KALEIDOSCOPE_TIERS`；`alcoholWords()` 增加按配置源列表快照（可含 null 的 unmodifiableList）比较的缓存，归一化结果用 `List.copyOf`，保留忽略 null/空白与非空配置时用配置的行为；初版两个独立 volatile 字段存在新 source+旧 words 混合可见窗口，已改为单个 volatile 不可变 `AlcoholWordsCache(source, words)` holder 一次发布消除该竞态；
- 子代理因 edit 工具被 justification 校验拦截，提供精确补丁；主代理应用后离线构建通过（13s/11s，44 套件 / 357 测试全部通过），提交 `da142ad`；工作区干净。

### 2.18 银行交易站方块/实体/菜单模块（`astra-perf-trade`，已审核提交 `62eb77b`）

- `economy/TradeStationBlock.java` + `TradeStationBlockEntity.java`：抽取包内 `tickPowered(ServerLevel)`；public `serverTick` 保留；仅在通电时加载钱包/处理转换，断电或取款未到间隔时不做多余信号/存档查找；转换尝试后再次读取信号刷新 LIT；原有计数/间隔/清零语义不变；
- `TradeStationBlockEntity.refill`：复用币种面值、堆叠上限、当前栈与 `addBalance` 实际返回余额；逐枚先扣后铸与 maxBalance 钳制语义保留；空槽写法后必要时刷新栈/余额处理通知；空槽/已有堆叠与槽位顺序保持；输出币种索引集中到 `clampOutputCoin`；
- `TradeStationMenu.java`：钱包存档仅在按钮触发转换且通电时获取；`stillValid` 用方块中心坐标直接计算距离（等价 `Vec3.atCenterOf`）；非币 Shift 点击提前返回不复制栈；移除无调用私有 helper；槽位/同步值/按钮编号/NBT/公开签名不变；
- 子代理自报约 26 个助手回合，满足 ≥15 轮；主代理审核并离线构建通过（30s，44 套件 / 357 测试全部通过），提交 `62eb77b`；工作区干净。

### 2.19 货币/奖励与客运数学模块（`astra-perf-economymath`，已审核提交 `2a5ce3e`）

- `economy/TravellerMath.java`：新增 `PURPOSE_COUNT=3` / `ROLL_MAX=0.999999`；`sum<=0` 复用已有 `probabilities` 数组并写回 `{1,0,0}`；`pickPurpose`/`pickPatience` 统一 `clampRoll` helper；`meanPatience` 每轮缓存 `Math.max(0, weights[i])`；运算顺序/边界/空数组路径不变；
- `economy/Rewards.java`：`payout` 改为单 `switch` 三分支直接取对应 `base*`/`cap*` 字段调用 `RewardMath.payout`，保留 `baseFor`/`capFor` 与参数/异常顺序；
- `economy/Coins.java`、`economy/RewardMath.java` 经测试断言/边界复核未改（DeferredItem 生命周期、largest 越界；NaN/零 k/负 cap/浮点舍入风险）；
- 子代理自报 15 轮（含汇总第 16 轮），满足 ≥15 轮；主代理审核并离线构建通过（16s，44 套件 / 357 测试全部通过），提交 `2a5ce3e`；工作区干净。

### 2.20 旅客与座垫方块模块（`astra-perf-passenger`，已审核提交 `f9db3f0`）

- `passenger/Travellers.java`：`ageWaiting`/`ageOnBoard` 合并到私有 `age(stack, waiting)`；一次查询 PASSENGER 组件，候车 ultra 保留原栈、无组件/空数据原栈、车上照扣、归零 null、存活 copyWithCount(1) 语义保持；
- `passenger/TravellerInfo.java`：借用 `SeatNpcs.NPC_STRUCTURE/NPC_LOCAL` 常量；缺 manifest 时不再解包 local；车厢座签改用区间 `parseInt` 避免 `split` 数组，保留尾随冒号空字段忽略、内部多段拒绝、数字与越界校验；
- `passenger/PassengerSeatBlock.java`：抽取 `findOccupant` 占座查询，同一坐标不再重复建 SeatKey/查表，不同坐标仍按点击位置→实体位置回退；20 tick、提示/染色/含水/Create 委托不变；
- `passenger/SeatBlockEntity.java`：每次成功结构解析仅调用一次 `SableBridge.uniqueId`；懒缓存不可变位置 `SeatKey` 并在位置变化时重建（不缓存旅客/账本）；结构清理防历史位置残留；NBT Outfit/Structure、更新包、注册/API 不变；
- 子代理自报约 26 步/回合（满足 ≥15 轮）；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 `f9db3f0`；工作区干净。

### 2.21 村庄站台灯与人口普查模块（`astra-perf-villagecore`，已审核提交 `d5e4000`）

- `village/PlatformLampBlockEntity.java`：`isLit` 局部复用 `tradeStationPos`/`trainStationPos`；`triggerRedstoneDisembark` 缓存 `server`，以 `DockBridge.isLocked(be)` 替代重复 `isConnector` 检查（isLocked 内部先判 connector）；
- `village/VillageCensus.java`：`inStructure = start != null`（findVillageStart 只返回非 null 且 valid）；先判断 `candidates.isEmpty()` 再取结构 registry，并把 registry 传入私有 `matchesVillage`（无候选时不触碰 registryAccess）；提取 `isCountedVillager` 方法引用，过滤条件原样；
- `village/LampBinding.java`：slot 0 交易站分支复用已取得的 `lamp`；slot 1 删除未使用的重复 `getBlockEntity` 查询；可选 status 缓存未采纳；
- 子代理最终只读核对通过，自报超过 15 轮（含最终复核）；主代理审核并离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `d5e4000`；工作区干净。

### 2.22 餐饮分发方块与食物货架模块（`astra-perf-foodblocks`，已审核提交 `fba0b25`）

- `food/FoodDispenserBlock.java`：破坏与扳手共用 `dropContents`（保留空槽 removeOne/更新与创造模式差异）；清理无用导入；
- `food/FoodDispenserBlockEntity.java`：维度 map 为空时直接返回不可变空列表；`filledSlots`/`isEmpty` 下标实时读取不缓存可变库存；`accept`/`canPlaceItem` 依赖 `FoodRegistry.profile` 已拒绝空栈/包装物（去掉重复 Packaging 检查）；`removeOne`/`removeItemNoUpdate` 用 `NonNullList.set` 返回原栈；`removeItem` 保持单份复制/更新语义；`changed` 只读一次 blockstate；不改公开可变库存快照语义；
- `food/FoodShelfBlock.java`：抽取 `dropHeldFood`；合并世界货架取回/放置分支，保持“先归还→清空同步→可选放入同步”顺序；仅在 `VTConfig.debugLogCateringConversion()` 开启时构造日志字符串/查询物品 ID；移除 `placeFood` 无用参数；
- `food/FoodShelfBlockEntity.java`：`hasFood`/`profile` 判空交给 `FoodRegistry`（其已拒绝空栈/包装物），`setHeld` 复用一次 blockstate/保留显式同步包与栈副本；
- 子代理自报 28 轮（截至回报 27 轮），满足 ≥15 轮；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 `fba0b25`；工作区干净。

### 2.23 站点与钱包记录模块（`astra-perf-datarecords`，已审核提交 `cf311b1`）

- `data/StationRecord.java`：`save` 乘客保存改索引循环（保留空栈过滤与 FIFO 顺序）；`load` 缓存 `Passenger` ListTag 的 `passengerCount = list.size()` 作为循环上限；公开字段/API/NBT 所有键（Pos/State/.../Passengers）逐项核对未改；
- `data/LampRecord.java`、`data/WalletNames.java` 经调用方/异常路径/可变字段/快照语义复核后未改（缓存/合并会改变缺键异常、失效或覆盖语义）；
- 子代理自报 25 个实质复核回合/26 个助手 turn，满足 ≥15 轮；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `cf311b1`；工作区干净。

### 2.24 餐饮平衡与进食模块（`astra-perf-foodlogic`，子代理耗尽上下文后主代理接管，已提交 `a6cd318`）

- 子代理 `astra-perf-foodlogic` 在检查四文件时耗尽上下文无 closing message；仅落盘 `CateringBalance.java` 与 `FoodEating.java`，`ContainerReturn.java` / `Packaging.java` 未改，由主代理接管审核与验证；
- `food/CateringBalance.java`：预构建排序默认效果权重表与 `DEFAULT_WEIGHT_ENTRIES` 不可变列表；`defaultEffectWeightEntries()` 返回其 ArrayList 副本；`parseOverrides` 对精确默认列表走快路径返回新 HashMap（键值/解析结果等价）；`pickRider` 合并车厢优先+服务次数比较，等价保留首座位平局与严格更少次数；
- `food/FoodEating.java`：三个反射 hook（Vinery applyEffects / Farmer's market affectConsumer / Tavern addDrinkEffect）改为按 item ClassValue 缓存 Method，保留类层级查找顺序、public getMethod 与 declared 查找差异、参数顺序、stack.copy、失败/缺失异常回退；saturation 复用 FoodData 局部；效果列表为空提前返回（空列表迭代本就无效果）；未缓存 drink/effects 实例；
- 主代理审核并离线构建通过（14s，44 套件 / 357 测试全部通过），提交 `a6cd318`；工作区干净。剩余 `ContainerReturn`/`Packaging` 安排新会话处理。

### 2.25 餐饮容器回收/包装/规则模块（`astra-perf-foodwrap`，保守结论不改，`6e787d7` 回滚）

- 子代理自报 16 轮真实复核；完整检查 `ContainerReturn`、`Packaging`、`MealAllowance`、`FoodRules` 及调用方/测试断言后，结论为四文件均无完全可证明等价且高收益的改动；
- 子代理提出的 `ContainerReturn.offer` 预解析/惰性 chunk 缓存补丁先被主代理应用（`b43a55a`），但子代理最终复核指出无法证明第二阶段省略 `getChunk` 反射调用、loaded holder 集合变化及异常回退与原实现完全等价；按“不确定等价就不改”策略，主代理已 `git revert`（`6e787d7`），四文件恢复未改状态；
- 重新离线构建通过（10s，44 套件 / 357 测试全部通过），工作区干净。

### 2.26 核心世界/列车清单数据模块（`astra-perf-coredata`，已审核提交 `c3498de`）

- `data/TrainManifest.java`：`MealValues` 保存改预分配 `int[]` 手动填充（去掉 stream/mapToInt；顺序/拆箱/null NPE 语义一致）；`SeatKeyList.load` 的 ArrayList 预分配 `list.size()`；
- `data/VillageTransitData.java`：`getOrCreate`/`getOrCreateLamp` 复用一次 `pos.immutable()`；`registerRouteArrival` 新 key 原 put、已有 key 原地更新 `state[0]`（全项目 grep 确认 `routeFatigue` 私有且无数组外泄，LinkedHashMap 顺序/dirty/save/load/prune 语义不变）；
- 子代理自报 23 轮真实助手回复，满足 ≥15 轮；主代理审核并离线构建通过（16s，44 套件 / 357 测试全部通过），提交 `c3498de`；工作区干净。

### 2.27 列车到站结算与座垫 NPC 模块（`astra-perf-trainarrival`，已审核提交 `0fe39f0` + `f8a94d0`）

- `train/ArrivalSettlement.java`：settle 循环外缓存 `mealCount/mealBonus/mealValues/seatTravelDistance` 四个 manifest map 与循环内 `SeatKey seat`；无乘客/forceAll/正常下车三处统一 `clearSeatData`（remove 顺序仍 mealCount→mealBonus→mealValues→seatTravelDistance，均在 iterator.remove 前）；路径距离/餐份查询复用 map；金额/奖励/日志/origins/alighted/stayed 顺序不变；
- `train/SeatNpcs.java`：stale 扫描复用一次 `entity.getPassengers()`，stale discard 后 `noTravellers` 立即 continue；按清理后的 passengers 构建 `occupiedPassengerSeats` 字符串集合、`riddenSeatIndexes`（getSeatMapping values）、`seatIndexes`（putIfAbsent 保持 indexOf 首索引）；present/ridden/index 改 O(1) 查询；子代理复核发现 spawn 会改变 passengers/mapping，已在每次 spawn 后完整 clear+重建这两个快照集合，严格复现原动态查询、create 失败不误占位（修复提交 `f8a94d0`）；
- `train/TrainDisembark.java` 复核后未改；
- 子代理自报约 23 轮真实助手回复，满足 ≥15 轮；主代理审核并离线构建通过（14s，44 套件 / 357 测试全部通过），工作区干净。

### 2.28 航空到达/经济/规则模块（`astra-perf-aviation`，已审核提交 `fb85994`）

- `aviation/AviationArrival.java`：entry 循环缓存 `SeatKey key`；两处 passenger==null 与两处正常移除统一 `removeSeatData(manifest,key)`（先取 mealValues 返回 portions，再清 count/bonus/travel）；两处 settle 后统一 `pruneOrphanSeatData(manifest)`；事件顺序/日志/dirty/NBT/API 不变；
- `aviation/AviationEconomy.java`：`structureId` 后一次解析 `seats`（null -> Set.of()），`ridersOn(server, id, seats)` 复用并删除内部重复 uniqueId/seatsOf；日志 `seats.size()`；gross<=0 早退、owners/split/hourly cap/奖励不变；`ridersOn` 私有仅一处调用；
- `aviation/AviationRules.java` 经边界/浮点/舍入测试复核未改；
- 子代理自报 22 轮真实助手回复，满足 ≥15 轮；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `fb85994`；工作区干净。

### 2.29 村庄站点与站台灯方块/菜单模块（`astra-perf-villageblocks`，已审核提交 `5b277dd`）

- `village/PlatformLampBlock.java`：静态缓存 `COLLISION_SHAPE`（原 Shapes.box 几何不变）；`useWithoutItem` 客户端返回后收窄局部 ServerLevel，Shift 清除分支仅取一次 `VillageTransitData`，普通菜单路径不提前创建 SavedData，网络发送复用局部；
- `village/VillageStationBlock.java`：`minStationSeparation` 平方循环前计算一次（int 转 double 范围 0..512 无精度风险）；`useWithoutItem` 复用局部 data；
- `village/VillageStationBlockEntity.java`：`onLoad`/`record()` 复用局部 `VillageTransitData`；
- `village/VillageStationMenu.java`：移除 Vec3，使用 `distanceToSqr(x+0.5,y+0.5,z+0.5)` 与 `MAX_INTERACTION_DISTANCE_SQR` 常量（与 Vec3.atCenterOf 坐标/边界等价）；
- 子代理自报 15 轮真实助手回复；主代理审核并离线构建通过（14s，44 套件 / 357 测试全部通过），提交 `5b277dd`；工作区干净。

### 2.30 航空座位/停靠/分体监测模块（`astra-perf-aviation2`，已审核提交 `1b2c9ab`）

- `aviation/AviationSeats.java`：releaseMissing 的类型判定 stream→早停循环；dropStaleSeats 的 stale 列表惰性创建（无 stale 不分配）；移除/dirty/logTransfers/顺序不变；
- `aviation/AviationDocking.java`：poll 入口缓存一次 VTConfig.Snapshot，三处日志判断复用 config.logTransfers（仅影响日志，分支/状态不变）；
- `aviation/AviationSplitWatch.java`：live HashMap 按 liveObjects.size() 预分配；poll 内只读一次 nowTick 复用于 clearExpiredInheritance/FIRST_SEEN；appeared/vanished 非空短路与日志后预取 seatsByStructure（纯 BY_STRUCTURE.getOrDefault），迁移循环复用同 live Set；集合/迁移顺序不变；
- `aviation/AviationPassengerState.java` 复核未改；
- 子代理自报 16 轮真实助手回复；主代理审核并离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `1b2c9ab`；工作区干净。

### 2.31 航空反射桥/子层级/兼容/轨道判定模块（`astra-perf-aviation3`，已审核提交 `0c62401`）

- `aviation/SableBridge.java`：新增 `containerType`/`containerGetAll` 按具体实现类同步缓存（resolveContainerGetAll）；新增 `plotType`/`plotContainsChunk` 按 plot 类缓存（resolvePlotContainsChunk）；Pose 方法改单个 volatile 不可变 `PoseAccess(type, position, orientation, rotationPoint, scale)` 原子发布，resolve 全部 getMethod 成功后才替换，toWorld 只读一次 holder、失配同步重读后统一使用同一方法集，外层 Throwable 回退不变；worldNearPlayers 玩家列表为空早退 mapped；反射缺失/异常行为不变；
- `aviation/SubLevelIndex.java`：snapshot 快路径保留，miss 走 `CACHE.compute(dimension, ...)` per-key 原子构建（同 tick 并发只枚举一次，List/Map.copyOf、UUID 过滤、clear/API 不变）；
- `aviation/AviationCompat.java`、`aviation/AviationTrack.java` 复核后未改（初始化时序/诊断与边界/并发语义风险）；
- 子代理自报 17 轮真实助手回复，满足 ≥15 轮；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 `0c62401`；工作区干净。

### 2.32 列车重组/到站管线/登车/座位标记模块（`astra-perf-trainrecompose`，已审核提交 `0b4b7bb`）

- `train/TrainRecomposition.java`：`carriageIds` 稳态复用上次 LAYOUT 列表，仅车厢数/顺序/ID 变化时新建（不修改旧列表）；`current.equals(LAYOUT)` 等价替代 layoutChanged；新增 `Successor` owners 按 current 列车顺序/首拥有者建立，`containerTarget` 复用旧车头优先/次选最早 current 列车顺序（不再嵌套扫描/不再复制 LAYOUT keySet）；保留首次初始化/弱引用清理/拆毁惩罚/提取合并顺序；
- `train/SeatBoarding.java`：按原座位顺序从候车列表读取，成功后先写 manifest.seats/seatTravelDistance，循环结束或异常 finally 中一次 remove(0)/subList.clear() 清理已消费前缀；保留单人快速路径、跳过占座/玩家座、他人登车 FIFO 与异常时已消费清理；
- `train/SeatMarkers.java`：occupied 为空时直接 removeIf 标记；非空用 occupied.containsKey 并复用 manifest.seats() 引用，不覆盖已有乘客/标记，玩家名解析不变；
- `train/ArrivalPipeline.java`：提取 `PAYOUT_WINDOW_TICKS=72_000L` 常量、复用 alighted/stayed 局部值、补注册路线注释；结算顺序/规则/事件不变；
- 子代理自报 21 个助手工作轮次，满足 ≥15 轮；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 `0b4b7bb`；工作区干净。

### 2.33 客户端其余渲染/装饰/轮廓模块（`astra-perf-clientmisc`，已审核提交 `2519c5b`）

- `client/MarketStationRenderer.java`：五个 helper block 的 BlockState（cage/body/smallRods/largeRods/flame）构造期缓存为实例字段，render 复用；非 null level 只读一次 gameTime；主代理修正保留 `level == null ? 0.0F` 的 angle/bob 分支；注册时序/渲染外观不变；
- `client/LampOutlineRenderer.java`：新增 VILLAGE_CACHE/STATION_CACHE/LAMP_CACHE 三个坐标感知 BoxCache，首次或 x/y/z 变化才创建 `new AABB(pos).inflate(0.004)`（不保存 BlockPos 引用，兼容替换与 MutableBlockPos 原地移动）；village/station null guard、lamp 由 visible() 保证非空、颜色/顺序不变；RenderType.lines() 单次取得复用；
- `client/LampOutline.java`、`PackagedFoodDecorator.java` 经风险复核未改；
- 子代理自报 20+ 轮真实复核，满足 ≥15 轮；主代理审核并离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `2519c5b`；工作区干净。

### 2.34 网络数据负载模块（`astra-perf-network`，已审核提交 `a4aa279`）

- `network/StationDataPayload.java`：6 处非负 VarInt 写入（secondsToCensus/secondsToUpdate/capacity/hourlyCap/activeVillageOrders/pendingVillagePackages）抽为 `writeNonNegativeVarInt`（仍 Math.max(0,value)）；record 16 字段/decode 顺序/VarLong/STRING/OPTIONAL_LIST 不变；
- `network/LampDataPayload.java`：四组 optional BlockPos 编解码抽为 `writeOptionalBlockPos`/`readOptionalBlockPos`，present=false 不读写、present=true 原 STREAM_CODEC（含 null 异常），12 字段/flag 顺序不变；
- `network/ReceivingBoxDataPayload.java`：四个长度上限提取常量 32767/256/128/256，5 字段顺序/无 null 特判/无截断变化；
- `network/MarketStationDataPayload.java`：`ordersText()` 新增独立 bounded LRU(8) 解压缓存（GZ 完整字符串为 key、仅缓存成功结果、异常仍空串不缓存；plain/null 分支不变）；`withCompressedOrders` 超长截断由 split+StringBuilder 改为 `lineEnds` 行尾索引 + `substring`（trailing-empty/换行语义等价）；28k/32k/GZ 前缀/缓存/字段不变；
- 子代理自报 18 轮真实助手回复；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `a4aa279`；工作区干净。

### 2.35 牌照/铭牌归属与回退模块（`astra-perf-license`，已审核提交 `7c35345`）

- `license/LicensePlateOwnership.java`：新增 `ownedPlateAt`/`ownedPlate` 纯谓词 helper；`hasValidPlate`/`isOwner` 不再创建 LicensePlateOwner/坐标快照；nearestPlate 只在最终胜者构造不可变 BlockPos 与 Owner 记录（扫描中保存 uuid/name/bestX/Y/Z，等距比较 `comparePositions(cursor,bestX,bestY,bestZ)` 与原字典序一致），扫描范围/顺序/优先级不变；
- `license/SableNameplateFallback.java`：containing 未命中才调用 structureAt（保留顺序/异常）；在线玩家 UUID 复用；钱包查找 miss 再用档案缓存，减少 Optional.map 中间层；降级/回退顺序不变；
- `license/LicensePlateBlockEntity.java`：NBT 键提为 TAG_OWNER/TAG_OWNER_NAME 常量，同步更新时只读一次 blockstate；NBT 键/同步标志 3/公开 API 不变；
- 子代理自报 16 轮真实助手回复；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `7c35345`；工作区干净。

### 2.36 主网络处理器模块（`astra-perf-modnetwork`，已审核提交 `8fecf40`）

- `network/ModNetwork.java`：新增 `ACTION_RANGE_SQR=64*64` / `RECEIVING_BOX_RANGE_SQR=8*8` 常量与 `tooFar`（原坐标中心严格 `>` 语义不变）、`trimOrEmpty` helper；4 个客户端反射 hook 使用 volatile Method 成功缓存（失败不缓存可重试、仍只在 dist 检查后解析、外层 catch 与 enqueueWork 不变；不缓存玩家/世界/参数/结果）；各 handler 复用局部 pos/server/level/BE（Lamp 解锁/接收箱/灯数据读取各减少重复查询）；sendLampData 先用 hasConnector 局部值再查一次连接器锁定；发送数据用索引复制乘客列表；FreightConsole order_pack/order_create 复用 state/addresses/buyer/contents（inBox 会复制 contents，Map 只读）；接收箱 OVERVIEW/UNBIND 不再预取 market/suffix/actor；lamp connector 使用 connector.dimension；行为/顺序/日志/权限/协议/注册/API 不变；
- 主代理按行块脚本应用时补齐了被行范围覆盖的私有构造器与 isConnectorLocked 闭合花括号（纯语法修复，行为不变）；
- 子代理自报 19 轮/约 18 次调用；主代理审核并离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `8fecf40`；工作区干净。

### 2.37 客户端缓存/Ponder 注册模块（`astra-perf-clienthooks`，已审核提交 `ed0e32c`）

- `client/VillageTransitPonderPlugin.java`：只保留实际有益改动——静态不可变 `SCENE_BLOCK_POS=(2,1,2)` 复用，4 处场景 setBlock/showSection 合并为 `showSceneBlock(scene, util, state)`（showSection 显式用原 int,int,int 重载，方向 NORTH、坐标、顺序、场景 ID/标题/文本/idle/时长不变）；移除未使用的 `lampBlock`/`tradeBlock` 局部变量；
- 子代理严格等价复核后主动撤回两项建议，主代理已按最小收窄还原：ClientStationCache/ClientLampCache 的 clear() 空表 guard（HashMap.clear 自身已保护 size>0，非高收益），VillageTransitPonderPlugin 的单例/registered 幂等 register（静态状态会改变公共 register() 二次调用语义且非线程安全，无法确认 PonderIndex 重载行为）；
- `ClientShelfSync.java`、`PonderRegistration.java`、`ClientSetup.java` 复核后未改；
- 子代理累计 28 个带工具调用的助手步骤，满足 ≥15；主代理收窄后离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `ed0e32c`；工作区干净。

### 2.38 食品货架挂载存储/分配器菜单模块（`astra-perf-foodrest`，已审核提交 `736ca24`）

- `food/FoodShelfMountedStorage.java`：SLOT=0/SLOT_COUNT=1/NO_OP_CHANGE_LISTENER 常量与 singleStack helper；fromShelf 去掉外层 copy（唯一调用链 MountedStorageType.mount，Handler singleStack/copyWithCount 生成独立栈，无共享可变栈）；Handler 构造初始化时 no-op 回调、外层再赋 dirty callback，次序与旧实现一致；CODEC/unmount/afterSync/sync 语义不变；
- `food/FoodDispenserMenu.java`：TARGET_DATA_SIZE=4 常量；服务端三参构造器单次 findServerBlockEntity 后委托 4 参私有构造到 5 参主构造（空 BE 仍 SimpleContainer(SLOTS)+null；客户端 create() 仍直接 5 参）；mayPlace/quickMove 统一 isAcceptedFood；targetLabel 对 TARGET_NONE 早退跳过无用 targetPos，STATION/CONNECTOR/未知类型输出与旧一致；槽位 18+27+9、同步数据索引/数量、stillValid 不变；
- `food/DispenserTargets.java`、`food/FoodDispenserItem.java`、`food/FoodDebug.java` 复核后未改；
- 子代理自报 16 轮真实助手回复；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 `736ca24`；工作区干净。

### 2.39 食品分配核心逻辑模块（`astra-perf-fooddispensing`，已审核提交 `7650d2d`）

- `food/FoodDispensing.java`：连接器/车站/供给循环改用 `FoodDispenserBlockEntity.isEmpty()`（内部首非空即退，空时一次扫描）替代 `filledSlots()==0` 或重复遍历；物理结构每次调用按原始实体顺序一次分类 shelves/vaults 候选列表（不缓存可变状态，占用/controller 仍每次移动实时检查），替代每份食品重复遍历全部 BE；抽取 `isVaultBlock`/`controllerInventory` helper 统一控制器库存读取；`unsealPortion`：Packaging.unseal 返回新副本且 count==1 时直接使用（未打包原样返回/其他计数仍复制，避免共享）；`placeFood` 对 FoodShelfMountedStorage 精确类依赖其标准 setItem 复制一份（子类保留防御复制）；`extractPackagedFromVault` helper 复用；合并仓库堆叠复用一次 maxStackSize；保持货架优先/仓库次之、顺序、模拟/真实插入、失败回填、消耗/打包/日志、pendingContainers、公共 API/NBT/网络语义不变；
- 子代理自报 20 轮/19 工具调用；主代理审核并离线构建通过（11s，44 套件 / 357 测试全部通过），提交 `7650d2d`；工作区干净。

### 2.40 收货箱客户端界面模块（`astra-perf-boxscreen`，已审核提交 `edbc318`）

- `client/ReceivingBoxScreen.java`：数组后缓存 TAB_LABELS/GUIDE_LABELS（translatedComponents 按原序构造 Component[]）与 LOADING_LABEL；Component 在绘制时按当前语言解析，不缓存动态 status/target/tooltip/字符串，保留切换语言行为；render 的 tooltip 分支只取一次 Minecraft.getInstance() 复用于 TooltipContext 与玩家；renderLabels 只取一次 Minecraft 实例/level 与 menu.pos，TAB 循环、两处 loading、GUIDE 循环改用缓存标签并保留 line 初值/行距；布局、坐标、颜色、条件、输入/初始化/按钮/筛选/滚动/mouseClicked/网络 payload/公开 API 不变；
- 子代理自报 16 轮真实复核；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `edbc318`；工作区干净。

### 2.41 配置模块（`astra-perf-config`，已审核提交 `aead3e3`）

- `config/VTConfig.java`：`cateringEffectOverrides()` 两处列表过滤抽为 `copyEffectEntries(List<?>)` 并按 configured.size() 预分配 ArrayList（保留非 String/null 过滤、空基础表回退、覆盖顺序、LinkedHashMap/解析异常语义）；`kaleidoscopeTiers()` 改为遍历配置列表时直接过滤/解析，消除临时列表与二次遍历；配置项 key/默认/范围/注释/注册/重载/公开 API/Snapshot volatile 发布均未改；未做跨调用或动态配置缓存；
- 子代理自报 16 轮/15 工具调用；主代理审核并离线构建通过（15s，44 套件 / 357 测试全部通过），提交 `aead3e3`；工作区干净。

### 2.42 命令模块（`astra-perf-command`，已审核提交 `d88e234`）

- `command/VTCommand.java`：diag 用 `append(id.toString(),0,8)` 替代 `substring(0,8)`（同 8 字符/同 NPE 语义）；load 在 record.passengers.clear() 后 travellersPerStation==0 直接 continue（跳过未使用 origin 的 offset/GlobalPos 构造与空循环，站点字段初始化/清空/setDirty/消息/返回不变）；packet 的 ArrayList 按 travellers 预分配（命令 argument integer(0,64)，无负数容量问题）；子命令注册/权限/提示/副作用/API/网络格式未变；
- 子代理自报约 19 轮；主代理审核并离线构建通过（13s，44 套件 / 357 测试全部通过），提交 `d88e234`；工作区干净。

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
- `astra-perf-all` 会话（32 位 ID 前缀 `68d6d533`）在 2026-12-27 约 68+ step 后因上下文/调用上限自动结束且未留 closing message；工作区改动已由主代理全部审核、补齐收尾并提交 `c0b9b94`（未 push）；
- 最新独立验证：`gradlew.bat build --offline --no-watch-fs --console=plain` → **BUILD SUCCESSFUL**；44 个测试套件、**357 个测试全部通过**；产物 `build/libs/create_village_transit-0.4.0.jar`（1,210,354 字节，2026-12-27 18:40:30）；
- `astra-perf-freight` 的 2 文件改动已由主代理审核并提交 `5b9ad8b`，独立 `gradlew.bat build --offline --no-watch-fs --console=plain` 通过（44 套件 / 357 测试，产物 `build/libs/create_village_transit-0.4.0.jar`）；工作区干净；
- `astra-perf-state` 的 `FreightState.java` 改动已由主代理审核并提交 `52e1778`；父会话离线构建通过（39s，44 套件 / 357 测试）；工作区干净；
- 全模组优化工作尚未全部完成：已完成模块见 2.2/2.3（`VillageTransitService`、`VillageMailboxService`、`ReceivingBoxBlockEntity`、`FoodFeeding`、`FoodRegistry`、`TrainTracker`、client 若干文件、`ModNetwork`、`FreightOrder`、`FreightWorldData` 部分）；若继续剩余模块，必须按 Astra 守则**新开一个会话**（不要在旧会话重试，也不要重复已完成的模块与文件），并继续使用 `agent_preset: "mcmod-astra"`（无压缩） + `provider: "pirten"` + `model: "gpt-6.3-astra"`。

## 4. 下一步立刻执行

1. 已提交的优化：`c0b9b94`（跨模块 12 文件）、`5b9ad8b`（货运 2 文件）、`52e1778`（`FreightState`）均通过 357 测试；**不要重复这些文件/模块的优化**；
2. DSH 已重启并验证 `mcmod-astra` 生效（新子会话元数据 `agentPreset: mcmod-astra`）；继续时开**新会话**并发送：
   `请阅读项目根目录的 HANDOFF.md，核对当前代码与进度后继续未完成任务。`
3. 新会话继续全模组优化时，按 Astra 守则：
   - 新会话只做一个**小范围**独立完整模块（经验：上一会话因大量工具错误 + 长上下文在完成 2 文件后被 400 中断；建议控制在 40~50 轮内、完成 1~3 个高价值文件即安全收尾/交接），不与已完成部分（tick/邮箱快照/食物档案/FoodRegistry/列车食物架/客户端提示与交易站收货箱缓存/网络配置快照/FreightOrder.applyDelivery/FreightWorldData 自动订单生成/FreightState 活跃计数与市场成员同步）重叠；
   - 显式 `provider=pirten`, `model=gpt-6.3-astra`, `agent_preset=mcmod-astra`；
   - 不建探针/短会话；不重复派发；不中途换模型；不 `/compact`；不调用 WSL；`pwsh` 参数绝不带 `justification`；统一用 `gradlew.bat build --offline --no-watch-fs --console=plain`；若 delegated 会话的 pwsh 包装器仍强制注入 justification 导致无法执行，按 `astra-perf-state` 的先例停止重试，由主代理在父会话运行验证；
   - 接近 78~80 轮/180K~200K tokens 前（且为防 400 中断，建议更早）按本文件模板再次更新 `HANDOFF.md` 并提示用户开新会话。
4. 如需将 `astra-perf` 本轮提交合并回 `main`，先得到用户明确确认；本轮不 push、不自动合并。

**当前执行方针（覆盖上一条的旧措辞）**：不合并、不推送；按小模块持续推进全部代码优化，最后做全模组覆盖核对与大规模回归测试（离线完整构建、357+ 测试、debugAddon 编译、服务端/客户端实机冒烟）；全部通过后只向用户汇报，由用户决定是否/何时合并 `main`。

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

### 2.43 交易站市场客户端界面模块（stra-perf-marketscreen，已审核提交  ca6c09）

- client/MarketStationScreen.java：配置操作标签/宽度提为静态常量 CONFIG_ACTION_LABELS/CONFIG_ACTION_WIDTHS（文本、顺序、x 累加、y/hover 区间/坐标不变，仅消除每帧数组创建）；新增实例级 cachedConfigStacks HashMap，uncachedConfigStack（实际名 cachedConfigStack）对 null/blank 仍返回 EMPTY，其它 id 经原 stackFromId 缓存，invalidateRowsCache() 清空覆盖构造后所有 update(newData) payload 更新路径；仅替换 drawConfigRows 一处调用，其他 stackFromId 路径/排序/本地化/输入/网络/公开 API 不变；静态复核确认渲染仅 enderItem/赋给 configHoverStack，不改写缓存栈，每帧仍先重置 configHoverStack/tradeHoverStack，tooltip 逻辑未变；
- 子代理自报 17 轮真实只读复核；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交  ca6c09；工作区干净。

### 2.44 列车追踪核心模块（stra-perf-traintracker，已审核提交 8b5e829）

- 	rain/TrainTracker.java：tick 中 seen 集合改为在 liveTrains 构建/reconcile 后用 HashSet.newHashSet(liveTrains.size()) 预分配（只 add/contains，无迭代顺序依赖；拆车顺序仍由 LAST_STATION.keySet 决定，HashMap/Set 遍历语义不变）；两处相同座位/食物架布局排序链提为静态无状态 LAYOUT_ORDER（carriage→Y→X→Z，与原先完全一致）；挂载食物架独立仅 Y 稳定排序未动；扫描/处理顺序、时间判定、状态机、日志、Create/Sable、API/NBT 不变；
- 子代理自报 18 个助手步骤；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 8b5e829；工作区干净。

### 2.45 注册表模块（stra-perf-registry，已审核提交 ec90c6d）

- egistry/ModCreativeTabs.java：passengerSeats()/licensePlates()/receivingBoxes() 的 EnumMap 展示由 entrySet().forEach((color,item)->...) 改为 values().forEach(item->...)；同 EnumMap 枚举顺序/数量/物品/标签顺序/图标/金币/示例乘客/隐藏标记全部不变，仅跳过未使用的颜色键遍历；未改注册 ID/顺序、DeferredHolder、Supplier、初始化时机、属性、组件、菜单、数据或网络；
- 其余 7 个 registry 文件（ModBlocks/ModItems/ModBlockEntities/ModMenus/ModDataComponents/ModMountedStorageTypes/ModScheduleInstructions）逐类审阅后保持不改（声明式注册代码，无安全等价高收益改动）；
- 子代理自报约 17 轮；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 ec90c6d；工作区干净。

### 2.46 Mixin 模块（stra-perf-mixin，审阅后不改，无代码提交）

- 逐一通读 mixin 包全部 9 类并交叉核对：9 个 @Mixin、11 个 @Inject（6 HEAD、4 RETURN、1 TAIL，8 个 cancellable；无 @Redirect/@ModifyReturnValue/显式 priority/remap）；
- 4 个 extractItem 的空值/空栈守卫及 unseal(result, !simulate) 各自保护不同入口；unmount 每次写槽后重新取 getSlots，不能证明固定槽数；3 个掉落路径均先重入原方法再 cancel；站点邮件 HEAD/TAIL 分别委托；车厢交互路径重复方块读取无显著收益证据，SeatKey/位置快照/getStorage/held.isEmpty 跨调用不能证明省去/延后等价；保留菜单编码/栈拷贝/补货/标脏顺序；
- 结论：0 文件改动、0 补丁，全部签名/调用顺序/首尾注入/返回/取消/NBT/组件/API 原样；子代理自报 17 轮，满足 ≥15 轮；工作区基于上一提交保持干净，未合并 main、未 push。

### 2.47 剩余网络负载/API/日志/诊断/Food 小型支撑模块（stra-perf-miscsupport，已审核提交 1875228）

- util/CateringLog.java：新增静态不可变 TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")，session header 与事件时间戳复用（无 zone 的 LocalDateTime.now()、格式/时区/文本/sessionStart/emit/writeToFile/close 行为不变，grep 无其它 inline ofPattern）；
- 其余 18 文件审阅后未改：12 个剩余 network action/request payload（record/StreamCodec）、VillageTransitApi（CopyOnWriteArrayList/逐监听器 try-catch/顺序）、ArrivalSummary、CateringLogEvents、AviationDiagnostics、FoodProfile、FoodEffect；
- 子代理自报 17 轮真实助手回复；主代理审核并离线构建通过（12s，44 套件 / 357 测试全部通过），提交 1875228；工作区干净。

### 2.48 剩余客户端支撑模块（stra-perf-clientrest，审阅后不改，c2a2bbe 回滚）

- 完整逐文件读取 16 个客户端支撑类（ClientConfigScreen/ClientInit/ClientSetup/SelectionMode/ClientStationCache/ClientLampCache/ClientShelfSync/PonderRegistration/JeiIntegration/GuiDemo/4 个 ClientHooks/OrganizationClientEvents/VTClientConfig）；保留 JEI 实时窗口尺寸与 Target 回调、Ponder 暂停、GuiDemo 8 阶段、缓存键与 clear/并发策略、货架同步、注册顺序、配置未载入回退；
- 子代理提出的 OrganizationClientEvents 静态 Component.literal("组织") 缓存先由主代理应用（8021cd5），但其最终复核指出 Component.literal 实为 MutableComponent，若其他模组原地修改按钮文本，共享可能跨界面打开传播；且收益仅打开背包时一次、非逐帧；按不确定等价不改原则已 git revert（c2a2bbe），16 文件均保持基线；
- 子代理自报 22 轮；回滚后主代理离线构建通过（9s，44 套件 / 357 测试全部通过），工作区干净。

### 2.49 最终大规模验收（全部通过，等待用户决定合并 main）

- 分支 stra-perf；工作区干净；未合并 main、未 git push；
- 离线全量清理构建 + debug addon：gradlew.bat clean build debugAddonJar --offline --no-watch-fs --console=plain → BUILD SUCCESSFUL（16s，12 tasks），产物 uild/libs/create_village_transit-0.4.0.jar（1,232,606 bytes，SHA-256 2EB18C7EF60F2EF352556CCC482DD3024DC4CA019D72AFF4CBB72D3BC8DF078F）、uild/debug-addon/create_village_transit_debug-0.1.2.jar（38,735 bytes，SHA-256 D12B5C95451A5EEB3F444E80C87514FDD25BCA24DDB99EE8EB4F9628FD566EE9）；
- 全部单元测试强制重跑（非缓存）：gradlew.bat test --offline --no-watch-fs --console=plain --rerun-tasks → BUILD SUCCESSFUL（22s），**44 套件 / 357 测试，0 failures**；
- 专用服务端实机冒烟：gradlew.bat runServer --offline --no-watch-fs --console=plain 启动成功（日志 Done (1.521s)!），RCON 执行 list、	ime query gametime、save-all flush 全部正常返回；
- 客户端实机冒烟：gradlew.bat runClientQuick --offline --no-watch-fs --console=plain 自动连接 127.0.0.1:25565，服务端日志确认 Dev joined the game，客户端完成资源/JEI 加载并进入多人游戏；窗口经 CloseMainWindow 优雅关闭（客户端日志 Stopping!、服务端 Dev left the game）；
- 服务端 RCON save-all flush + stop 优雅停止，两个 Gradle job 均 exit code 0；
o-minecraft-window 无残留进程；模组相关 ERROR/Exception（服务端/客户端 grep illagetransit|create_village_transit）为 0；日志中仅见第三方/环境类既有告警（carryon/kaleidoscope tag 引用、HTTP 连接超时、Flywheel task NPE、JEI/酒馆配方类别警告），未导致崩溃/无法加入；
- 全模组按 HANDOFF 2.1–2.48 完成分模块审阅/优化（含数个按“不确定等价就不改”原则回滚的改动）；后续是否合并 main 由用户决定。

## 三、第二轮并行复审与继续优化（13 组 Astra 子代理，全部结束）

### 3.0 复审组、轮数与落地提交（基于 9334cfd 之后）

- stra-review-aviation（26 轮）：AviationSplitWatch 同 ID 集合空差集快速路径（c62cf83）；SableBridge worldNearPlayers 命中后早退因异常/第三方列表语义未采用；其余不改；
- stra-review-clienta（29/30 轮）：ClientEvents 缓存手持/潜行/方块查询，FoodDispenserTargeting 静态 AABB 平移，FoodShelfRenderer 去除 0° 旋转/无用平移/末份切换，FreightOverviewScreen 静态操作表与 LF 拆分（50bef59）；
- stra-review-clientb（25 轮）：MarketStationScreen 缓存 TAB_LABELS、AutoRow 记录（价格/标签/布尔只解析一次）、空筛选跳过订单串构建、LF 拆分；ReceivingBoxScreen 预构建市场显示标签、空筛选复用 markets()（d83b76c）；其余五文件不改；
- stra-review-clientc（首次 PI 运行失败，补发真实后续任务后完成 20 轮，原 10 文件由 stra-review-clientc2 25 轮完整覆盖）：ClientSetup 去除四个未检查双转型（编译验证），JeiIntegration 删除未用 AtomicBoolean 并修正注释（61d7079）；VillageStationScreen 悬浮区外延迟查缓存、PassengerLabel 按 purpose+patience 复用（同 61d7079）；其余 ClientShelfSync/PonderRegistration/GuiDemo/VTClientConfig 等不改；
- stra-review-core（30 轮）：VTCommand 去重复 setDirty/复用 GlobalPos/去未用 key；TrainManifest 布局字段直读、SeatKeyList.loadInto（Layout 强制 train kind，ShelfLayout 保留 kind，预分配）；VillageTransitData 合并 routeFatigue/tick 为私有 RouteState 单表（NBT Pair/Fatigue/Tick 键序/类型与数值、衰减/清理/标脏不变）（1a26bc9）；其余改否按报告；
- stra-review-fooda（25 轮）：FoodFeeding 座位快照改数组；FoodRegistry 去动态 tavern Optional；FoodQuality 酒关键词索引循环（vinegar 时等价短路）；FoodDispenserBlockEntity 索引保存（647da58）；其余不改；
- stra-review-foodb（28 轮）：FoodShelfMountedStorage 用 owner 引用替代 lambda；CateringServiceEvaluator 零/饱和比快路径；ReceivingBox trim 复用与 extractByMatch；FreightPackageItem PackageView 单次防御复制；ReceivingBoxBlockEntity 以视图读取包裹、markets 快照复用、出站/packageTarget/packageKey 去重复解析（d692163）；FoodShelfBlock/BlockEntity/FreightFareCalculator/ReceiveResult 不改；
- stra-review-freighta（27 轮，直接写入 5 文件）：FreightOrder applyDelivery 用 remove + putAll 替代 requestedItems 集合与重复合并、allSatisfied 改循环；MarketStationService 复用 seller/remainingByItem/allSatisfied；FreightStateCodec 去重复 null 检查/成员二次复制；FreightPackageSettlementService 依赖 state.order 的 null/blank/trim；FreightWorldData UTF-16 ≤20000 免编码快路、空订单计数早退、effectiveAutoVillages consume 局部 map（5d66c5f）；
- stra-review-freightb（26 轮）：FreightState orders 结构浅快照缓存（仅 putOrder/removeOrder 成功失效）、VillageMailboxService 单键 contents 直查、DefaultOrderTemplates EnumMap 复制/去二次复制、FreightCatalog nullable lookup、VillageOrderGenerator 买方过滤内联+unitPrice 直取、VillageOutboundQueue completedOrderIds HashSet+预分配（e4c748d）；VillageOrderGenerator EntryBag 重写未采纳（保留原 Deque 路径，避免空输入/随机时序边界风险）；其余不改；
- stra-review-netpass（29 轮）：MarketStationDataPayload.lineEnds 改 indexOf LF 扫描（e9fd47e）；其余 11 文件不改；
- stra-review-train（29 轮）：VillageTransitService rollPurpose 单次 values；ArrivalSettlement 仅日志开启且有份数时计算 fullMeals，mealPortions null 跳过 payout；SeatBoarding 全清时直接 clear；SeatNpcs 预分配索引并在建座位串前按 live snapshot 跳过已骑乘；TrainRecomposition 两个 Map 预分配；TrainTracker 静态 SHELF_HEIGHT_ORDER、日志关闭跳过空座统计（ 142098）；其余不改；
- stra-review-village（25 轮）：LampBinding 合并 slot 0/2 去死代码并复用 GlobalPos；VillageCensus 合并结构模式失败分支并直接迭代 iterator；VillageStationBlock 间距为 0 跳过扫描、移除重复 get/判空；CateringLog 修正注释（5381d9d）；
- stra-review-support（26 轮）：MealAllowance.payout 全额份直接 longValue（逐份 round(×1.0) 恒等）（4a55a62）；其余 11 文件不改，并记录既有分账/边界问题。

### 3.1 第二轮复审发现的既有行为风险/待用户决策（本轮严格等价原则下均未修）

1. AviationSeats.java：lastLegacySweepTick/lastPruneTick 初值 Long.MIN_VALUE，非负 tick 相减溢出为负 → 首次与后续 legacy NPC 清扫与 prune（retain/route fatigue）永不执行；且清理需先处理跨维度（各维度独立 sweep/全服 live 并集后一次 prune）。eleaseMissing/dropStaleSeats 不受此条件限制。
2. 跨维度共享状态：VillageTransitService 每 20 tick 逐维度 reconcile/poll，而 AviationSplitWatch.known/needsResync 全局共享可能误报 split/merge 并迁旅客/名称；AviationDocking.SEEN 仅按灯坐标 long，跨维度同坐标互扰；AviationSeats 用单维度 live 判全服缺失；建议按维度/GlobalPos 分键。
3. AviationEconomy 分账余数：无 owner 且允许无名载具时实际入账 99 但 ridersShare 统计 101；有 owner 时余数入 owner 却计入 riderPool（需按行为修复评估）。
4. AviationSplitWatch.hasConnector 未使用 structureId（任意绑定灯即 true）；AviationSeats/AviationSplitWatch 的 nearestVillage 返回第一座可用村庄而非最近。
5. 客户端状态残留/布局：ClientEvents.onLoggingOut 仅清站台/灯缓存，FoodDispenserTargeting/SelectionMode 可能跨服/换维残留；MarketStationScreen 自动页绘制/点击 5 行而滚轮用 rows() 7 行、静态英文名缓存不随资源重载；ReceivingBoxScreen 市场无滚动只显示前 7 行；VillageStationScreen 分隔线 x 未加 leftPos、tooltip 传相对坐标；GuiDemo/动态调试。
6. 食品/货运既有边界：FoodDispensing.returnPendingContainers/placeInStorage 在模拟成功后忽略实际插入余量（自定义 handler 可能丢物）；FoodRegistry placeable dish 递归 ConcurrentHashMap.computeIfAbsent 潜在 recursive update；FoodRules.hasWateryOrEmptyContainer 注释与实现不符；FoodDispensing 多计数外部 NBT 栈与单份移除不对称；FoodQuality/FoodRegistry 缓存未随数据包/语言重载失效类风险；FreightWorldData State 使用标准 UTF-8 60,000 阈值而 NBT modified UTF-8 对补充平面字符可能膨胀 >65535（小状态快路本身安全）；DockBridge 对 PairedDockingConnector 的第二次 contains 冗余；VillageTransitService.runCensus incomplete 提前 return 使后续分支不可达；FoodShelfBlock/ContainerReturn 未复验实插余量；MarketStationScreen 负余额显示/宽度等已记录。
7. 未采纳的复审优化：SableBridge.worldNearPlayers 提前返回、VillageOrderGenerator EntryBag 重写、若干客户端界面大改/缓存建议（因异常/并发/行为边界或收益不足保持保守）。

### 3.2 第二轮后最终验收

- 离线清理构建 + debug addon：gradlew.bat clean build debugAddonJar --offline --no-watch-fs --console=plain → BUILD SUCCESSFUL（25s，12 tasks）；
- 全部单元测试强制重跑（非缓存）：gradlew.bat test --offline --no-watch-fs --console=plain --rerun-tasks → BUILD SUCCESSFUL（21s），**44 套件 / 357 测试，0 failures**；
- 产物：uild/libs/create_village_transit-0.4.0.jar（1,234,580 bytes，SHA-256 930E7E347F62DB6C88A6FE3A0A5F8178DE73A41EEDF78076E0537258A6361F92）；uild/debug-addon/create_village_transit_debug-0.1.2.jar（38,735 bytes，SHA-256 A83FC45802072B3B7AA470DB2A4E996F4BEB41E1F906AAF473A04B8E2213421D）；
- 服务端/客户端实机冒烟：runServer 启动成功 Done (1.521s)!；runClientQuick 自动连接，服务端日志 Dev joined the game，客户端日志 Sound engine started；CloseMainWindow 后客户端 Stopping!、服务端 Dev left the game；RCON save-all flush + stop 优雅停止（All dimensions saved / Stopping server），两个 Gradle job 均 exit code 0；无残留 Minecraft 窗口；按 illagetransit|create_village_transit 检查服务端/客户端日志 ERROR/Exception 为 0；
- 所有 13 个复审组及失败的 clientc 替换组均满足 ≥15 轮有效助手回复；工作区干净；未合并 main、未 push，合并时机仍由用户决定。

## 四、astra-fix 危险漏洞排查与修复

### 4.1 分支与子代理

- 本地/远端 stra-fix 原先停留在旧提交 bc3882（已合并 main 的祖先），已确认祖先关系后 fast-forward 到 main 合并提交 c5de816（包含全部 stra-perf 优化与 HANDOFF 3.1 已知问题）；
- 8 个 Astra 子代理并行/接续完成，实际助手回复均 ≥15 轮（约 24–30 轮）：stra-fix-aviationcore、stra-fix-aviationeconomy、stra-fix-clientstate、stra-fix-clientscreens、stra-fix-foodsafety、stra-fix-data、stra-fix-security、stra-fix-serverlogic；
- 子代理写入或提供精确替换块，主代理统一审核、应用缺失补丁并在父会话构建/测试。

### 4.2 已落地修复（提交 94b707e、99c6f60、6759f1d、e321083）

- 航空（94b707e）：
  - AviationSeats 计时由每数据弱键独立保存，修复 Long.MIN_VALUE 首次/后续维护溢出；全维度 live 并集 sweep、一次 prune；缺失/陈旧座位按所属维度与区块加载判断；最近村庄按已采样座位世界位置距离平方选择；
  - AviationSplitWatch 改为每 ServerLevel 独立 Fleet 快照/firstSeen/继承/重同步/空索引，按维度隔离 split/merge，修复 hasConnector 未按 structureId 过滤及 nearestVillage 非最近问题；迁移仅子结构座位且保护既有乘客/餐食历史；
  - AviationDocking 按 world data → GlobalPos → UUID 跟踪，按维度/灯/结构隔离 SEEN 与到站补客；灯删除/解绑/连接器失效清理；
  - VillageTransitService 修复 unCensus incomplete 提前返回导致 truncated/保留上次计数分支不可达，改为标记 truncated 并退避重试、按配置保留/接受部分计数；
  - AviationRules/AviationEconomy：分账余数按 UUID 自然序确定性分配；owner 与 rider 按 UUID 互斥；无收款人/无主/必须署名分支不发钱、不占小时额度；真实入账按余额差计费，小时窗口只消费真实入账；钱包债务/上限/Math.clamp/BigDecimal HALF_UP 大数精确；AviationTrack.maxClearance 判定、缺失 structureId 跳过、undock 回拨防护。
- 客户端（99c6f60）：
  - ClientEvents 跟踪客户端 Level，在登出、Level 卸载/切换、连接/玩家失效时清理站台/灯/目标选择/Outliner 状态；输入、tick、flush 前校验连接/玩家/区块加载与 SelectionMode 有效性；
  - SelectionMode 不可变位置/空值校验；FoodDispenserTargeting/ReceivingBoxTargeting 仅在显示过自定义 Outliner key 时 remove，新增 hasChunkAt、HitResult.Type.BLOCK、连接/世界守卫与安全清理；
  - MarketStationScreen 分离订单 2×64 / 市场组织 7×16 / 自动配置 5×20 窗口与滚动/点击；容错解析价格/订单金额/自动配置行，跳过非法 option/空 ID；动态 Language.getInstance() 检测替代跨界面静态英文名缓存并按需刷新幽灵物品名；搜索/刷新/配置编辑缓存与滚动复位修正；
  - ReceivingBoxScreen 市场列表改 5×10 紧凑窗口避免遮挡物品槽（STORAGE_Y=96、INVENTORY_Y=144），可滚动窗口、提示移到搜索框旁、空筛选复用 markets、预构建显示标签；tooltip 使用屏幕坐标；
  - VillageStationScreen 分隔线补 leftPos、tooltip 屏幕坐标、索引负值保护；PlatformLampScreen 关闭界面后玩家/世界/连接空保护与选择状态释放。
- 食品（6759f1d）：
  - FoodRegistry 移除 ConcurrentHashMap.computeIfAbsent 内嵌套构建，改为外部构建 + 线程重入/循环检测 + putIfAbsent 发布，动态酒饮不缓存、负缓存/反射/黑名单语义保留；
  - FoodDispensing 分发改用 emoveItem(slot,1)、包装提取先模拟并核对实际扣量、待返还容器按真实余量保留/掉落、仓库合并核对实际插入余量；
  - ContainerReturn 统一模拟/实插校验，部分插入只扣真实接受量并缩减调用方余量，异常/null 按可见差额核对，写入后校验物品/组件/件数；
  - FoodDispenserBlockEntity emoveItem 保留剩余计数、emoveOne 破坏整槽掉落一致；FoodShelfBlockEntity setHeld/applyClientHeld 不再截断 N 件、NBT 完整读取、consumePortion 消耗 1；FoodShelfMountedStorage 挂载/CODEC 保全 N 件、非食品整栈 clearStrayStack；FoodFeeding 三条喂食各消耗 1、非食品进 pending；FoodShelfBlock 破坏/取回/吃食先分离余量并核对实际库存；Packaging 重复打包独立 1 份、解封恢复默认堆叠/原自定义名（临时 cvtransit:unsealed_components）、保留模拟解封与 Mixin 自动解封语义。
- 核心/安全/货运/命令/网络（e321083）：
  - VTCommand dockbind/dock 世界边界与缺灯校验、payouttest 0..59,999,999 且起终点边界；根命令权限 2 保留；
  - MarketStationDataPayload GZIP 解压 1 MiB 资源预算（按 UTF-8 字节、越界返回空且不缓存）、发送端按字节与 32000 字符/完整行上限约束；
  - ModNetwork 客户端 enqueueClient/ClientSession 连接+玩家+Level 校验（8 个客户端 handler），服务端 active/available/canActAt/mayInteract 守卫、灯槽位/目标边界、市场/组织动作距离/active、命令台 active+数量上限 100000、dispenser 目标范围/有限性/分类校验；order_cancel 使用真实 buyer，order_pack putPackage 失败不发放物品；
  - 钱包/持久化：VillageTransitData.addBalance 同号溢出饱和 djustedBalance；FreightWorldData 完成/取消金额加法溢出校验、组织分账 splitWalletPayment 避免 mount*weight 溢出、NBT State 改按 modified UTF-8 长度 itsInlineState（60000 余量）与 writeState/eadState（解压受 MAX_JSON_CHARS 限制）、FreightStateCodec.MAX_JSON_CHARS；
  - FreightOrder.validateWeights long 累加；ReceivingBox 结算回调重入/容量抢占保护 settlingId；SeatBoarding 只在成功占座后扣 FIFO、跳过空记录并清理旧餐费；ArrivalPipeline 负票款归零、payoutWindowSum 非负、ddBalance 按实际余额差报告 credited、提前标脏；DockBridge 继承链识别连接器、父类字段查找、收窄异常捕获、去冗余判断。
- 新增纯单元回归 AviationSettlementRegressionTest（分账余数/守恒/无收款人/小时额度/余额钳制/owner 查找/边界，7 个测试）。子代理生成的若干依赖 Minecraft 类的测试（ClientInteractionLogoutResetTest、MarketStationOrderBudgetTest、AviationMaintenanceRegressionTest、FreightSaveBoundaryAstraTest）在当前纯 Java 测试 classpath 下无法编译，未纳入（未修改已有测试）。

### 4.3 复审发现但本轮暂缓/未应用项（需后续评估或实机验证）

1. stra-fix-serverlogic 2/3、3/3：FreightPackageSettlementService 登记包/方向/内容/回执提交校验、VillageMailboxService 实体/Create 包裹严格入口校验、ReceivingBoxBlockEntity processPackages/port sync 重入与镜像/拆箱去重；本轮已落地同组 1/3（权重/域箱重入/登车/到站钱包）与安全组 order_pack/cancel 修复，但完整 2/3+3/3 因涉及面广、需实机验证镜像/跨存档 exactly-once，未合入；残余风险：未登记/外部 orderId/target 覆盖、邮箱实体包入口、箱体 offlineBuffer 镜像竞争仍需后续处理。
2. stra-fix-data 3/3：FreightStateCodec/FreightStatePersistence 的严格 JSON 结构/数量/递归深度/重复键/标量类型校验与保存失败保留上一合法 NBT 状态（previousState）未完整合入；本轮合入 MUTF 阈值、溢出/分账、MAX_JSON_CHARS 常量和读压缩上限；残余风险：恶意/损坏 JSON 的资源消耗、重复键、数字/布尔宽松解析、写失败后旧状态保留仍待后续加固。
3. stra-fix-security 其余未落盘替换：VTConfig/CateringLog/Mixin/所有权规则未做开放式安全审计；服务端动作范围常量保留原 64 格（未采用子代理提出的统一 8 格收紧，避免未经实机验证的玩法回归）；ModNetwork 反射 catch 仍为 Throwable。
4. 客户端/游戏行为需实机进一步验证：市场自动页/配置页滚动点击、收货箱紧凑列表与 tooltip、PlatformLampScreen 关闭交互、网络旧回调连接校验、航空跨维度维护/分体迁移、食品多件 NBT 挂载/卸载/打包解封、命令边界与权限；静态测试/冒烟仅验证启动与加入，未逐项手工操作界面。

### 4.4 astra-fix 最终验收

- 清理构建 + debug addon：gradlew.bat clean build debugAddonJar --offline --no-watch-fs --console=plain → BUILD SUCCESSFUL（17s，12 tasks）；
- 全部单元测试强制重跑：gradlew.bat test --offline --no-watch-fs --console=plain --rerun-tasks → BUILD SUCCESSFUL（20s），**45 套件 / 364 测试，0 failures**（原 44/357 + 新增 AviationSettlementRegressionTest 7）；
- 产物：uild/libs/create_village_transit-0.4.0.jar（1,257,708 bytes，SHA-256 8BE967D2A735B1964B0F47C5FC206943416EC1F7A984A539CD8FB1F4F67FB3C2）；uild/debug-addon/create_village_transit_debug-0.1.2.jar（38,735 bytes，SHA-256  CD0A64B9949F18503CF858236141AACF9C3ED68855F8820FA86DB4CE263046E）；
- 服务端/客户端实机冒烟：runServer 启动成功；runClientQuick 自动加入，服务端日志 Dev joined the game，客户端 Sound engine started；窗口关闭后客户端 Stopping!、服务端 Dev left the game；RCON save-all flush + stop 优雅停止，两个 Gradle job 均 exit code 0；无残留 Minecraft 窗口；按 illagetransit|create_village_transit 检查服务端/客户端日志 ERROR/Exception 为 0；
- 分支 stra-fix；未合并 main、未 push；后续合入/推送由用户决定。