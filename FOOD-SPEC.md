# FOOD-SPEC — v0.3.x 餐饮系统规格（P0 调研产出）

调研对象：生产环境客户端 `E:\Minecraft\.minecraft\versions\1.21.1-qsserver-PC\mods` 内的 jar（只读）。
方法：`javap` 读取类/方法签名、读取 jar 内 `assets/` 与 `data/` 条目。

---

## 1. 支持的模组与内容

| 来源 | 生产环境 jar | 适配要点 |
|---|---|---|
| 原版 | — | `DataComponents.FOOD`（含 `usingConvertsTo`）、`CONSUMABLE`；药水 `PotionContents`；炖菜 `STEW_EFFECTS`；蜂蜜瓶解毒；牛奶桶清除效果；蛋糕按可放置食物（7 份） |
| Farmer's Delight | `FarmersDelight-1.21.1-1.3.4.jar` | 普通食物走 `FOOD` 组件；大菜 `FeastBlock`：公开字段 `servingItem` + `getServingItem(BlockState)`，`SERVINGS` 属性表示份数；`FoodServingRecipe` 负责拆份；饮品走 FD `DrinkableItem` |
| FD 附属 | `corn_delight`、`culturaldelights`、`ends_delight`、`rusticdelight`、`storagedelight`、`[1.3support]trailandtales_delight` | 与 FD 同构，走同一适配器 |
| Create: Food | `createfood-neoforge-1.21.1-3.0.0.jar` | 普通食物组件，无需特判 |
| Create Central Kitchen | `create-central-kitchen-2.6.2b.jar` | 同上 |
| 森罗物语 Kaleidoscope | `kaleidoscopecookery`、`kaleidoscopetavern`、`kaleidoscope_grilling`、`kaleidoscope_end`、`kaleidoscope_nether`、`kaleidoscope_dim_wine`、`kaleidoscope_bloodwine`、`kaleidoscope-flora`、`kaleidoscope_compat`、`kaleidoscope_lib` | 可放置食物：`PlateBlockItem`、`BowlFoodBlockItem`、`BambooTubeRiceBlockItem`（`PlateBlock`、`BambooTrayBlock` 等方块 + BE）；具体效果来源在 P1 逐个 `javap` 确认 |
| 葡园酒香 Let's Do: Vinery | `letsdo-vinery-neoforge-1.5.6.jar` | `DrinkBlockItem extends PlaceableDrinkItem`；效果在代码里：`protected void applyEffects(ItemStack, Level, LivingEntity)` → 适配器反射调用；容器返还按酒瓶 |

**不支持（黑名单）**：`artifacts:eternal_steak` 等“食用不消耗”物品；纯装饰物品。
默认黑名单写入数据包标签 `#cvtransit:food_blacklist`（可被整合包扩展/覆盖）。

**可放置食物口径 A**：进入系统的物品一律是“单人份”。
- FD 大菜方块 → `FeastBlock.getServingItem(state)` 对应的单人份物品（方块菜 1 个 = 设定份数份）；
- 森罗/酒类本身即单人份的可放置物品 → 方块物品即 1 份。

---

## 2. 食用模型

- `FoodProfile`：`itemId / nutrition / saturation / canAlwaysEat / effects[] / drink / container / portion`。
- 喂食由我们自己的代码完成：加饱食度与饱和度、应用效果（`FoodProperties.effects` 与 `Consumable` 效果列表），**不调用**物品自身的 `finishUsingItem`（避免成就、额外副作用）。
- 代码型效果走适配器：
  - Vinery：反射调用 `applyEffects(ItemStack, Level, LivingEntity)`；
  - Kaleidoscope：按方块/物品类逐个适配（P1 确认）。
- **容器返还**（按用户决策）：解析顺序
  1. `FoodProperties.usingConvertsTo`；
  2. `Item.getCraftingRemainingItem(stack)`（药水→玻璃瓶、牛奶桶→桶）；
  3. 模组适配器（FD 餐盘、Kaleidoscope 碗、Vinery 酒瓶）。
- 返还位置：同一载具上的食物置物台空位 → 物品保险库 → 其它物品容器 → 掉落；未加载时进 `pendingReturns` 队列。

---

## 3. 方块与模型/贴图（合规方式）

- **置物台 = `create:depot`**（已用语言文件/类名双向确认：`block.create.depot = 置物台`，类 `DepotBlock`/`DepotBlockEntity`）。
  - 贴图：`assets/create/textures/block/depot_top.png`、`depot_side.png`；模型 `assets/create/models/block/depot/block.json`；
  - 改色目标：`depot_top.png` 上的两个亮灰色方框 → 橙黄。
- **配发站 = `create:<color>_postbox`**（16 色）。
  - 贴图：`assets/create/textures/block/post_box/post_box_<color>.png` 与 `_closed`；
  - 模型：`assets/create/models/block/<color>_postbox_closed.json`（父 `create:block/package_postbox/block_closed`）；
  - 改色目标：箱体侧面/顶部的黑色框架像素与旗杆 → 橙黄；主体颜色保持 Create 邮箱的 16 色。
- **合规策略**：仓库与发布物中**不包含**任何修改后的 Create 贴图。运行时在客户端从 Create 的图集贴图派生改色 sprite（自定义 `SpriteSource`；P2 验证 NeoForge 1.21.1 的 sprite source 注册入口），方块模型引用派生 sprite id。若派生失败则回退到不改色的原贴图（不会白屏）。

---

## 4. 创建配方

- 食物置物台：`create:depot` + `minecraft:bread` 无序合成；
- 食物配发站（16 色）：对应 `create:<color>_postbox` + `minecraft:bread` 无序合成；
- 放置检查与整合包内既有配方冲突（P3 处理）。

---

## 5. 归属与跨未加载区块

- 列车：台账 `TrainManifest`（`SeatKey(carriage, local, kind)`，置物台使用 `KIND_SUB_LEVEL` 之外的列车键）；
- 物理结构（Sable）：同样写 `TrainManifest`（结构 UUID 为键，`KIND_SUB_LEVEL`）；
- 台账在 `VillageTransitData`（SavedData）中持久化，`DataVersion` 1 → 2（只增字段）；
- BE 作为“视口与交互层”：加载时从台账回填，修改后写回台账；不依赖 BE tick。

---

## 6. 关键钩子（已确认）

| 需求 | 位置/结论 |
|---|---|
| 在物理结构上枚举保险库/置物台等方块实体 | **Sable 提供安全 API**：`LevelPlot.getLoadedChunks()` → `PlotChunkHolder.getChunk()` → `LevelChunk.getBlockEntities()`（只含已加载区块，不会触发生成；避免逐方块扫描） |
| 列车上的方块实体 | `Contraption.getBlockEntityNBT` 对任意 BE 调用 `saveWithFullMetadata`（javap 确认，无白名单）→ 自建 BE 随车走；但 BE 不会常规 tick，逻辑必须由台账驱动 |
| 配发站绑定交互（邮箱式选目标） | Create `PackagePortBlockEntity.target`（`PackagePortTarget`）+ `PackagePortTargetSelectionHandler`（客户端选择/高亮/连接动画）+ `PackagePortConfigurationPacket`（选完回传服务端）→ 我们实现同构的客户端选择 + 自己的配置包 |
| 保险库提取解封 | 列车侧：`MountedItemStorage` / `WrapperMount`（`ItemVaultMountedStorage`）包装 `ItemStackHandler`；静态/结构侧：`ItemVaultBlockEntity.inventory`（`ItemStackHandler`）→ 对 `ItemStackHandler#extractItem` 做窄 mixin（仅服务端、仅在堆上有封装组件时解封） |
| 掉落解封 | 破坏/拆解最后走 `Containers.dropItemStack` / `Block.popResource` → 第二处窄 mixin 统一“掉落即解封” |
| 配发目标 | 绑定的列车站点（`GlobalStation` / `StationBlockEntity`）或对接连接器（`DockBridge`：`LOCKED` + `subLevelId`） |

---

## 7. 数据组件（封装食物）

- `cvtransit:packaged`（自定义 `DataComponentType`，带 `PersistentCodec` + `StreamCodec`）；
- 封装时：`MAX_STACK_SIZE = 1` 覆盖、`CUSTOM_NAME = "封装的<原名>"`；
- 解封：移除以上三项，恢复原样；
- GUI 橙框：在物品图标外沿绘制橙黄色方框（NeoForge GUI 装饰事件优先，否则一处 client mixin）。

---

## 8. 待 P1/P2/P3 继续确认的细项

1. Kaleidoscope 各可放置食物的取餐/效果入口（`PlateBlock`、`BambooTrayBlock` 等 BE）；
2. `ContraptionWorld` 上右键我方 BE 的交互路径与 NBT 回写时机；
3. NeoForge 1.21.1 的 sprite source 注册方式与 GUI 物品装饰事件可用性；
4. Create 贴图实际 RGB 取样（确认亮灰框/黑框像素判定规则）。

---

## 9. 阶段清单

- P0（本文件）：规格与接口定位；
- P1：`FoodProfile` + 适配器 + 黑名单 + 单测；
- P2：食物置物台；
- P3：食物配发站（16 色、GUI、目标选择绑定、配发、封装/解封）；
- P4：旅客进食活动（10 s 周期、占位评分、到站报酬）+ 跨未加载区块台账；
- P5：打磨、迁移（DataVersion 2）、文档、`v0.3.0-beta`。
