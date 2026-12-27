# Changelog

## 0.4.0 — 2026-12-27

### Added / Fixed — 0.4.0 正式版完成（村庄货运全链路）
- **村庄↔村庄未加载区块交易闭环**：`FreightWorldData` 新增持久化 `PendingWaybills`/`Mailboxes` 全局待发队列与邮箱注册表；`GlobalStationMailMixin` 注入 Create `GlobalStation.runMailTransfer` 的 HEAD/TAIL，在列车停站时向站点邮箱端口 `offlineBuffer` 注入待发运单，并在到站时全局核验结算；全程不扫描方块、不强制加载区块，与玩家交易并发兼容。
- **玩家组织交易站**：订单创建/手动接单/自动接单（`AcceptAllStockedOrders` 与“配置物品+最低单价”双模式）；3 格内 `StockTicker`/烈焰人库管检测、创造板条箱无限库存摘要读取；Create `broadcastPackageRequest` 打包请求；取消订单/取消接单/货物补发/过期处理与账务日志。
- **Create 包裹核验与部分交付**：支持 Create 打包机将大订单拆成多个独立包裹（如 1024 面包拆为 576 + 448 等），按订单剩余需求逐包累计交付；多 mod 物品必须使用完整 `namespace:item`，订单创建/调试修改会规范化物品 ID 而不误改其他命名空间。
- **收货箱实体原包保留**：已结算的 Create 包裹保留原始包裹物品并写入 `cv_settled=1b` 防重复结算；玩家/漏斗取出后自行解包，不再把内容物虚拟吸收进账簿；超过箱容量的包裹留在邮箱端口缓冲/列车中，随取包释放格子继续进入。
- **错误/未匹配包裹**：错误放入收货箱的外发包裹（目标地址 ≠ 本箱地址）保持原包，不被漏斗/拆包消耗，由列车到站带到目标地址；未匹配已接单订单的包裹保留并去重日志（同一包裹只记录一次 kept），不重复扣款。
- **红旗与 GUI**：收货箱复用 Create 原版邮箱旗帜模型与位置（仅外发包存在时立起）；交易站隐藏 `COMPLETED/CANCELLED/EXPIRED` 订单、每秒 `refreshOnly` 实时刷新且 Esc 关闭后不会自动弹出；超长订单 payload 使用 GZIP/Base64 + 安全截断，修复 32767 字符上限导致打开交易站被踢下线；客户端订单行解析缓存、压缩结果 LRU 缓存、自动接单/包裹匹配索引等低风险性能优化。
- **数据一致性**：已结算 domain package 标记为 `DELIVERED`；历史完成订单旧包加载时校正（兼容无运输元数据的 legacy DELIVERED 形态）；终态订单历史保留最新 500 条并清理无引用旧包；空白 legacy State 不再触发解析失败；大存档继续使用 `StateCompressed` 压缩字节数组。
- **验证**：357 个纯 Java 单元/性能测试全部通过（`gradlew clean build --offline --no-watch-fs` BUILD SUCCESSFUL）；实机验证覆盖村庄↔村庄未加载交易、玩家组织下单/自动接单/取消/补发、多 mod 物品、同物品并发订单、Create 包裹自动装车/未加载到站结算/原包保留、红旗/GUI/重启持久化；最终产物 `build/libs/create_village_transit-0.4.0.jar`（1,208,467 字节，2026-12-27 17:06:30，SHA-256 `ED6536B032AAF522402EAEF81485F2266C09499D130AEC819028DFC78BF5F60A`）。

### Changed / Fixed — 用户手动测试反馈修复
- **收货箱 16 色**：移除单色 `receiving_box`，新增 16 个 `<颜色>_receiving_box`；箱体 16 色，五金/桶箍构建期重着色为淡蓝色；基础配方 `create:<颜色>_postbox + 绿宝石`，16 色通过 `create_village_transit:receiving_boxes` 标签 + 染料互相转化。
- **交易站改烈焰人燃烧室**：模型改为 Create 烈焰人燃烧室动态渲染（笼体 + 原色烈焰人本体 + 绿色旋转棒子 + 燃烧时绿色螺旋火焰模型）；配方改为 `create:blaze_burner + minecraft:emerald`；移除邮箱模型与旧的朝向失效问题。
- **交易站 GUI**：新增选项卡界面（交易 / 市场 / 组织），默认交易页；市场/组织页顶部搜索 + 可滚动勾选列表（单选绑定）；组织绑定校验成员身份；交易页可接单/取消订单；移除界面模糊/黑色遮罩。
- **站台灯两行**：第一行唯一「站点（村庄站点 / 交易站）」槽，第二行列车站点/连接器；slot 2 兼容映射到 slot 0。
- **收货箱 GUI/HUD**：Create 仓储管理员风格侧边栏选项卡（地址/状态/帮助），标签化输入框、状态显示、操作聊天反馈；补全目标选择 HUD 提示（可放置/过远/失效/未选择/取消）。
- **仓储管理员自动出货（实验性）**：交易站接单后查找相邻 `StockTickerBlockEntity` 并调用 `broadcastPackageRequest` 请求出库。
- **组织管理页面**：背包左侧「组织」入口与交易站「管理组织」入口；组织列表/详情/成员管理/创建/退出/解散。
- **交易站下单增强**：物品名称独立行、只读物品显示格、JEI 物品拖拽自动填写；各标签搜索框独立保存；手动单价输入框（留空自动按金融系统定价，非目录物品兜底 1 铜币/件）；运费按 10%/包自动计算。
- **自动接单配置**：交易站「自动接单」标签，UUID 配置项，搜索+添加、改名/编辑货物/最低价格每件/删除，NBT 持久化并自动接单。

## 0.4.0-beta — 2026-12-20

### Added — v0.4「村庄货运」首个测试版（工作区产物，未发布上传）

- **核心货运领域**：`freight` 包：名称/地址注册与 24H 冷却/隔离、订单/订单行/结算矩阵、村庄补发队列、组织、包裹、承运人罚款、周期市场引擎（1200 tick、分片预算 8/tick、幂等、取消、回执）、Gson 持久化（schemaVersion=1）。
- **市场周期与状态**：`FreightWorldData`（SavedData）+ `FreightServerEvents` 服务器 tick；`/cvtransit freight` 管理命令：status/pending（含 cancel）、market（list/create/delete/joinvillage/leave）、org（list/create/station bind|info|bindlamp）、box（bind/bindorg/rename/unbind/info）、order（list/create/accept/settle/pack）、package（info/settle）、village（generate/auto set|list|remove）、team info、overview。
- **收货箱**：`receiving_box` 淡蓝色邮箱风格方块、18 格容器菜单与 Create 邮箱风格界面（市场/后缀输入框、村庄绑定/组织绑定/改名/解绑/总览按钮）、Create 邮箱式目标选择（站点/对接连接器）、村庄/组织地址绑定、24H 隔离解绑、断联自动挂起/恢复、每 20 tick 自动结算箱内匹配包裹、客户端 NBT 同步。
- **组织交易站与站台灯第三槽**：`TradeStationBlockEntity.organizationId`、`LampRecord.tradeStationPos`、`LampBinding.bind` slot=2、`PlatformLampScreen` 三行槽位（村庄 / 站点或连接器 / 组织交易站）；`LampDataPayload` 同步第三槽。
- **货运包裹**：`freight_package` 物品继承 Create `PackageItem`（可被蛙港/包裹端口识别地址），自定义数据组件保存 PackageId/OrderId/TargetAddress/Virtual/Contents；命令打包/查看/结算，收货箱自动收包结算。
- **自动村庄订单**：`AutoVillage` 配置持久化，周期切换时按配置生成订单并提交队列；`/cvtransit freight village auto ...` 管理。
- **货运控制台**：`/cvtransit freight overview` 与收货箱「总览」按钮打开控制台界面；显示市场/组织/订单/待处理动作文本，并提供新建/删除市场、新建组织、加入/退出市场、接单、取消订单、新建订单、打包、结算手持包裹、刷新等操作按钮（权限 2，通过 `FreightConsoleActionPayload` 提交与刷新）。
- **自动化衔接**：收货箱 BlockEntity 通过 NeoForge `Capabilities.ItemHandler.BLOCK` 暴露 18 格存储，可由漏斗/Create 溜槽等自动化输入包裹物品；进入箱内的匹配地址包裹由 20 tick 收包结算逻辑处理。
- **16 色牌照**：方块/物品/BlockEntity、镜头同款模型 + 绿边贴图从 Create: Aeronautics 捆绑包动态派生、`simulated:<color>_nameplate` + 绿宝石配方、主人 UUID 记录与旧铭牌回退配置。
- **实机修复**：专用服务器可正常加载（货运总览界面改由客户端反射 helper 打开，公共网络代码不再解析 `Screen`）；收货箱配方使用有效物品 `create:light_blue_postbox` + `minecraft:emerald`；补齐 16 色牌照物品模型。
- **命名调整**：金币兑换方块显示名改为「银行 / Bank」（内部 id `trade_station` 保留兼容）；新增市场内容方块 `market_station`，显示名「交易站 / Trade Station」，右键打开货运控制台，BlockEntity 保存所属组织，并作为站台灯交易站模式的绑定目标。
- **站台灯模式**：平台灯改为「村庄站点 / 交易站」二选一：绑定其中之一会清除另一种绑定；模式决定灯的工作方式（村庄模式校验村庄站点活跃度，交易站模式校验交易站方块），并影响点亮与红石卸客逻辑。
- **界面修复**：货运控制台文字被背景模糊覆盖的问题已修复（先渲染背景/控件再绘制文字）。
- **自动村庄订单修复**：`VillageOrderGenerator` 在 `perCycle=1` 时会把唯一配额分给无买方的村庄供货草稿，自动生成路径会跳过它导致没有订单入队；现在自动生成按 `max(2, perCycle*2)` 请求草稿并只提交有买方的采购/村庄→村庄订单。运行时自助测试确认 `pending=2`（自动订单 1 + 合成订单 1）。
- **旧存档兼容**：旧站台灯记录同时带村庄与交易站绑定时，读取时保留村庄模式并清空旧交易站绑定；金币兑换方块内部 id `trade_station` 保留，显示名改为「银行」。
- **反馈修复（0.4.0-beta）**：
  - 收货箱改为 16 色系列（`<color>_receiving_box`）：沿用 Create 邮箱 16 色箱体，桶箍/五金件统一重着色为**淡蓝色**（区别于食物配发站的橙色五金）；支持 `create:<color>_postbox + 绿宝石` 合成与染料互相转化（`create_village_transit:receiving_boxes` 标签）。
  - 交易站 `market_station` 改用 Create 烈焰人燃烧室模型（OBJ 笼+烈焰人），烈焰人贴图在构建期重着色为绿宝石绿；配方改为 `create:blaze_burner + minecraft:emerald`。
  - 站台灯改为**两行**：第一行唯一「站点」槽同时接受村庄站点或交易站（同职能两种形式，绑定其中一个即决定模式），第二行列车站点/连接器；界面移除并行的第三条“交易站”行。
  - 收货箱 GUI 重做：参考 Create 仓储管理员风格的左侧边栏选项卡（地址 / 状态 / 帮助），地址页有明确字段标签与四个绑定按钮，状态页显示目标/状态/地址并提供“打开货运总览”，帮助页给出逐步操作说明；操作结果改为聊天栏显示。
- **可选兼容**：`compat/FtbTeamsCompat`（FTB Teams 未安装时安全降级；反射路径未在真实 FTB Teams 环境验证）。
- **测试**：344 个纯 Java 单元/性能测试通过（含 10k 动作分片处理与 20k 入队性能冒烟）。

### Known limitations (beta)

- 市场/组织/订单的操作型 GUI（除收货箱、站台灯三槽与只读总览外）尚未完成。
- Create 蛙港/包裹端口端到端实测与包裹内容映射、FTB Teams 真实环境验证、完整游戏内验收尚未完成。
- 0.4.0 正式版、发布材料与站外上传尚未进行；本版本仅构建于工作区。

## 0.3.16 — 2026-12-19

### Fixed — decorative passenger villagers remained after a loaded train was dismantled
- `SeatNpcs` spawned decorative villagers as `CarriageContraptionEntity` passengers; when a train was dismantled the carriage entity disappeared without `SeatNpcs.sync` running, leaving the villagers behind in the world.
- Every decorative passenger now stores its train UUID (`create_village_transit_train` on its persistent data).
- When `TrainTracker` detects a vanished/dismantled train it discards all decorative passengers belonging to that train (`SeatNpcs.discardForTrain`).
- Added a once-per-second orphan sweep (`VillageTransitService` → `SeatNpcs.discardOrphans` on each loaded level): any tagged decorative passenger whose vehicle is missing/removed, no longer a `CarriageContraptionEntity`, or whose `trainId` is no longer in `Create.RAILWAYS.trains` is discarded. This also cleans up stray entities already left behind by older builds when their chunk loads.
## 0.3.15 — 2026-12-18 · 首个正式版（First stable release of the 0.3 line）

这是 `v0.3.x` 系列经过 0.3.0-beta～0.3.14-beta 迭代后的第一个正式版本（版本号与 jar 不再带 `-beta` 后缀）。**客户端与服务端都需要更新**。

### 核心内容
- 村庄站点、站台灯、旅客生成/目的/耐心/报酬/防刷体系；站台灯↔村庄站点与站台灯↔列车站点/对接连接器距离独立（默认各 64 格）。
- 列车客运：旅客座、封装餐食、配发站/置物台/保险库、到站结算、改签/取消与列车拆解行为。
- 航空/物理结构（可选前置 Create: Aeronautics / Sable）：对接连接器、结构座椅与置物台、旅客运输、航空/地面载具分类（最高离地 >30 格为 aircraft）、名牌主人/乘客分成、速度奖励、路线疲劳与独立小时上限；站台灯/红石「卸下乘客」动作在连接器真正断开前暂停该结构上客。
- 餐饮联动：原版食物、药水/碗装/蜂蜜/牛奶/蛋糕，Farmer's Delight 食物与新增饮品（牛奶瓶、西瓜汁、热可可）、Kaleidoscope Cookery、Kaleidoscope Tavern 酒瓶/酒杯（39 种）、Let's Do Vinery 酒类与食物；未知食物默认黑名单 `cvtransit:food_blacklist`。
- 餐补按旅客实际路径距离计算全额份数（默认 `catering.fullMealSpeed = 28` 格/秒、喂食间隔 200 tick = 每 280 格 1 份全额），超出部分按 `catering.overAllowanceRatio`（默认 0.5）折算；移除旧的固定 3 份限制。
- 默认支付上限放宽：`reward.maxPayoutPerArrival = 50000`、`reward.hourlyCapPerStation = 300000`、`aeronautics.hourlyCapPerStructure = 200000`。
- 食物容器返还进入列车/结构储物或普通容器（不再进入食物置物台/配发站），旧存档中误放的非食物物品会在下一次喂食时自动移出；配发站装食物前会自动整理保险库，把分散的空玻璃瓶/碗等合并成堆叠，新返还容器也会直接并入已有堆叠。

### 已知限制
- 航空/物理结构玩法需要可选前置 Create: Aeronautics 与其前置 Sable；列车玩法需要 Create 6.0.10+ 与 NeoForge 21.1+（Minecraft 1.21.1）。
- 部分第三方饮品/食物没有原版 FOOD 组件或不可食用实体（如无 FOOD 组件且非饮品类的方块），不在本 Mod 餐饮支持范围内；可用数据包标签 `cvtransit:food_blacklist` 进一步排除。
- 开发用调试附属 `create_village_transit_debug`（`/cvdebug`）不随正式版发布。
- 正式版尚未经过完整公开多人服务器长测；首次使用建议备份存档与配置。
## 0.3.14-beta — 2026-12-18

### Added — auto-stack returned containers in item vaults when a food dispenser loads
- `FoodDispensing` now consolidates identical stackable items (empty glass bottles, bowls, buckets, Tavern empty bottles/glassware, ...) stored as separate one-per-slot stacks in Create item vaults whenever a food dispenser is about to load food:
  - train vaults (`ItemVaultMountedStorage`) — at the start of train dispensing;
  - structure vaults (`ItemVaultBlockEntity` controllers) — at the start of connector dispensing.
- Log: `[CONVERT] stack: merged N item(s) in item vaults` / `stack: merged N item(s) in structure item vaults`.
- `ContainerReturn.insertIntoVault` now merges returned containers into existing partial stacks first (simulate insert on each slot), so new returned bottles/bowls stack immediately instead of occupying one slot each.
- Verified 0.3.13 redstone hold from logs: `21:02:19` redstone disembark suspended boarding (`removed 7 waiting 7`), no `boarding while docked` until `21:02:24 boarding hold cleared: connector disconnected`, then `21:02:30` re-docked and boarded 7 normally.
## 0.3.13-beta — 2026-12-18

### Fixed — disembark hold was still cleared too early
- The 0.3.12 hold could be cleared by a transient non-LOCKED connector state even though the connector still held the structure, and `AviationDocking`'s `SEEN` key included the connector state string, so a stale `pos:LOCKED` entry skipped the next arrival `handle()` after a reconnect. Logs after redstone activation showed `boarding suspended` at 20:47:14 followed by `boarding while docked: +3` at 20:47:29.
- `AviationDocking` now keys `SEEN` by lamp position only (state changes no longer leave stale entries), and clears `LampRecord.boardingSuppressedUntilUndock` only when the connector block is removed, the lamp is re-bound, or the connector has **no docked structure** anymore. Transient states while the same structure is still held keep the hold active.
- Added logs when the hold is actually cleared: `[aviation] boarding hold cleared: connector disconnected at lamp ...` / `connector removed at lamp ...`.
## 0.3.12-beta — 2026-12-18

### Changed — lamp disembark suspends docked boarding until connector unlocks
- Clicking the platform-lamp "disembark" action (or triggering it by redstone) for a docked structure now sets `LampRecord.boardingSuppressedUntilUndock`. While the docking connector stays locked, `AviationDocking` and `AviationArrival.boardWhileDocked` / arrival boarding do not board any new passengers onto that structure.
- The hold is cleared as soon as the connector unlocks/disconnects, is no longer a connector block, or the lamp is re-bound to another station/connector. The flag is persisted in the lamp record NBT so it survives a reload.
- Log: `[aviation] boarding suspended for structure <id> until its docking connector unlocks`.

### Verified from logs
- High-altitude test now settled correctly: `[aviation] payout class=aircraft total 343 owner Dev riders 0 (0)` and `[econ] credit owner 380df991 +343`; clearance-based classification (>30 blocks) works.
- Before this fix, clicking disembark at 20:39:27 (`removed 8 settled 5 waiting 3`) was immediately followed by `boarding while docked +3` at 20:39:28/33; with this change boarding stays blocked until the connector is disconnected.
## 0.3.11-beta — 2026-12-18

### Fixed — returned empty containers could be placed on food shelves
- `ContainerReturn.offer` previously preferred empty **food shelves** when returning meal containers from structure travellers/players, so empty glass bottles, buckets or Tavern empty bottles/glassware appeared on food shelves. Food shelves only accept supported food; returned containers now go to Create item vaults first, then other non-food containers, and are never inserted into food shelves or food dispensers.
- Defensive self-clean: when feeding rounds see a non-food item left on a structure/train food shelf (e.g. containers placed by an older build), they move it off the shelf into the pending-container queue and refill the shelf with real food instead of letting it block the shelf forever. Conversion log records `container: <item> -> removed from food shelf`.
- Verified train behaviour after 0.3.10: no `[aviation] structure <trainId> vanished` false releases occurred after restart; train passengers/boarding/transfer continued normally. Note: train `[meal]` logs with `straightDistance=0.0` and `paid=0` are passengers returning to their origin station (origin == arrival), so the anti-short-hop rule pays nothing even though `routeDistance` is large; this is expected fare-distance behaviour, not a new bug.
## 0.3.10-beta — 2026-12-18

### Fixed — aviation cleanup no longer ejects Create train passengers
- `AviationSeats.releaseMissing` previously treated **every** manifest missing from the Sable sub-level index as a vanished structure. A normal Create train manifest is never in that index, so 10 minutes after the last structure check the train's travellers were returned to the nearest village waiting list and their seats were cleared (observed twice as `[aviation] structure aada0551 vanished: returned 6 traveller(s) to the village waiting list`, where `aada0551` was actually the running train).
- `releaseMissing` now only processes manifests that contain sub-level (`KIND_SUB_LEVEL`) seats; train manifests are skipped. Releasing a truly vanished structure also clears that manifest's meal bookkeeping (`mealCount` / `mealBonus` / `mealValues` / `seatTravelDistance`).
- Aviation test notes: structure docking, boarding, shelf dispensing/feeding (`enchanted_golden_apple` value 34), transfer and unlinked-station disembark skip all logged normally. Payout was skipped because the structure had no claimed nameplate (`[aviation] payout skipped: structure has no claimed nameplate (gross 173)`), which is the expected `aeronautics.requireNameplateOwner = true` behaviour; set the Sable structure name equal to the player's name to enable owner/rider shares.
## 0.3.9-beta — 2026-12-18

Container return logging (beta). No gameplay behaviour change.

### Added
- Conversion log now records returned meal containers when travellers eat: `container: <item> -> train storage` / `-> dropped at station` (and `-> structure storage` / `-> dropped at station` for physical structures). Containers are queued per seat/trip, preserved across carriage recomposition, and returned at the next station stop into train/structure storage before falling back to dropping at the station.
- Verified from previous logs: dismantling with packaged food unseals all packaged items (`13 × unseal: cooked_beef -> normal`); Vinery wine/grape feeding scored 24/24/2; route-distance meal allowance produced `routeDistance=330.9, fullMeals=2, paid=246`.
## 0.3.8-beta — 2026-12-18

Drink compatibility update (beta). Both client and server should update.

### Added — Farmer's Delight drinks
- `farmersdelight:milk_bottle`, `farmersdelight:melon_juice` and `farmersdelight:hot_cocoa` are now recognized as supported drinks even though they have no vanilla FOOD component.
- They can be placed in the food dispenser / shelves and eaten normally; the drink's own `affectConsumer` effect is applied to the player and an empty glass bottle is returned.
- Their meal score is 0 (like vanilla milk bucket) because their value is purely code-driven (effect removal / healing); they still feed travellers and consume normally.

### Added — Kaleidoscope Tavern drinks
- All Kaleidoscope Tavern drink bottle/cocktail block items (`DrinkBlockItem`, `CocktailBlockItem`, `SignatureCocktailBlockItem`; 39 drinks including the 37 data-mapped drinks) are now recognized as supported alcoholic drinks.
- They can be placed in the food dispenser / shelves; containers come from the mod's own `getContainerItem` (`empty_bottle` / `empty_glassware`) and are returned after eating.
- Brewed drinks apply their effects through the Tavern's own `addDrinkEffect` hook when eaten from a shelf; their data-map effects (selected by the stack's brew level) are included in the meal score, and all Tavern drinks receive the alcohol floor (24) when no effects are present.
- Food dump now reports Tavern drinks as supported: `kaleidoscope_tavern` 43/157, `farmersdelight` 86/185 (759 items, 311 supported total).
## 0.3.7-beta — 2026-12-18

Lamp link distances & route-distance meal allowance (beta). Both client and server should update (new config keys, manifest NBT `SeatDistance`, settlement logic).

### Changed — independent platform lamp link distances
- Replaced the single `lamp.maxLinkDistance` (default 30) with two independent settings:
  - `lamp.maxVillageDistance` — maximum distance (blocks) between a platform lamp and its village station, default **64**;
  - `lamp.maxStationDistance` — maximum distance (blocks) between a platform lamp and a train station or docking connector, default **64**.
- Binding slot 0 validates against the village limit; slot 1 validates against the station/connector limit. Existing config files keep old keys unused; new keys are generated with default 64 on load.

### Fixed — full-value meal allowance now uses actual travelled route distance
- The distance-based meal allowance previously used the straight-line origin/destination distance. On a loop/curved railway (or two nearby stations on a long route) that gave 0 full-value portions even though the train actually travelled a long way, so every meal was reduced to the half-value ratio.
- Each occupied seat now accumulates the actual rail distance travelled while the train is moving (`SeatDistance` in the train manifest; preserved across carriage recomposition, ignored on teleport/reload jumps; legacy saves and aviation/physical structures fall back to the straight-line distance).
- The full-value portion count is computed from `max(straight-line distance, travelled route distance)`.
- Added a debug log line when transferring: `[meal] portions=… raw=… straightDistance=… routeDistance=… fullMeals=… overRatio=… paid=…`.
- Note: the test server's existing config still has `food.feedIntervalTicks = 100` (5 s feeding) and `reward.freeDistance = 0` from earlier fast-testing; the new meal math uses the actual config values. Production defaults remain 200 ticks (10 s) and 256 blocks.
## 0.3.6-beta — 2026-12-17

Catering allowance, payout caps & inspection update (beta). Both client and server should update (config keys, manifest NBT, settlement math).

### Changed — distance-based full-value meal allowance
- Removed the flat per-traveller cap `catering.mealsPerTravellerPerTrip` (previously only the first 3 portions paid out).
- Every meal portion is now recorded chronologically per seat (`MealValues` in the train manifest; preserved across carriage recomposition; legacy `MealBonus` saves fall back to one portion).
- Number of full-value portions = `floor(distance / (catering.fullMealSpeed * food.feedIntervalTicks / 20))`. Default `catering.fullMealSpeed = 28.0` blocks/s (Create's default unpowered train top speed) with a 200-tick feed interval gives 1 full portion per 280 blocks.
- Portions beyond that allowance are still recorded and paid at `catering.overAllowanceRatio` (default 0.5 = half value; range 0–1).
- Applied to train arrival settlement and aviation/physical-structure settlement per traveller using origin-to-destination distance; same-station returns from the forced disembark action still discard meal data without payout. Meal bonuses are still only paid on trips longer than the free distance.
- Raised default payout caps: `reward.maxPayoutPerArrival` 4000 → **50000**, `reward.hourlyCapPerStation` 6000 → **300000**, `aeronautics.hourlyCapPerStructure` 20000 → **200000**. Existing config files keep their current values; update them manually or reset those keys.
- Vinery zero-fill code-driven drinks without wine keywords (`eiswein`, `villagers_fright`, `jo_special_mixture`, `bottle_mojang_noir`, `creepers_crush`) are now detected as alcohol and receive the alcohol floor instead of scoring 0.

### Dev tooling (not shipped in the release jar)
- Debug addon bumped to **0.1.2**: `/cvdebug fooddump [namespace|substring]` writes `logs/cvdebug-food-dump.tsv` with all supported/integration food items (FOOD component data, effects, container/adapter/source, alcohol/quality flags, recipe complexity and full catering breakdown) and prints a per-namespace summary; fixed output path to the server's `logs` directory.
## 0.3.5-beta — 2026-12-17

Interaction & dismantle fixes (beta). Both client and server should update (client HUD text, server schedule action, additional mixins).

### Fixed
- **Dispenser binding cancel feedback**: switching off the Food Dispenser item now shows a red action-bar warning **"放置取消 / Placement cancelled"** while clearing the pending binding target.
- **Disembark Passengers schedule action**: if Create invokes the action while the train has no current station yet (the short window during arrival/departure), the action now waits and retries instead of being silently skipped and consumed. It runs once the train is actually stopped at a station; unlinked stations still do nothing and advance normally.
- **Train dismantle & packaged food**: unmounting a Create Item Vault now unseals every packaged stack before the inventory is applied back to the world vault; drops through `Block.popResource` / `popResourceFromFace` also unseal packaged stacks. Dismantling a train never leaves packaged food items in the world or in the restored vault — they become normal food.
## 0.3.4-beta — 2026-12-16

Balance/frequency tweak (beta).

### Changed
- Stopped-train boarding attempts now run **once every 5 seconds** (100 ticks) instead of every second. Arrival still boards waiting travellers immediately in the normal arrival pass; trains already parked when the world loads get their first periodic attempt 5 seconds later. Forced "Disembark Passengers" still suppresses periodic boarding at that station until departure.
## 0.3.3-beta — 2026-12-16

Interaction & passenger fixes (beta). Both client and server should update (client targeting/GUI, server boarding/profile; mixin additions).

### Fixed
- **Dispenser binding cancel**: switching the hotbar/main hand away from the Food Dispenser item now clears the pending binding target selection (HUD outline/line disappears) instead of staying in binding mode.
- **Food Dispenser GUI with food in hand**: any non-sneaking right-click on a Food Dispenser now opens the GUI regardless of the held item (including supported food). Food is inserted through the GUI slots; sneak + block item still places a block above.
- **Packaged food escaping through the portable storage interface**: added unsealing safety nets on NeoForge `CombinedInvWrapper.extractItem` and Create's `ItemHandlerWrapper.extractItem`, and unsealing now also applies to simulated extractions (silent, no conversion log spam). Packaged food taken out through the Portable Storage Interface / chutes / funnels / wrappers is returned as normal food.
- **Waiting travellers not boarding a parked train**: while a train is stopped at a linked active village station, waiting travellers now fill free seats once per second (also covers trains already parked on world load and travellers generated while the train waits). A forced "Disembark Passengers" action suppresses this periodic boarding at that station until the train departs.
## 0.3.2-beta — 2026-12-16

Bug-fix release (beta). Both client and server should update (creative tab items, GUI fix, train food dispensing fix).

### Fixed
- **Missing creative tab entries**: Food Shelf and all 16 Food Dispensers are now included in Create: Village Transit's creative tab.
- **Food Dispenser GUI confirm button**: the bottom-right checkmark is now Create's real `IconButton` (same position and icon as Create's package port screen); clicking it closes the GUI instead of being a dead background pixel.
- **Train not loading food from dispensers**: arrival food loading now binds the dispenser lookup to the actual **Create train station block position** (`lamp.trainStationPos`). It previously passed the village station position, so dispensers bound to the Create station never matched and food stayed in the dispenser.
- **Stopped-train food loading**: food dispensing also runs once per second while a train is stopped at a linked village station, so trains already parked on world load (or dispensers filled after arrival) load food without needing to leave and return.
## 0.3.1-beta — 2026-12-16

Trade station & coin update (beta). **Both client and server must update** (new recipes, GUI). The published `0.3.0-beta` (Catering Update) remains available on CurseForge/GitHub.

### Trade Station output coin dropdown
- Trade Station withdraw mode now has a dropdown in the GUI to select exactly one coin type to mint (7 coins, single selection). Powered stations mint only the selected coin, up to `economy.maxMintPerRefill` coins per refill tick, topping up matching stacks before using empty slots. Deposit mode still deposits every coin stored in the station.
- Changing the selection while powered in withdraw mode applies one refill immediately; the selected coin is saved in the block entity's NBT (`OutputCoin`, default Copper).
- GUI layout adjusted (taller panel, inventory shifted down) for the selector.

### Coin breaking recipes
- Added 6 shapeless crafting recipes: 1 higher coin → 10 of the next lower coin (Iron→Copper, Gold→Iron, Amethyst→Gold, Diamond→Amethyst, Emerald→Diamond, Netherite→Emerald). No reverse recipes.

### Fixes
- Trade station coin dropdown now renders above the inventory items (popup lifted to a higher GUI z, fully opaque background, underlying slot tooltips suppressed while open).
- Coin icons in the dropdown box and option rows are scaled to 75% so they stay inside the frame.

### Dev tooling (not shipped in the release jar)
- Debug-only addon `create_village_transit_debug` bumped to **0.1.1**: `/cvdebug config list|get|set|reset` edits any server config value at runtime (validated, saved, re-baked); test-env server start auto-sets `village.minStationSeparation=0` and `village.oneStationPerVillage=false` (any distance / multiple stations per village); existing `/cvdebug pack`, `packitem`, `unseal` unchanged.
## 0.3.0-beta — 2026-12-15

Catering update (beta). **Both client and server must update** (new blocks, items, data component, mixins).


### Dev tooling: debug-only addon for packaged-marker testing
- New separate debug-only addon module (`src/debugAddon`, task `debugAddonJar`, output `build/debug-addon/create_village_transit_debug-0.1.0.jar`). It is never part of the release jar; copy it into dev `mods` folders only.
- `/cvdebug pack`, `/cvdebug packitem <namespace:item>` and `/cvdebug unseal` create packaged-marker food stacks directly in the player's inventory and unseal them, so packaged display/rules can be tested without a train or vault. All production rules (FoodRegistry rejects packaged, extraction unseals, vault-only packaging) stay unchanged.


### Feature: "Disembark Passengers" schedule action & platform-lamp disembark
- New Create train schedule action `create_village_transit:disembark_passengers` ("Disembark Passengers" / "卸下乘客"; immediate action, no conditions). Registered in Create's `Schedule.INSTRUCTION_TYPES` on both client and server; appears in the schedule editor's "Add Action" list.
- Execution: at the station the train is currently stopped at (must be linked to a village station via a platform lamp), every NPC traveller on board gets off. Travellers whose origin is this very station step off back to its waiting list without payout (freshly boarded passengers are preserved); all other travellers are settled with the normal arrival rules (distance payout, route records, meal bonuses, owner credit, hourly limits). Player-occupied seats stay untouched. Unlinked/unknown stations or an empty train are a no-op (passengers remain). Containers owed are returned, seat NPCs resync immediately and the schedule advances immediately.
- Physical structures (Sable): same forced-disembark logic (`AviationArrival.disembarkAll`) using the existing aviation settlement. Triggered either by a new "Disembark Passengers" button in the platform lamp GUI (when the lamp is bound to a docking connector), or by activating the platform lamp with a redstone signal (rising edge, once per activation). Docked structures that are paused for passenger transfer, unbound lamps, unlocked connectors and structures without passengers are safe no-ops; the button shows a status message, redstone stays silent.
- Refactor: `ArrivalSettlement.settle(..., forceAll)` and `ArrivalPipeline.apply(..., forceAll, allowBoarding)` share the normal settlement path; pure rule helpers in `DisembarkRules`. New tests `DisembarkTest` cover the rules and all new localisation keys.


### Fix: shelf content sync when food is taken/eaten
- Taking (or eating) food from a shelf cleared the server block entity, but the client block entity was not reliably refreshed when the held item became empty, so the removed food stayed visible on the shelf and further clicks appeared to do nothing. The shelf now pushes an explicit `ShelfSyncPayload` (position + held stack, empty allowed) to all players tracking the chunk whenever `setHeld` changes, and the client block entity applies it directly.


### Fixes: shelf 2D item orientation, HUD hint keys, dispenser GUI with item in hand
- Food shelf rendering no longer applies Create's `upright_on_belt` tag to 2D sprites: Create's tag contains honey bottles/potions, which made DepotRenderer stand them upright and face the camera; the shelf keeps all non-GUI-3D sprites lying flat (bread, golden apple, honey bottle, ...), while real 3D models still render normally.
- Targeting HUD hints used `CreateLang.translate(...)`, which prefixes keys with `create.` and produced raw `create.message.create_village_transit.*` text; hints now use our own translation keys directly with the same coloured action-bar presentation.
- Food dispenser block now mirrors Create's postbox interaction: `useItemOn` only handles supported-food insertion (and sneak + block item for vanilla placement); everything else (empty hand, the dispenser item, any other held item) falls through to `useWithoutItem`, which opens the dispenser GUI. Right-clicking an existing dispenser with the dispenser item in hand opens its GUI instead of being treated as a placement attempt.


### v0.3 beta rework: textures, depot-like shelves, Create mailbox GUI & target binding
- Recolor build task now converts Create's palette-indexed depot_top to truecolour before editing; the shelf top frames are actually orange now. Postbox textures use UV/region masks: top/side/back hoops and flag pole turn orange, the small top centre square and the red flag pixels stay untouched (16 colours + closed faces, body colours preserved).
- Food shelf items reuse `DepotRenderer.renderItem`, so flat foods (bread etc.) lie flat on the shelf like on a depot.
- Shelf interaction: only the top face is a shelf interaction; side/bottom faces behave like a normal block (vanilla placement/use). Top face: empty-hand right-click takes the food back (Create depot behaviour), holding supported food places a portion after taking the existing one; non-food items are refused instead of letting vanilla place a block above; sneak + right-click top face keeps vanilla block placement. Same rules on train shelves.
- Food dispenser GUI now uses Create's own postbox window (`FROGPORT_BG`, `POSTBOX_HEADER`, `PLAYER_INVENTORY`), Create's 18-slot coordinates (2×9 at 27,9; player inventory at 38,108) and a read-only address field showing the bound target type and coordinates.
- Food dispenser interaction: empty hand opens the GUI, supported food is stored, any other item is refused (no more accidental block placement above); sneak + block item keeps vanilla placement; right-click dye/water recolouring removed.
- New binding flow mirroring Create's postbox: hit a connected Create train station or docking connector with the dispenser item to select/update the target (HUD hint + target/placement outlines + connection line, all using Create's Outliner/animation); then right-click a block surface to place the dispenser, or sneak + right-click to place it against the station/connector. A placement without a selected target (or out of range / target gone) is cancelled with a status hint. Range configurable via `catering.dispenserBindRange` (default 5). Old dispenser binding code (village-station based, sneak selection, old binding payload/NBT migration) removed.
- Item tag `create_village_transit:food_dispensers` + 16 dye recolour recipes (`c:dyes/*` + tag) + 15 Create `create:splashing` recipes (coloured dispenser → white dispenser).
- Packaged food hardening (option A): packaged food is refused by `FoodRegistry` everywhere (edible/placeable/feedable/dispensable only after unsealing); dispensing/refilling/extraction only touch Create item vaults; extraction through `ItemStackHandler#extractItem`, Create mounted storage wrappers (`WrapperMountedItemStorage`) or drops (`Containers.dropItemStack`) always unseals to the normal item.


### Fixes: 1.21.1 saturation semantics & recipe-complexity noise (0.3.0-beta update)
- Fixed eating: in 1.21.1 FoodProperties.saturation is already the saturation points (bread = 6.0); eating from a shelf now adds nutrition first and then that saturation directly (same clamp as vanilla) instead of passing it as a modifier to FoodData.eat(int, float) (which multiplied it again).
- Fixed meal fill calculation: fill = nutrition + saturation points (no extra x2), so bread is 5 + 6 = 11 instead of 65.
- Recipe complexity ignores storage-unpacking recipes (hay block -> 9 wheat, log -> planks) and plain storage-block recipes are not used as ingredient recipes, so raw ingredients no longer inflate cooked foods.

### Fixes: postbox-sized dispenser storage & log defaults (0.3.0-beta update)
- Food dispenser storage is now 18 slots (same capacity as Create's postbox) instead of 9; the GUI shows 2 rows of 9 slots.
- debug.separateCateringLogFile now defaults to false: enabled catering records go to latest.log. Set it to true to write them to the separate file (debug.cateringLogFileName) instead — records are then no longer duplicated into latest.log.

### Configurable catering, debug records & dedicated log (0.3.0-beta update)
- Recipe-complexity tuning, alcohol word/quality tables, the whole effect weight table and the alcohol quality multiplier are now server config options (`catering.*`).
- New debug section (`debug.*`): `logCateringFeeding`, `logCateringRefill`, `logCateringConversion` (feeding records, shelf refill records, food conversion records), plus `separateCateringLogFile` / `cateringLogFileName`.
- Enabled records are written to a dedicated UTF-8 log file in the game's `logs` folder (default `logs/create_village_transit.log`), independent of `latest.log`, with a session header written on server start and flushed on server stop.


### Train recomposition & immediate shelf refill
- Per-carriage manifest data (travellers, shelf layout/contents, meal bonus/count, seat layout, pending containers) is now attached to the carriage itself: when trains are edited or recomposed (including Steam 'n' Rails' train coupler split/combine, which create new train ids and reorder carriages), the data follows each carriage to its new train and index instead of being lost or penalised as a dismantle.
- Eating from a food shelf (by a player on a moving train or on a physical structure) immediately refills that shelf from packaged food in the vehicle's item vaults; train feeding rounds also refill shelves right after feeding instead of waiting for the next station arrival.

### Catering balance (0.3.0-beta update)

- Feeding rounds: each food shelf feeds at most one traveller per round and each traveller eats/drinks at most
  one portion per round (fair rotation: same carriage first, then fewest meals served); extra shelves wait.
- Meal value = fill part (nutrition + restored saturation, capped) x recipe-complexity multiplier x alcohol
  quality multiplier + effect part:
  - fill: `min(fillCap, fill * fillUnit)` (defaults: 1.0 / 24) — plain high-hunger food cannot beat delicate food;
  - effects: per-effect weights (per 30 s unit, amplifier and probability aware, instant effects per level,
    negative for harmful effects, truncated at 240 s, summed cap 20); overrides via `catering.effectWeightOverrides`;
  - recipe complexity: recursive recipe-graph estimate (processing steps by recipe type, ingredient count,
    intermediate dishes, placeable feast servings divided per portion), multiplier `1 + 0.15 * min(complexity, 4)`;
  - alcohol quality: Kaleidoscope `QualityUtils` tiers and Vinery `WineYearComponent` ageing, multiplier up to 2x;
  - alcohol floor: alcoholic drinks never score below `catering.alcoholFloor` (default 24) even with bad effects.
- Payout: at most `catering.mealsPerTravellerPerTrip` (default 3) portions per traveller per trip pay out;
  further meals are still eaten but give nothing; absolute cap `catering.maxMealValue` (default 60).
- Debug: `/cvtransit foodscore` prints the breakdown for the item in the main hand.


### Food shelf (create_village_transit:food_shelf)
- Block + block entity holding one non-stackable food portion; renders the food on top.
- Model based on Create's depot, top texture derived from Create's own `depot_top.png` at build time (orange-yellow frame); recipe: `create:depot` + `minecraft:bread` (shapeless).
- Behaves like a plain depot in the world (place/take); on trains and Sable physical structures it can be eaten from (right-click), drops its food when broken, supports Create wrench pickup.
- Structure registration (`BY_STRUCTURE`) and train shelf layout in `TrainManifest` (`ShelfLayout` / `Shelves`).

### Food dispenser (create_village_transit:<colour>_food_dispenser, 16 colours)
- Recoloured Create postbox texture (black frame / flag pole -> orange-yellow, derived at build time); recipe: matching `<colour>_postbox` + `minecraft:bread`; dye / water bucket recolour.
- 18-slot restricted storage, same capacity as Create's postbox (supported, non-packaged, non-stackable foods only); GUI shows 2 rows of 9.
- Create-postbox-style target selection binding: click the dispenser with an empty hand, then click a train station or a docking connector.
- Dispenses at train arrival (station-bound) and while docked at a connector (physical structure): fills shelves first, then packs the rest into item vaults.

### Packaging
- `create_village_transit:packaged` data component + `MAX_STACK_SIZE=1` + `CUSTOM_NAME` "Packaged <food>"; unsealed automatically when extracted from any `ItemStackHandler` or dropped by `Containers`.

### Travellers
- Every 10 s while travelling each food shelf feeds one traveller; meal score (placeholder: nutrition + 2*saturation + 4*effect count) is added to the arrival payout; containers are returned to the train storage or dropped at the station.

### Food support
- Vanilla (incl. potions, suspicious stew, honey, milk, cake), Farmer's Delight and addons (placeable feasts resolve to their serving item), Kaleidoscope, Vinery, Create: Food, Create Central Kitchen.
- Blacklist tag `#cvtransit:food_blacklist` (default: `artifacts:eternal_steak`).

## 0.2.68 — 2026-12-14

### Changed (maintenance release, server-only update compatible)

- **Server-only update**: no network payload, registry entry, command or client class changed. A 0.2.67 client can
  connect to a 0.2.68 server without updating the mod.
- Removed the per-tick `AviationSeats.follow` pass and the dead sub-level villager spawn/clear code; travellers are drawn
  by the seat block entity.
- `SableBridge` caches every reflective lookup once at init (no more `Class.forName` / `getMethod` per call).
- New `SubLevelIndex`: one structure enumeration per level per tick, shared by docking, seats, split watch, clearance
  sampling and rider detection (also removes the O(n) `find` scans).
- Unified all aviation timers on game ticks (speed bonus, hourly cap, route fatigue, vanished-structure grace, inherited
  name expiry); hourly cap window is 72 000 ticks.
- Static state maps (`SeatBlockEntity.BY_STRUCTURE`, `AviationTrack`, `AviationEconomy`, `AviationSeats.MISSING_SINCE`,
  route fatigue) are pruned periodically for structures that no longer exist.
- Paused passenger mode is persisted in world data (`PausedStructures`) and survives restarts.
- Split/merge watch re-baselines after a period with no players online instead of reporting a false split/merge.
- Offline nameplate owners are resolved through the persisted wallet name directory first (works for third-party
  Yggdrasil accounts), then the profile cache.
- Economy decision maths extracted to `AviationRules` and covered by 8 new unit tests (31 tests total).
- Removed unused config key `aeronautics.villagersInPlotSpace`; `seatrescan` command simplified.

## 0.2.67 — 2026-12-05

### Fixed

- **Log spam**: the sub-level container probe printed `[sable] container=… size=…` at INFO on every lookup (several times
  per second), flooding the console. It is now DEBUG, and the split watcher skips its snapshot entirely while no player is
  online.

## 0.2.66 — 2026-12-05  (beta freeze)

### Fixed / Finalised

- Beta freeze: no further feature work on the aviation line; only bug fixes from here on.
- Dead seat-spawn call sites are inert (the method returns immediately while `aeronautics.spawnSeatVillagers` is false);
  they are documented in `ARCHIVE.md` instead of being deleted at freeze time, to keep the release diff reviewable.
- Release notes for the beta are published as `release-materials/RELEASE-0.2.66.md`.

## 0.2.65 — 2026-12-05

### Added

- **Softer route fatigue for aviation**: the shared route fatigue now applies at
  `aeronautics.routeFatigueScale` (default **0.4**, trains use 1.0), so repeated identical flights lose value more gently
  than the same route by rail. Every arrival registers the route, which is what makes the effect accumulate.

## 0.2.64 — 2026-12-05

### Changed (balance defaults)

- `classification.groundPremium` default **1.25**: cars, boats and ground-effect craft get a real bonus so they are not
  strictly worse than trains and aircraft.
- `aeronautics.hourlyCapPerStructure` default **20000** instead of unlimited, which closes the "shuttle between two
  adjacent stations" money loop. No riders on board still pays the owner 100%, by design: automated routes are the point.

### Improved

- The wallet name directory is persisted in the world data, so `/cvtransit wallet <name>` also resolves offline players
  after a restart (it used to be rebuilt only by logins and credits).
- Dropped the per-tick seat villager follow pass; travellers are drawn by the seat block entity, so nothing needs to
  follow anything.

## 0.2.63 — 2026-12-05

### Changed

- Payout log lines read `[aviation] payout class=ground|aircraft total … owner … riders …` so the vehicle class is
  visible at a glance.

## 0.2.62 — 2026-12-05

### Removed

- Retired the snapshot rendering channel (`structure_seats` payload, client cache, level-stage renderer) and the server
  sync pass that fed it. Travellers are drawn by `SeatBlockEntityRenderer` only, so the network cost and the duplicated
  rendering path are gone. Documented in `ARCHIVE.md`.

## 0.2.61 — 2026-12-05

### Added

- **Vehicle class detection**: while travelling between stations each structure samples how high it sits above the nearest
  supporting block (fluids count as support). At or below `classification.aircraftThreshold` (default 30) it is a
  car/boat/ground-effect vehicle and earns `classification.groundPremium` (default 1.0, no speed bonus); above it it is an
  aircraft and earns the aviation premium plus the speed bonus. Arrivals log
  `[aviation] class=aircraft|ground clearance=… (threshold …)`.
- `ARCHIVE.md` documents every retired implementation and why it was replaced.

## 0.2.60 — 2026-12-05

### Fixed

- **Leftover invisible hitboxes**: with `aeronautics.spawnSeatVillagers = false` every legacy seat villager entity is now
  discarded instead of being kept for a traveller that is drawn by the seat block entity. Train seat villagers are
  untouched (they carry no structure tag).

## 0.2.59 — 2026-12-05

### Added

- **Travellers are drawn by the seat itself** (`SeatBlockEntityRenderer`): the seat block entity stores the passenger's
  appearance (synced through the normal block entity update packet) and a client renderer draws a villager model in the
  seat's own coordinate space. Because it renders where the seat is, it moves with the structure natively — no entity, no
  following, no lag, and nothing that can be killed or counted by the village census.
- The old snapshot-based client renderer is retired (kept but disabled).

## 0.2.58 — 2026-12-05

### Fixed

- **Seat snapshots are sent four times per second** (was once), and the client now eases each drawn villager toward the
  newest position every tick instead of snapping — dragging a structure shows continuous motion.
- **Heads no longer shake**: the rendered villager gets a fixed yaw, head yaw and body rotation each frame.

## 0.2.57 — 2026-12-05

### Added

- **Client-side seat rendering**: the server pushes `structure_seats` snapshots and the client draws the travellers with
  `EntityRenderDispatcher` at the same pose the hull is drawn with, so passengers follow a dragged structure without
  lag. Controlled by `aesthetics.renderStructureVillagers`.
- `aeronautics.spawnSeatVillagers` (default **off**): real villager entities on sub-level seats are no longer needed and
  only kept for compatibility with packs that want them.

### Compatibility notes

- Existing worlds keep working: the ledger is add-only (`DataVersion = 1`), missing keys read as defaults, and unknown
  keys are ignored on load. NeoForge appends new config entries to an existing file instead of rewriting it.

## 0.2.56 — 2026-12-05

### Added (work in progress)

- Network payload `structure_seats` and the client-side `ClientSeatCache`, the transport layer for the upcoming
  client-side seat renderer. Nothing draws yet; the sender and renderer land in the next step.

## 0.2.55 — 2026-12-05

### Added

- **Wallet directory (name → uuid)**: wallets are keyed by uuid and the directory is filled from real logins and from
  every credit, so `/cvtransit wallet <name>` resolves players on online-mode, offline-mode and multi-source servers
  (AkiYggdrasil: Mojang + LittleSkin in one server).
- **Client-only rendering switch**: `aesthetics.renderStructureVillagers` (default on) and
  `aesthetics.renderSeatedVillagerModel`, registered as a CLIENT config so a dedicated server never loads them.

## 0.2.54 — 2026-12-05

### Fixed

- **No more trailing villagers while a structure is dragged**: any detected motion hides its seat villagers for
  800 ms after the structure last moved, so they simply reappear on the seats once it settles instead of chasing the
  server pose (which always lags the client's prediction).

## 0.2.53 — 2026-12-05

### Added / Fixed

- **Seat villagers can ride with the structure**: `aeronautics.villagersInPlotSpace` (default on) spawns them in plot
  space so Sable transforms them together with the hull. If Sable does not take the entity, it is moved back to world
  space and the per-tick follow takes over, so the old behaviour is the automatic fallback.
- `/cvtransit patience <0-10>` lowers every onboard traveller's patience, which makes them alight at the next stop —
  the missing piece for verifying an alighting payout.

## 0.2.52 — 2026-12-05

### Fixed

- **Travellers were released to the village while the structure was merely unloaded** (server restart, nobody nearby):
  the "vanished structure" timer no longer runs when no player is online, and the grace period is ten minutes instead
  of one, so a reload cannot be mistaken for a destroyed vehicle.

## 0.2.51 — 2026-12-05

### Fixed

- **Villagers no longer streak through the sky while a structure is dragged**: when the seat moves more than two
  blocks between ticks the villager is hidden (the server pose lags the client prediction) and becomes visible
  again once the structure settles.
- Payouts log `[aviation] riders check: seats=N found=M` so a missing rider share can be diagnosed from the log.

## 0.2.50 — 2026-12-05

### Fixed

- **Rider share was never paid**: a player sitting on the structure reports plot coordinates, so the distance test
  against world-space seats never matched and every payout went 100% to the owner. Both coordinate spaces are
  compared now, so `riders=N` and the 60/40 split work as designed.
- **Villagers follow every tick with interpolated movement** (`setPos` + matching delta + `hurtMarked`) instead of
  stepping every other tick, which removed the visible lag and the "running through the sky" artefact.

## 0.2.49 — 2026-12-05

### Fixed

- **Decorative villagers follow a structure while it is being pushed around**: they are ordinary world entities, so
  Sable does not carry them. A per-odd-tick pass now teleports each seat villager onto its (pose-mapped) seat, which
  removes the "stays behind, then snaps once" behaviour. Sub-level lookups are cached per pass to keep it cheap.

## 0.2.48 — 2026-12-05

### Fixed

- **Train seat villagers disappeared**: the aerial orphan purge treated any tagged villager without a structure id
  as stale, which matched every Create train passenger. Villagers without a structure tag are now left to the
  train reconciler.

## 0.2.47 — 2026-12-05

### Added (P5)

- Merges are reported as `[merge] appeared=1 vanished=N` and every structure id records when it was first seen,
  which is what the "older name wins" rule needs when two named structures are joined.

## 0.2.46 — 2026-12-05

### Added (P5)

- **Passenger mode per structure**: `/cvtransit passengers <list|pause|resume|clear>`.
  `pause` stops boarding and alighting (useful while rebuilding), `resume` restores it, and `clear` sends every
  traveller back to the nearest village waiting list with no penalty and no payout.

## 0.2.45 — 2026-12-05

### Added (P5)

- **Main-half election and nameplate inheritance**: `aeronautics.split.mainRule`
  (`KEEP_UUID → HAS_NAME → MORE_BLOCKS → HAS_CONNECTOR → ORIGIN_ORDER`) decides which half keeps the name, and
  `aeronautics.split.inheritNameMinutes` (default 5) lets the other halves show the old name temporarily before
  it is cleared. Logged as `[split] <id> main=… name=… inherited=N`.

## 0.2.44 — 2026-12-05

### Added (P5)

- **Split / merge detection**: Sable has no split event and hands out fresh structure ids, so the live id set is
  snapshotted every second. When ids disappear while new ones appear, travellers are transferred to the new
  structure wherever their seat positions still exist, and anything unplaceable returns to the nearest village
  waiting list. Nothing is duplicated or lost; logged as
  `[split] appeared=N vanished=M` and `[split] <id> -> transferred=X returned=Y`.

## 0.2.43 — 2026-12-05

### Added

- **Full-cycle speed bonus is live**: the payout multiplies by `1 + aerial speedFactor` computed from the time
  between undock and the next arrival (`aeronautics.speedBonus`, default 0.6), and logs
  `[aviation] speed bonus x1.23 over 1200 blocks` when it applies.
- **Vanished structures release their travellers**: if a structure id disappears (split, merged away, deleted)
  for more than a minute, the travellers it carried return to the waiting list of the nearest lamp village
  instead of being stranded (`[aviation] structure … vanished: returned N traveller(s) …`).

## 0.2.42 — 2026-12-05

### Fixed

- **Orphan seat villagers are removed**: any decorative villager near a player whose seat no longer carries a
  traveller (dropped, broken or mis-placed) is discarded within two seconds, which clears floating villagers
  left over from earlier builds and stops the "traveller is no longer here" message on a stale one.

## 0.2.41 — 2026-12-05

### Changed

- `/cvtransit diag` also lists every seat villager with its world position and the seat position it carries,
  which makes a floating villager traceable to a specific coordinate mismatch.

## 0.2.40 — 2026-12-05

### Fixed

- **Lamp connector binding now survives restarts**: `LampRecord.load` read `ConnPos` inside the
  `StationDim` branch, so a lamp bound only to a docking connector lost that binding on every reload and
  the docked-structure pipeline never ran.

## 0.2.39 — 2026-12-05

### Fixed

- **Decorative villagers can no longer be damaged** by any source: `LivingIncomingDamageEvent` is cancelled
  for every tagged seat villager, so players, explosions or environment cannot remove them (the traveller
  they represent lives in the manifest regardless).
- The sub-level container probe logs at DEBUG instead of INFO, so the server log stays readable.

## 0.2.38 — 2026-12-05

### Fixed

- **Travellers parked on seats that no longer exist** (broken or replaced seats) produced villagers standing in
  empty space and kept real seats empty. The reconciler now drops any manifest seat position that is not in
  the live registry (`[aviation] dropped N traveller(s) …`), which frees the slot for the next boarding pass.

## 0.2.37 — 2026-12-05

### Added / Fixed

- Seat world positions are now resolved by picking whichever candidate (raw plot position or the pose
  mapping) lies closer to a nearby player, because a seat block entity can report either space and one
  guess is always wrong. This is what put villagers in the void.
- Seat occupancy lookup also tries the block entity's own position, so a traveller cannot be "missing"
  while the seat is occupied.
- Decorative villagers are healed and remain invulnerable after spawning.
- `/cvtransit diag` prints registry seats, their resolved world positions and the manifest seat keys.

## 0.2.36 — 2026-12-05

### Fixed

- **Seats placed after assembly now join the registry**: containment cannot resolve a block inside a plot,
  so registration falls back to "which plot owns this chunk" (`structureAt`), and only accepts the answer
  when exactly one structure claims it. Empty seats therefore become available for boarding instead of
  being invisible to the manifest.

## 0.2.35 — 2026-12-05

### Fixed

- **Villagers are reconciled from the manifest**, not only from the seat registry: a seat that never
  registered itself (for example one placed after the structure was assembled) still shows its traveller
  within two seconds, because occupancy is read from the manifest and positioned through `toWorld`.

## 0.2.34 — 2026-12-05

### Changed

- `/cvtransit seatrescan` now also reports `onboard=N` next to the seat and traveller counts, which makes
  "seat registered but empty" distinguishable from "no waiting travellers".

## 0.2.33 — 2026-12-05

### Added

- **Boarding continues while docked**: every five seconds a docked structure tops up empty seats from the
  village's waiting list, so a seat placed (or freed) after arrival is filled without another trip.
  Logged as `[aviation] boarding while docked: +N onboard M waiting W`.

## 0.2.32 — 2026-12-05

### Changed

- Aviation payouts log every wallet credit (`[econ] credit owner/rider …`) so the owner/riders split can be
  verified from the log instead of inferring it from wallet reads.

## 0.2.31 — 2026-12-05

### Fixed

- **Breaking a seat now frees it**: the block entity removes the manifest entry, discards its decorative
  villager and marks the data dirty — but only when the block is really gone, because `setRemoved` also
  runs on chunk unload where the traveller must survive. Placing a new seat at the same spot therefore
  starts empty instead of showing the previous traveller.

## 0.2.30 — 2026-12-05

### Added / Fixed

- **Seat villagers are reconciled every two seconds** instead of only while a structure is docked, so a
  seat placed or occupied while the vehicle sits still immediately gets its villager.
- `/cvtransit wallet <player>` prints a wallet balance through the profile cache, which makes payouts
  verifiable for offline nameplate owners.
- Riders on a structure are detected by seat proximity when Sable's containment lookup returns nothing,
  so the owner/riders split works for players standing on a plot.

## 0.2.29 — 2026-12-05

### Fixed

- `/cvtransit payouttest <distance>` now places the synthetic travellers at the requested distance instead
  of at the player's own position, so the command actually exercises the payout instead of returning 0.

## 0.2.28 — 2026-12-05

### Fixed

- Existing seat villagers are **repositioned onto their seat** instead of being left where an earlier
  version parked them, so every occupied seat shows exactly one villager at the right block.

## 0.2.27 — 2026-12-05

### Fixed

- **Only every second seat showed a villager**: the dedupe test asked "is any seat villager within 1.2 blocks",
  and adjacent seats are one block apart, so half the seats were skipped. Villagers are now matched by
  their structure id + seat position, and each spawn logs `[aviation] npc spawned seat … at x, y, z`.

## 0.2.26 — 2026-12-05

### Fixed

- **Occupied seats are refused again**: Create handles seats in `useItemOn`, not `useWithoutItem`, so the
  previous guard never ran. The check now sits at the top of `useItemOn` and keeps dyeing intact.
- `/cvtransit payouttest &lt;distance&gt;` exercises the aviation payout (premium, nameplate split, hourly
  cap) without moving a vehicle, which the test structure cannot do.

## 0.2.25 — 2026-12-05

### Fixed

- **World conversion now matches Sable's pose**: `Pose3d` exposes `position/orientation/rotationPoint/scale`
  rather than `transformPosition`, so villagers were spawned at plot coordinates. The conversion applies
  pivot, scale and rotation, and villagers now stand on their seat.
- **Stray seat villagers** are purged and reconciled by `/cvtransit seatrescan`, which reports
  `travellers=` and `cleared=/purged=` counts.
- **Occupied seats refuse sitting** again: the seat's structure id is resolved lazily when a seat placed
  before this feature is asked about.

## 0.2.24 — 2026-12-05

### Fixed

- **Plot vs world coordinates**: decorative villagers were spawned at plot coordinates (millions of
  blocks away). `SableBridge.toWorld` now converts a seat position through `logicalPose()`, so
  villagers appear on the seat and are cleared when the traveller leaves.
- **Seat occupation check** now uses the structure id stored on the seat's own block entity instead of
  a containment lookup that cannot resolve plot positions, so an occupied seat refuses sitting.
- **Villager details**: the styled villager carries its structure id and plot position, so clicking it
  shows the traveller instead of "no longer here".
- **Connector binding survives restarts**: `dockbind` marks the data dirty, which it previously did not.

## 0.2.23 — 2026-12-05

### Added

- **Seat rules on physical structures**: right-clicking an occupied sub-level seat is refused with the
  same message as trains, and the traveller's details are printed to chat (the v0.1.17 behaviour).
- **Decorative villagers on sub-level seats**: a docked structure now keeps one inert villager per
  occupied seat, dressed by the traveller's purpose, and reconciles them every second while docked.

## 0.2.22 — 2026-12-05

### Added

- `/cvtransit seatrescan`: walks a 49x49x49 cube of block entities around the player and asks every
  passenger seat to re-register its structure, then reports `seats seen` and the number of structures
  in the registry. Reads block entities only, never plot blocks, so it is safe on dedicated servers.

## 0.2.21 — 2026-12-05

### Added

- **Seat block entity registry**: every `passenger_seat_*` now carries a tiny `SeatBlockEntity` that
  asks Sable which structure contains it and records `structureId -> seat positions`. Seat lists are
  read from that registry (O(1), no plot block access), which removes the crash surface entirely.
  `ModBlocks.seat(DyeColor)` is exposed for the registration and for addons.

## 0.2.20 — 2026-12-05

### Changed

- **Plot block scanning is disabled.** Reading blocks inside a Sable plot crashed dedicated servers
  (`ArrayIndexOutOfBoundsException` during chunk generation) even with the chunk-ownership filter and
  the time budget. `/cvtransit sable` now reports structures and nameplates only; seat detection will
  move to a BlockEntity registry so nothing ever reads plot chunks.

## 0.2.19 — 2026-12-05

### Changed

- Seat scans are cached per structure for 60 seconds, so the expensive (and historically crash-prone)
  plot walk runs at most once per minute per structure instead of on every docking and every command.

## 0.2.18 — 2026-12-05

### Fixed

- **Seat scan crashed the server on unallocated plot chunks**: reading a block outside the plot's own
  chunks made Sable generate a chunk with a wildly out-of-range index
  (`ArrayIndexOutOfBoundsException: Index -16776911`). The scan now asks `LevelPlot#contains(ChunkPos)`
  first (cached per chunk) and never touches a chunk the plot does not own, keeping the 20 ms budget.

## 0.2.17 — 2026-12-05

### Fixed

- **`/cvtransit sable` could freeze the server**: the plot scan walked a 33x33x33 cube through the
  embedded level and each lookup was expensive, blocking the server thread long enough to time out
  every player. The scan is now capped at a 21x21x21 cube and a hard 20 ms budget, and logs when the
  budget is hit.

## 0.2.16 — 2026-12-05

### Fixed

- **Seat scan reads the plot's own level**: assembled blocks do not live in the main level's chunks, so
  `level.getBlockState` always saw air. The scan now goes through
  `LevelPlot.getEmbeddedLevelAccessor()` (a real `BlockGetter`), walks a 33x33x33 cube around the plot
  centre and logs `[sable] plot scan centre … radius … -> seats N` for verification.

## 0.2.15 — 2026-12-05

### Fixed

- **Seat scan walked the wrong chunks**: plot chunk bounds span the entire plot region (millions of
  chunks) and are already absolute, so adding the origin and starting at the minimum scanned empty
  space. The scan now centres on `getCenterBlock()` and covers a 17x17 chunk window (320 chunk budget),
  which matches a vehicle-sized structure.

## 0.2.14 — 2026-12-05

### Fixed

- **Plot scan used local chunk coordinates**: `getChunkMin/getChunkMax` are relative to the plot origin,
  so the scan looked at the wrong chunks and always reported `seats=0`. The origin (`plotPos`) is now
  added, and the chosen range is logged as `[sable] scanning plot origin … chunks …` for verification.
- **Offline nameplate owners are paid**: the owner is resolved by name via the server profile cache
  when they are not online, so their share still lands in their wallet; if no player is on the
  structure the whole payout goes to the owner.

## 0.2.13 — 2026-12-05

### Added (P4)

- `aeronautics.hourlyCapPerStructure` (default 0 = unlimited): an aviation payout cap with its own
  rolling hour window per physical structure, completely independent from the train station cap.

## 0.2.12 — 2026-12-05

### Added (P4 groundwork)

- **Aviation payouts**: alighting travellers pay out with no route fatigue, a configurable premium
  (`aeronautics.premium`, default 1.5) and an independent short-trip dead zone
  (`aeronautics.freeDistance`, default 256).
- **Nameplate split**: `aeronautics.ownerShare` (default 0.6) goes to the player whose name matches the
  structure's nameplate, the rest is shared by players standing on the structure. Unnamed structures
  skip the payout (`aeronautics.requireNameplateOwner`) and log why.

## 0.2.11 — 2026-12-05

### Added (P3)

- **Boarding and alighting on docked structures**: when a lamp-bound connector reaches `LOCKED`, the
  structure's plot is scanned for our seats, travellers with exhausted patience or a matching purpose
  get off, and waiting villagers fill the empty seats (seat keys use `kind = SUB_LEVEL`, so they never
  collide with train seats). Logged as
  `[aviation] transfer structure … -> alighted … boarded … onboard … waiting …`.

## 0.2.10 — 2026-12-05

### Added (P3)

- **Seat scanning in plot space**: blocks of an assembled structure live in its `LevelPlot`, so world
  coordinates never find them. `SableBridge.scanSeats` walks the plot's own chunks, skips empty
  sections and collects our passenger seats (bounded to 256 chunks).
- `/cvtransit sable` now reports `seats=N` per structure alongside id and nameplate.

## 0.2.9 — 2026-12-04

### Fixed

- Lamp GUI: the docking line no longer overlaps the status line (status moved down), and a successful
  binding of a village station, train station or docking connector now shows a short action-bar
  confirmation instead of staying silent.

## 0.2.8 — 2026-12-04

### Fixed

- Lamp GUI: a bound docking connector now shows its icon and coordinates without overlapping the
  hint text, and a lamp holding a connector is no longer reported as "train station missing".

## 0.2.7 — 2026-12-04

### Fixed

- **The lamp's second slot now accepts a docking connector** instead of rejecting it with
  "not a train station": binding a connector clears any train station link (the slot stays mutually
  exclusive) and honours `allowSharedLinks` against other lamps' connectors.

## 0.2.6 — 2026-12-04

### Changed

- **Lamp GUI is aviation aware**: the second slot is labelled "Train Station / Docking Connector" when
  Sable + Create: Simulated are present and plain "Train Station" otherwise. A bound connector shows
  its coordinates plus a `Docked` / `Not docked` line, and that line only exists in aviation installs.
- `lamp.allowSharedLinks` now defaults to **true**, so several lamps may bind the same village station
  out of the box.

## 0.2.5 — 2026-12-04

### Added (P3)

- Lamps can bind a **docking connector** (`connectorPos`, persisted), exposed through
  `/cvtransit dockbind <lampX> <lampY> <lampZ> <connX> <connY> <connZ>`.
- `AviationDocking.poll` runs once per second when aviation is available: a bound connector in
  `LOCKED` state with a sub-level id logs
  `[aviation] docked at lamp … structure … village …`, ready for the arrival pipeline.

## 0.2.4 — 2026-12-03

### Added (P3 groundwork)

- `DockBridge`: reflection-only reader for Create: Simulated docking connectors
  (`state`, `otherConnectorSubLevelId`, `otherConnectorPosition`), no compile-time dependency.
- `/cvtransit dock <x> <y> <z>` reports the connector state, the docked sub-level id and the partner
  position, and logs the same line to the server console. Verified on a dedicated server:
  `dock: connector=none` for an empty position.

## 0.2.3 — 2026-12-03

### Fixed

- **Sub-level enumeration crashed on dedicated servers**: reaching the container through
  `SubLevelContainer.getContainer` loads that class, whose `ClientLevel` overload trips the
  distribution check (`Attempted to load class ClientLevel for invalid dist`). The container is now
  taken from the level itself through Sable's mixin interface `sable$getPlotContainer()`, and the
  list is read from the actual container instance. Verified on a dedicated server:
  `[sable] container=ServerSubLevelContainer size=0` (no crash, real list).

## 0.2.2 — 2026-12-02

### Added (P1)

- `/cvtransit sable [radius]` scans our seats in a bounded cube and groups them by Sable sub-level:
  `structures=N` plus one line per structure with its id, nameplate and seat count. Only runs on
  demand; no per-tick cost. Without Sable it prints `aviation=disabled` and nothing else.

## 0.2.1 — 2026-12-02

### Added (P2 groundwork)

- `TrainManifest.SeatKey` now carries a `kind` (0 = Create train, 1 = Sable sub-level). Existing
  saves keep working: a missing `Kind` tag reads as 0, so v0.1 worlds load unchanged.
- Public addon hook `VillageTransitApi.registerArrivalListener(ArrivalListener)`: fired on the server
  thread after each settlement with structure id, station, alighted/stayed/boarded and paid amount.
  Listener exceptions are swallowed so a broken addon cannot break payouts.

## 0.2.0 — 2026-12-02

### Added (aviation groundwork, P0)

- **Aviation is an optional dependency**: Sable and Create: Simulated are declared as `optional` in
  
eoforge.mods.toml`; when either is missing the mod registers nothing aviation related and behaves
  exactly like 0.1.x. Verified on a dedicated server without Sable (`[aviation] ... disabled`, `Done`).
- `SableBridge`: reflection-only access to `Sable.HELPER.getContaining`, `SubLevel#getUniqueId`,
  `getName`, `logicalPose`. No compile-time dependency, so the build and the server stay clean.
- `/cvtransit sable` reports whether the integration resolved.
- **Public addon API** (`api.VillageTransitApi`): station snapshot, wallet read/write, aviation flag.

## 0.1.17 — 2026-11-29

### Added

- Right-clicking an occupied passenger seat (or the decorative villager sitting on it) now prints the
  traveller's purpose, remaining patience and origin village to chat, so a full train can be inspected
  without opening the station screen.

## 0.1.16 — 2026-11-28

### Fixed

- **Arrivals at unloaded stations still could not board**: the arrival code only used the live seat
  scan and ignored the stored layout (that fallback had been lost in an earlier refactor), so
  `seats 0` was reported while eight travellers were waiting. Arrivals now fall back to the stored
  layout and also extend it when a scan sees more carriages. Traveller cleanup only trusts a real
  scan, so a partial layout can never delete passengers on carriages that were not visible.

## 0.1.15 — 2026-11-28

### Added

- The `[transfer]` line now also reports `waiting` (travellers waiting at the arrival village),
  `seats` (seats known for this train) and `free` (boardable seats), which separates "nobody waiting"
  from "the seat layout is unknown".

## 0.1.14 — 2026-11-28

### Added

- Arrival diagnostics: with `debug.logTransfers = true`, an arrival that is skipped now logs why —
  `[arrival] ... no lamp is bound` or `[arrival] ... village station is INVALID/STALE` — instead of
  returning silently.

## 0.1.13 — 2026-11-28

### Fixed

- Decorative villagers are never spawned onto a seat that already has a rider, so a player who sits
  on a seat cannot be ejected by the villager spawn logic.

## 0.1.12 — 2026-11-28

### Fixed

- **Boarding was blocked by our own decorative villagers**: seat occupancy was read from Create's seat
  mapping without checking who is sitting there, so the villagers spawned for travellers counted as
  players. Once their traveller was gone they stayed on the seat and every seat looked occupied, which
  is why a train with `onboard=0` and `free=48` still boarded nobody. Only `ServerPlayer` riders count
  as occupied now, and decorative villagers are removed as soon as the train has no travellers.

## 0.1.11 — 2026-11-28

### Fixed

- **Only the loaded carriages were counted as seats**: a seat scan can only see carriages whose chunks
  are loaded, so standing at one end of a long train captured a partial layout, and 0.1.10 then froze
  that partial count. The layout now keeps the largest set seen and is written only when it grows, so
  it fills in as more carriages become visible and settles once complete.

## 0.1.10 — 2026-11-28

### Changed

- `/cvtransit trains` now prints `seats=` and `free=` next to `onboard=`, so an empty boarding pass
  can be told apart from "the train has no free seats".
- The seat layout is written to the save **once per train** (first time its carriages are seen
  loaded) instead of being compared and rewritten every second.

## 0.1.9 — 2026-11-28

### Fixed

- **Seat layout is now captured every second while the carriages are loaded** (previously only when an
  arrival happened), so a train that was never "seen" loaded kept an empty layout and nobody could
  board at remote stations.
- The `[transfer]` line now reports `waiting`, `seats` and `free`, which separates "no waiting
  travellers" from "the layout is unknown".

## 0.1.8 — 2026-11-28

### Added

- Diagnostics: with `debug.logTransfers = true`, every arrival now logs one line per traveller —
  `[alight]` or `[stay]` — with purpose, patience before/after, the arrival village's villager count
  and unemployment ratio, so a "train runs but nobody pays" report can be traced to the exact rule.

## 0.1.7 — 2026-11-27

### Changed

- **Seat layout is captured once and persisted**: the first time a train's carriages are seen loaded,
  the seat layout is stored in the train's manifest. Later arrivals at unloaded stations reuse it, so
  boarding and payouts work while the player is far away and survive server restarts. The layout is
  refreshed if it ever changes and discarded when the train is dismantled.

## 0.1.6 — 2026-11-27

### Fixed

- **Arrivals at unloaded stations paid nothing**: when the train's carriages were not loaded, the
  seat scan returned no seats, so nobody could board and the manifest stayed empty even though the
  arrival fired. The last seat layout seen while the carriage was loaded is now cached per train and
  reused, so boarding and payouts keep working while the player is far away.

## 0.1.5 — 2026-11-27

### Fixed

- **Breaking the blocks with a pickaxe dropped nothing**: the mod shipped no loot tables, so all
  nineteen blocks (station, lamp, trade station and the sixteen seats) were destroyed without a drop.
  Loot tables are now generated for every block.
- **Sneak + wrench now puts the block straight into the player's inventory** instead of dropping it
  on the ground (falling back to a drop when the inventory is full).

## 0.1.4 — 2026-11-27

### Added

- `village.keepPreviousCountsWhenTruncated` (default true): a survey that could only see part of the
  area keeps the previous villager and employment counts instead of reporting the smaller partial
  number, so travellers are never lost just because chunks were unloaded.

## 0.1.3 — 2026-11-27

### Fixed

- **Stations went STALE on busy servers and silently stopped paying**: the survey required every
  chunk in the scan radius to be loaded (`village.requireFullyLoadedCensus`, default true). With the
  default 64 block radius that is 9x9 chunks, which is almost never true away from a player, so the
  survey never completed and active stations fell back to STALE after 30 minutes; STALE stations
  neither produced travellers nor settled arrivals. The option now defaults to **false**: a survey
  runs as soon as the station's own chunk is loaded and marks itself truncated instead.
- Stale stations keep producing travellers unless `village.stopGeneratingWhenStale` is enabled
  (that switch finally does what its name says).

## 0.1.2 — 2026-11-26

### Changed

- **Village detection is configurable**: the station no longer relies on the vanilla
  `#minecraft:village` structure tag alone. It matches structures by tag (`village.structureTags`),
  by exact id (`village.structureIds`) or by id fragment (`village.structureNameContains`, default
  `village`), which covers village-replacing mods and datapacks on modpack servers.
- The failure reason stays 
ot_in_village_structure` when no configured structure matches.

## 0.1.1 — 2026-11-26

### Fixed

- **Dedicated servers crashed on startup**: the in-game config screen was registered from the mod
  constructor, which pulled the client-only `Screen` class into the server and aborted mod
  construction (`Attempted to load class net/minecraft/client/gui/screens/Screen for invalid dist
  DEDICATED_SERVER`). The registration now lives in a client-only helper class.

### Added

- CI now boots a dedicated server with the built jar on every push, so client classes leaking into
  the common side fail the build instead of failing player servers.

## 0.1.0 — 2026-11-22

### Changed

- **Trade station rework**: the interface now shows the player inventory and hotbar, the button
  switches between deposit and withdraw, and conversion only happens while the block is powered by
  redstone. Deposit converts inserted coins into balance; withdraw mints coins back into the slots.
- **Trade station look**: brass casing body with a waxed copper bulb top that switches between
  unlit and lit textures with the redstone state (texture only, no light level change).
- **Village station look**: brass casing body, emerald indicator on the active variant.
- **Station & lamp models**: explicit particle textures so breaking them no longer shows the
  missing-texture particles.
- **Platform lamp**: vanilla lantern model on top, full-block selection shape, and the two bound
  positions are outlined in the world for five seconds after opening the lamp screen.
- **Passenger seats**: Create’s own seat textures with a thin emerald base ring; model and
  collision match Create’s seat.
- **Traveller list**: scrollable with the mouse wheel, tooltips follow the scroll offset.
- **Patience decay**: fixed aged stacks being thrown away (patience only dropped when someone left);
  decay interval is configurable via `passenger.patienceDecayEveryUpdates`.
- **Payouts**: arrivals within the free distance (256 blocks by default) pay nothing, so returning
  to the origin station no longer earns money.
- **Seat occupancy**: travellers now have a villager sitting with them; the outfit follows the
  purpose (artisan / gentle / unemployed) and the villager type follows the origin biome. These
  villagers are excluded from the village census.
- **Wrench**: villages stations, platform lamps and trade stations can be dismantled by sneak +
  wrench, spilling their contents.
- **Breaking a village station** discards its travellers instead of dropping them as items.
- “Next traveller” became “Next batch of travellers”.

### Initial implementation

### Added

- **Village Station** block: throttled village survey (interval grows with village size), full-chunk
  guard (never counts a half-loaded village), stale detection, manual survey button, one station per
  village and a configurable minimum distance between stations.
- **Travellers**: `passenger` item carrying purpose (travel / relocate / trade), patience (1–8, plus
  ultra patient 10), origin; list updates age travellers and spawn new ones from village population.
- **Platform Lamp** block: links one village station and one Create train station through two
  filter-like slots with in-world block picking; validates type, chunk load, distance and duplicate
  links; lights up only while the village station is active.
- **Passenger Seats** (16 colours): Create seats in the world, traveller carriers on contraptions,
  dyeing stays inside the family; a traveller-occupied seat refuses players and can be inspected
  with sneak + use. A player sitting on a seat stores an internal "player" marker, removed on
  dismount, so boarding and settlement treat the seat as occupied.
- **Train integration**: arrival / crash / dismantle detection through Create's public railway
  manager, boarding in seat order (player seats skipped), alighting by patience and purpose,
  payouts with distance curve, route fatigue and caps.
- **Economy**: wallets stored per player (works offline), seven coin denominations
  (10 … 10,000,000 cents), **Trade Station** with withdraw-before-mint semantics, debt handling and
  hopper/pipe access.
- **Configuration**: 55+ server options covering census, travellers, preferences, rewards,
  anti-farm limits, lamp distance, economy and diagnostics.

### Engineering

- No feature depends on private Create state; a single, guarded mixin implements the seat rule.
- 23 tests: payout maths (dead zone, saturation, patience, caps, boundaries), traveller
  distributions (purpose weights, patience table, expected head count).
- `cvtransit` admin commands for every verification path (`selftest`, `status`, `simulate`, `econ`,
  `lamp`, `board`, `accident`, `markers`, `chunks`, `trains`, `links`, `persist`).
- GitHub Actions build workflow, contribution guide, in-game test plan.

### Known limitations

- The train plumbing (train discovery, seat scanning, boarding on a real train) is exercised by
  synthetic manifests only; no real train was driven during development.
- GUI rendering is verified by screenshots; button clicks are not automated.
- Textures are generated placeholders meant to be replaced.
