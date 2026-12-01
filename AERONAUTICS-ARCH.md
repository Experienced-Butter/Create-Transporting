# v0.2.x 架构设计 — 航空学载具运输旅客（完整版）

> 状态：**设计稿，未动代码。** 依据本机 `E:\Minecraft\.minecraft\versions\1.21.1-qsserver-PC\mods`
> 的实机 jar 核实（Sable 2.0.6 / Create: Simulated 1.3.2 / Aeronautics 1.3.2）。
> 与 v0.1.x 的关系：**列车路径完全保留**，航空学是并行的一套 `SubLevelRef` 数据路径。

---

## 0. 已核实的对接 API（Create: Simulated 1.3.2）

```java
package dev.simulated_team.simulated.content.blocks.docking_connector;

DockingConnectorBlockEntity extends SmartBlockEntity
        implements SimMagnet, BlockEntitySubLevelActor, Clearable {
    public BlockPos otherConnectorPosition;      // 对接的另一端（方块坐标）
    public UUID otherConnectorSubLevelId;        // 另一端所属物理结构 id
    public boolean powered;
    public DockingConnectorState state;          // UNPOWERED / EXTENDED / LOCKING / LOCKED
    public DockingConnectorBlockEntity getOtherConnector();
}

DockingConnectorPair extends MagnetPair<DockingConnectorBlockEntity> {
    public void dock(boolean);   // 对接
    public void unDock();        // 解绑
}
```

判定"已对接" = `state == LOCKED` 且 `otherConnectorSubLevelId != null`。
**没有对接事件**，与 Sable 一样需要轮询（20 tick 一次足够）。

物理结构侧（Sable 2.0.6，已核实）：

```java
Sable.HELPER.getContaining(BlockEntity|Entity|Level+BlockPos) -> SubLevel
SubLevel#getUniqueId()/getName()/logicalPose()/getPlot()
SubLevelContainer.getContainer(ServerLevel).getSubLevel(int,int)
SubLevelAssemblyHelper.assembleBlocks(...)
事件只有：SablePrePhysicsTickEvent / SablePostPhysicsTickEvent / SableSubLevelContainerReadyEvent
```

---

## 1. 数据模型

### 1.1 结构引用

```java
sealed interface StructureRef { UUID structureId(); BlockPos localPos(); }
record TrainRef(UUID trainId, int carriage, BlockPos local) implements StructureRef
record SubLevelRef(UUID subLevelId, BlockPos local) implements StructureRef
```

`TrainManifest.SeatKey` 换成 `StructureRef`；NBT 增加 `Kind` 字段，旧存档读成 `TrainRef`。

### 1.2 物理结构档案（新增）

```java
record SubLevelRecord(
    UUID id,
    String name,                  // 铭牌（Sable getName）
    UUID ownerUuid,               // 铭牌认领人
    UUID lastSeenUuid,            // 上一轮快照（用于拆分/合并判定）
    long lastSeenTick,
    int blockCount,
    BoundingBox3i lastBounds,
    Set<BlockPos> seatLocals,     // 结构内我方座垫（局部坐标）
    Set<BlockPos> stationLocals,  // 结构内村庄站点
    Set<BlockPos> lampLocals,     // 结构内站台路灯
    BoardingState boardingState,  // 见 §5
    long createdAtTick
)
```

存储：`VillageTransitData.subLevels: Map<UUID, SubLevelRecord>`，随存档持久化。
**不存世界坐标**，只存局部坐标 + 通过 `logicalPose()` 实时换算。

### 1.3 对接链接（新增）

```java
record DockLink(
    GlobalPos lamp,               // 我们路灯的位置（可能本身就在结构上）
    GlobalPos connector,          // 对接连接器位置
    ResourceKey<Level> dim,
    @Nullable UUID boundSubLevelId // 上一次观测到的对接结构
)
```

路灯 **新增第三个绑定槽**（村庄站点 / 列车站点 / **对接连接器**），三者互斥可选：
列车站点槽和对接槽同时存在时，按"谁先触发"结算。

---

## 2. 上下车路径（对接模式）

```
每 20 tick：
  for 每个 DockLink:
    connector = level.getBlockEntity(link.connector)
    if connector.state != LOCKED: continue
    subLevel = container.getSubLevelByUuid(connector.otherConnectorSubLevelId)
    快照结构内座垫 → seatLocals
    if 结构速度 < 0.15 格/tick 且已保持 20 tick（防抖）:
        视为"到站"，执行 ArrivalPipeline（见 §3）
```

- **上车**：从村庄站点候车名单里按座位顺序取旅客，写到 `SubLevelRef(seat)`；
- **下车**：沿用现有 `wantsOff` 规则（目的 / 耐心）；
- **不需要任何物流**：座垫就是容器，对接后直接读写台账。

结构未加载 / 未对接 / 速度过高 → 不发生任何转移（日志 `[dock] waiting ...`，便于排查）。

---

## 3. 结算：沿用 v0.1 公式，只替换"入账对象"

公式不变（`基础价 × 耐心系数 × 距离系数 × 疲劳系数`，256 格死区、单次/每小时封顶）。
距离改为：**出发村站点世界坐标 ↔ 到达村站点世界坐标**，其中结构上的站点用
`logicalPose().transformPosition(localPos)` 换算。

### 3.1 收入分配（结构拥有者 ↔ 结构上的玩家）

```toml
[aeronautics]
ownerShare = 0.6          # 铭牌认领人份额，其余给结构上的玩家
riderShareMode = "EQUAL"  # EQUAL（平均）| BY_SEAT（按乘坐人数）
noRiderFallback = "OWNER" # 无玩家在结构上时的归属：OWNER | NONE
```

规则：

1. `金额 × ownerShare` → 铭牌认领人（向下取整，分）；
2. 剩余部分给**结算时刻位于该结构上的玩家**（`Sable.HELPER.getContaining(player) == 该结构`）：
   - `EQUAL`：平均分，余数给认领人；
   - `BY_SEAT`：按每名玩家所在座垫的数量分（驾驶位不算，需配置）；
3. 结构上没有任何玩家 → 按 `noRiderFallback`（默认全给认领人）；
4. 铭牌未认领且 `requireClaimToEarn = true` → 整笔不结算（日志 `[payout] skipped: unclaimed`）。

所有分配写入 `structureEarnings` 便于对账。

---

## 4. 拆分 / 合并：主体判定与旅客归属（核心问题）

### 4.1 为什么需要规则

Sable 没有拆分事件，且拆分出来的新结构会拿到**新 UUID**。我们每 20 tick 比对快照：

```
旧: {A: {seats=10, blocks=400, name="顺风航空"}}
新: {A: {seats=4, blocks=160, name="顺风航空"}, B: {seats=6, blocks=240, name=null}}
```

### 4.2 "主体"判定（按优先级，可配置顺序）

| 优先级 | 规则 | 理由 |
|---|---|---|
| 1 | **保留原 UUID 的那一半**（Sable 通常让主体保留 id） | 成本最低、玩家预期最自然 |
| 2 | **有铭牌的那一半**（`getName()` 非空） | 铭牌是运营方身份，收入跟身份走 |
| 3 | **方块数更多的那一半** | 玩家直觉："大的那半是主结构" |
| 4 | **含对接连接器的那一半** | 能继续服务的那一半 |
| 5 | 仍相同 → 按结构 **origin 坐标字典序**（确定性，不随机） | 保证可复现 |

配置：

```toml
[aeronautics.split]
mainRule = ["KEEP_UUID", "HAS_NAME", "MORE_BLOCKS", "HAS_CONNECTOR", "ORIGIN_ORDER"]
inheritNameMinutes = 5     # 非主体结构临时继承铭牌多久（见 4.4）
```

### 4.3 旅客归属：**按座垫物理位置走，不按"主体"走**

这是关键设计：**每一位旅客始终跟着他自己坐的那个座垫**。

- 座垫属于哪一半，旅客就在哪一半；不存在"复制"或"凭空消失"；
- 台账是 `Map<StructureRef, ItemStack>`，拆开后两半各自持有自己座垫上的旅客；
- 因此不会出现"两边各一半，哪一半算不要"的取舍问题——**两边都要，只是收入归属不同**。

### 4.4 非主体的处理

- 非主体结构：**临时继承铭牌** `inheritNameMinutes`（默认 5 分钟），期间收入照常进认领人钱包；
- 逾期仍未命名：该结构的旅客**自动回收到最近村庄站点的候车名单**（无罚、无损失），
  并在聊天栏提示结构主人；
- 配置 `[aeronautics.split] undockedPassengers = "RETURN_TO_NEAREST_STATION" | "KEEP"`。

### 4.5 合并

- 保留"被命名的那一个"的铭牌与认领人；两个都有名字时取 `createdAtTick` 更早的；
- 座位表取并集；同一局部坐标冲突（罕见，说明方块重叠）→ 保留旧结构的旅客，另一名回站；
- 日志 `[merge] A+B -> C name=... kept=N returned=M`。

### 4.6 结构消失（拆解/摧毁）

- 座位上的旅客：按事故规则结算或回站（配置）；
- `SubLevelRecord` 保留 7 天（`nameRetentionDays`），便于重建同名结构。

---

## 5. "载客状态"工具（新物品）

外观沿用铭牌材质，右键结构打开三选项界面：

| 选项 | 含义 | 行为 |
|---|---|---|
| **正常载客**（默认） | 允许上下车 | 常规流程 |
| **暂停载客** | 结构仍在飞，但不再接受新旅客 | 下车仍可发生，上车停止 |
| **清空旅客（免责）** | 把结构上所有旅客送回最近站点候车 | 不计事故、不扣钱、不损耐心 |

- 权限：铭牌认领人，或该结构上放置我方方块的人；
- 状态存 `SubLevelRecord.boardingState`，随存档持久化；
- 清空时逐个 `popResource`? 不需要——旅客是台账数据，直接回到站点列表即可；
- 记录一条 `[boarding] cleared N travellers by <player>` 便于审计。

---

## 6. 与列车路径的关系

| 项 | 列车（v0.1） | 航空（v0.2） |
|---|---|---|
| 引用类型 | `TrainRef` | `SubLevelRef` |
| 到站判定 | Create `getCurrentStation()` 变化 | 对接 LOCKED + 低速保持 |
| 入账对象 | `train.owner` | 铭牌认领人 + 结构上玩家按比例 |
| 距离 | 站点坐标 | `logicalPose()` 换算 |
| 疲劳 | 村庄对 | 同（可选按结构 id） |
| 上下车 | 座垫即座位 | 座垫即座位（同一套 `SeatBoarding`） |

两套共用 `ArrivalPipeline`、`Rewards`、`SeatBoarding` 与全部配置，差别只在"如何找到座位/站点"和"钱给谁"。

---

## 7. 分阶段落地

| 阶段 | 内容 | 验收 |
|---|---|---|
| **P0** | Sable/Simulated 软依赖 + `SableBridge` + `/cvtransit sable` 诊断 | 有无 Sable 均可启动 |
| **P1** | 结构快照、结构内座垫/站点识别 | `[sable] structures=N seats=M` |
| **P2** | `StructureRef` 台账迁移 + 旧存档兼容 | 组装后旅客不丢 |
| **P3** | 对接链接：路灯第三槽 + LOCKED 检测 + 低速到站 | 对接后能上下车 |
| **P4** | 铭牌认领 + 收入分配（比例/无玩家回退） | 两个结构不同铭牌，钱进不同人 |
| **P5** | 拆分/合并规则 + 载客状态工具 | 拆一半，旅客各归各半，无复制无丢失 |

---

## 8. 风险

1. **对接状态是轮询的**：`dock()/unDock()` 无事件，快速对接-解绑可能漏检 → 用 2 秒稳定窗口。
2. **`otherConnectorSubLevelId` 可能为空**：对接瞬间为 null，视为"未完成对接"。
3. **结构内方块扫描成本**：靠快照差量，不做每 tick 全量扫描。
4. **玩家在结构上的判定**：`getContaining(player)` 依赖 Sable 的实体归属，需实测确认玩家站在甲板上时返回该结构。
5. **铭牌是自由文本**：认领表 + 规范化，防止抢名字。
6. **拆分瞬间的旅客位置**：依赖 Sable 把方块实体一起搬家（它确实这么做），否则旅客会指向空座位 → 回站兜底。

---

## 9. 待你决策

1. **主体判定顺序**：默认 `KEEP_UUID → HAS_NAME → MORE_BLOCKS → HAS_CONNECTOR`，是否认可？
2. **非主体结构**：默认"继承铭牌 5 分钟，逾期旅客回站"，还是"立即回站"？
3. **收入比例默认值**：`ownerShare = 0.6`（拥有者 60% / 机组成员 40%）是否合适？
4. **对接槽**：路灯第三槽（列车站点与对接连接器并存），还是"二选一"？
5. **载客状态工具**：三选项（正常 / 暂停 / 清空）够用吗？是否需要"只清空非本结构玩家的旅客"这种细分？

---

## 10. 决策记录（已定）与可选前置

### 10.1 已确定的规则

| 项 | 决定 |
|---|---|
| 主体判定顺序 | `KEEP_UUID → HAS_NAME → MORE_BLOCKS → HAS_CONNECTOR → ORIGIN_ORDER` |
| 非主体结构 | 继承铭牌 5 分钟，逾期旅客无偿回最近站点 |
| `ownerShare` | 0.6（其余给结构上的玩家；无玩家全给主人） |
| 路灯槽位 | **槽一 = 村庄站点；槽二 = 列车站点 或 对接连接器（二选一）** |
| 航空疲劳 | 不使用 |
| 航空封顶 | 默认不封顶（`perArrivalCap=0`、`hourlyCapPerStructure=0`），与列车封顶独立 |
| 航空速度 | 全流程平均：解绑 → 对接上"绑定了村庄站点的连接器" |
| 航空溢价 | 总额 × 1.5 |
| 短途 | `aeronautics.freeDistance` 默认 256，独立配置 |

### 10.2 航空学作为可选前置（加载阶段检测）

**目标**：未安装 Sable / Create: Simulated / Aeronautics 时，模组功能与 v0.1 完全一致，不报错。

1. **mods.toml**：`sable`、`simulated` 声明为 `type = "optional"`（不阻塞加载）；
2. **注册隔离**：所有航空专属内容（载客状态工具、航空专用配置界面入口等）放在
   `client/aviation/` 与 `common/aviation/` 包内，只由一个"门面类" `AviationCompat` 引用；
3. **加载检测**（`FMLCommonSetupEvent`）：
   ```java
   static final boolean AVAILABLE =
       ModList.get().isLoaded("sable") && ModList.get().isLoaded("simulated");
   ```
   - `AVAILABLE == false` → `AviationCompat` 不注册任何内容、不挂任何事件、`/cvtransit sable` 提示"未安装航空学"；
   - `AVAILABLE == true` → 注册 DeferredRegister、挂事件、启用 `[aeronautics]` 配置节；
4. **类加载安全**：`AviationCompat` 的公开方法签名不得出现 Sable/Simulated 类型（只用 `Object`/`BlockPos`/`UUID`），
   真正的桥接类 `SableBridge`、`DockBridge` 只在该门面内部 `new` —— 避免未安装时 `NoClassDefFoundError`；
5. **配置节**：未安装时 `[aeronautics]` 整节不生成（通过条件注册的 `ModConfigSpec` 实现）；
6. **CI**：增加一个"无 Sable 的专用服冒烟"任务，保证可选前置真的可选。

### 10.3 实现顺序（不变）

P0 门面 + 加载检测 → P1 结构快照 → P2 `StructureRef` 迁移 → P3 对接与到站
→ P4 铭牌与分账 → P5 拆分合并与载客状态工具。