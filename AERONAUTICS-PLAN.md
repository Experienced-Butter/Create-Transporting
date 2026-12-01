# v0.2.x — 航空学载具运输旅客：技术路线与铭牌收入分配

> 已在本机 `E:\Minecraft\.minecraft\versions\1.21.1-qsserver-PC\mods` 里验证：
> `sable-neoforge-1.21.1-2.0.6.jar`、`create-aeronautics-bundled-1.21.1-1.3.2.jar`（内嵌
> `aeronautics-neoforge-1.21.1-1.3.2`）。以下 API 均为 `javap` 实测签名，不是猜测。

## 1. Sable 物理结构 API（已核实）

```java
// 结构归属查询（服务端）
Sable.HELPER.getContaining(BlockEntity be)   -> @Nullable SubLevel
Sable.HELPER.getContaining(Entity e)         -> @Nullable SubLevel
Sable.HELPER.getContaining(Level, BlockPos)  -> @Nullable SubLevel   // 另有 SectionPos/ChunkPos/Vec3i 重载

// 结构容器（服务端）
SubLevelContainer.getContainer(ServerLevel)  -> ServerSubLevelContainer
container.allocateNewSubLevel(Pose3d)                    // 新建结构，分配 id
container.allocateSubLevel(UUID, int, int, Pose3d)       // 用指定 id 恢复结构
container.getSubLevel(int, int) / getIndex(int, int)     // 绘图区索引 <-> 结构

// 单个结构
SubLevel#getUniqueId()  / setUniqueId(UUID)   // 结构 id（拆分/合并后的身份）
SubLevel#getName()      / setName(String)     // **物理结构铭牌**（/sable sub_level set_name）
SubLevel#logicalPose()                        // 结构 -> 世界坐标变换
SubLevel#getPlot()                            // 结构方块所在的绘图区

// 组装
SubLevelAssemblyHelper.assembleBlocks(ServerLevel, BlockPos origin, Iterable<BlockPos>, BoundingBox3ic)
        -> ServerSubLevel

// 事件（目前只有三个）
SablePrePhysicsTickEvent / SablePostPhysicsTickEvent / SableSubLevelContainerReadyEvent
```

**没有** "组装完成 / 拆分 / 合并" 的专用事件。这三个事件都不告诉我们"哪个结构刚刚组装或被拆开"，
所以拆分/合并必须**自己比对结构列表**（见 §4）。

## 2. 现有代码里会被打破的假设

| 假设 | 位置 | 问题 |
|---|---|---|
| 站点/路灯用 `GlobalPos` 做键 | `VillageTransitData` | 组装后方块进 `LevelPlot`，坐标全变 |
| 座垫身份 = `(车厢号, 局部坐标)` | `TrainManifest.SeatKey` | 航空载具没有车厢号 |
| 普查读世界 POI/结构 | `VillageCensus` | 绘图区里的方块不是真实村庄 |
| 结算距离用站点坐标 | `ArrivalSettlement` | 移动中的结构必须用 `logicalPose()` 换算 |
| 收入归 `train.owner` | `ArrivalPipeline` | 航空载具没有 Create 列车 owner |

## 3. 核心抽象：`StructureRef`

```java
sealed interface StructureRef permits TrainRef, SubLevelRef {
    UUID structureId();   // Train.id / SubLevel#getUniqueId()
    BlockPos localPos();  // 车厢内或结构内局部坐标
}
```

- `TrainRef(trainId, carriage, local)`：现有 Create 列车逻辑，行为不变；
- `SubLevelRef(subLevelId, local)`：Sable 结构，座位/站点/路灯都用它。

`TrainManifest.SeatKey` 增加 `Kind` 字段存 NBT，旧存档自动读成 `TrainRef`。

**结构 id 的生命周期**：`getUniqueId()` 在组装时分配（`allocateNewSubLevel` 内部生成 UUID），
拆分出的新结构拿到**新 UUID**，合并后保留目标结构的 UUID。我们必须把 UUID → 业务数据
（座位占用、站点、铭牌归属）建成一张独立表，而不是把数据挂在方块坐标上。

## 4. 组装 / 拆分 / 合并的判定（无专用事件，靠自己比对）

每 20 tick（而不是每 tick）做一次"结构快照比对"：

```
snapshot = Map<UUID, StructureMeta{ name, blockCount, seatPositions, stationPositions, pose }>
```

| 变化 | 判定 | 处理 |
|---|---|---|
| 出现新 UUID | **组装** | 扫描结构内 `passenger_seat_*` / 村庄站点 / 路灯，登记到 `SubLevelRef` 表 |
| UUID 消失 | **拆解** | 座位上的旅客：按"事故"结算或回就近站点候车；站点/路灯记录标 `ORPHANED` |
| UUID 保留、方块集合变小 | **拆分（原结构留下）** | 消失的座位上的旅客 → 回站；新 UUID 由下一行的规则处理 |
| 两个旧 UUID → 一个新 UUID | **合并** | 新结构接管：座位表取并集，铭牌归属以旧结构中**被命名的那一个**为准；冲突取更早创建的 |
| UUID 保留、`getName()` 变化 | **铭牌变更** | 重新绑定收入归属（见 §5） |

限制：拆分时 Sable 不告诉我们"哪些方块去了新结构"。我们靠**座位局部坐标**匹配：
`newSeatSet ∩ oldSeatSet` 为空且新结构包含同名座垫 → 按坐标迁移旅客；实在匹配不上就回站。

## 5. 铭牌（sub-level name）作为收入分配的依据

### 5.1 语义

铭牌 = `SubLevel#getName()`，玩家用 `/sable sub_level set_name <name>` 设置（航空学里也可用对应物品/界面）。
我们把它当作**运营方标识（公司名）**：

- 一座结构上的旅客产生的收入，**记到铭牌对应的钱包**，而不是 Create 列车的 owner；
- 未命名的结构 → 按配置处理（见 5.4）。

### 5.2 数据表

```java
// VillageTransitData
Map<UUID, String> structureNames;        // 结构 id -> 上一次见到的铭牌
Map<String, UUID> nameOwners;            // 铭牌 -> 认领玩家（防止冒名）
Map<UUID, Long> structureEarnings;       // 结构 id -> 累计收入（便于对账/排行）
```

### 5.3 认领与防冒名

1. 结构第一次出现铭牌时：若该名字未被认领 → 记为**当前最近交互的玩家**（放置座位/站点、或站在结构上的人）；
2. 已被认领：只有认领人能改回；其他人把名字改成已占用的名字 → 结构仍记录该名字，但收入**记到原认领人**（并在聊天栏提示"该铭牌属于 X"）；
3. 名字规范化：去首尾空格、限长 32、忽略大小写比较（存原样）；
4. 配置 `aeronautics.requireClaimToEarn`（默认 true）：未认领的铭牌不结算收入。

### 5.4 未命名 / 无铭牌

```toml
[aeronautics]
unnamedPayout = "NONE"     # NONE | DRIVER | STRUCTURE_BUILDER
```

- `NONE`：不结算（默认，鼓励命名）；
- `DRIVER`：给结构上最近的玩家（驾驶者）；
- `STRUCTURE_BUILDER`：给最早在该结构上放置我方方块的玩家。

### 5.5 多人分账（可选）

铭牌可以写 `A+B` 这种"联合运营"格式（配置 `aeronautics.splitSeparator = "+"`），收入按人数均分，
余数给第一个人。解析失败视为普通名字。

### 5.6 拆分/合并时的铭牌

| 场景 | 铭牌 |
|---|---|
| 拆分，原结构保留名字 | 原结构继续用；新结构**无名**（需重新命名） |
| 合并 | 新结构沿用"被命名的那个"；两个都有名字时保留更早的，另一个记录在 `[merge]` 日志 |
| 结构被拆解 | 铭牌与认领关系保留 7 天（可配置），便于重建同名结构 |

## 6. 结算路径改造

```
到站/到达（列车或航空载具）
  ├─ 找到座位所属结构：TrainRef → 列车台账；SubLevelRef → 结构表
  ├─ 计算距离：SubLevelRef 用 logicalPose() 把座位世界坐标与目的站点世界坐标相减
  ├─ 计算金额：沿用现有公式（含 256 格死区、封顶、疲劳）
  └─ 入账：
       ├─ TrainRef  → train.owner（现有）
       └─ SubLevelRef → 铭牌认领人（§5），并写入 structureEarnings
```

"到达"的判定：航空载具没有 Create 的 `getCurrentStation()`，所以用**站点邻近检测**：
结构包围盒进入村庄站点的 `arrivalRadius`（默认 24 格）、且结构速度低于阈值并持续 2 秒 → 视为到站。

## 7. 分阶段路线

| 阶段 | 内容 | 验收 |
|---|---|---|
| **P0** | `compileOnly` 引入 Sable；`SableBridge`（`getContaining`、`logicalPose`、`getName`）；`ModList` 软检测；`/cvtransit sable` 诊断命令 | 装/不装 Sable 都能启动；专用服冒烟通过 |
| **P1** | 结构快照与座位识别：`[sable] structures=N seats=M` | 在飞行器上放座垫能被识别 |
| **P2** | 台账迁移到 `StructureRef`，旧存档兼容 | 组装后旅客仍在车上，拆解后不丢 |
| **P3** | 到站检测（邻近 + 低速）+ 距离换算 | 航空载具送客到站能结算 |
| **P4** | 铭牌收入分配（认领、防冒名、未命名策略、分账） | 两个结构不同铭牌，收入进不同钱包 |
| **P5** | 拆分/合并处理 + `[merge]`/`[split]` 日志 + 7 天铭牌保留 | 拆一半结构，旅客与收入都不异常 |

## 8. 风险与待确认

1. **无组装/拆分事件**：只能靠轮询比对，存在"一 tick 内拆了又拼"无法识别的情况（工程上可接受）。
2. **`getName()` 是自由文本**：需要规范化 + 认领表，否则改个名字就能抢收入。
3. **`logicalPose()` 精度**：结构快速移动时距离会抖动，所以到站要求"低速持续 2 秒"。
4. **实体归属**：装饰村民在 sub-level 上是否 `getVehicle()` 成立需实测；不成立就退化为"结构内按座位坐标匹配"。
5. **性能**：每 20 tick 遍历一次结构列表（通常个位数结构），不进入 tick 级循环。

## 9. 不做的事

- 不把 Sable 变成硬依赖（不装时 v0.1 行为完全不变）；
- 不改 Create 列车（TrainRef）逻辑；
- 不引入第二套货币或第二套经济表。
