# 废案与停用实现（Archive）

本文件记录**已停用但可能仍需查阅**的实现，以及它们被取代的原因。代码保留位置按下列路径查找。

## 1. 座垫旅客的「真实实体系」方案（v0.2.42 → v0.2.60 停用）

- **位置**：`passenger/SeatBlockEntity`、`train/SeatNpcs.spawnOnSeat`、`aviation/AviationSeats.follow`
- **做法**：在座垫位置生成无 AI 村民实体，用 `SableBridge.worldNearPlayers` 推算世界坐标，并在每 tick 追着结构传送；移动时隐藏以避免拖尾。
- **停用原因**：Sable 的 `logicalPose` 在拖动中落后于客户端预测，任何"服务端算坐标→客户端"的方案都会滞后；此外实体可被击杀、会进入实体统计。
- **现状**：`aeronautics.spawnSeatVillagers = false`（默认）时不再生成，并对遗留实体执行 `discard()`。

## 2. 客户端快照渲染（v0.2.57 → v0.2.59 停用）

- **位置**：
etwork/StructureSeatsPayload`、`client/ClientSeatCache`、`client/StructureSeatRenderer`
- **做法**：服务端每 5 tick 推送座位世界坐标，客户端插值后渲染市民模型。
- **停用原因**：仍是"服务端算坐标"，本质瞬移；已由 `client/SeatBlockEntityRenderer`（在座垫自身坐标空间渲染）取代。
- **现状**：渲染入口直接 return，仅作参考；网络通道保留未删除。

## 3. 绘图区方块扫描（v0.2.10 → v0.2.20 禁用）

- **位置**：`aviation/SableBridge.scanSeats`
- **做法**：遍历 `LevelPlot` 区块读取 `PassengerSeatBlock`。
- **停用原因**：会触发越界区块生成并**崩溃服务端**（`ArrayIndexOutOfBoundsException`）；`plot.contains` 过滤与时间预算都没有彻底解决。
- **现状**：方法开头 `if (true) return seats;` 直接禁用，仅保留调用点。

## 4. 其他被取代的细节

| 旧做法 | 新做法 |
|---|---|
| `useWithoutItem` 拦截玩家就座 | Create 走 `useItemOn`，已改到该签名 |
| `LampRecord.load` 把 `ConnPos` 读在 `StationDim` 分支里 | 已独立读出（0.2.40） |
| 结构消失 60 秒即回收旅客 | 无玩家在线不计时，宽限 10 分钟（0.2.52） |
## 5. v0.2.68 清理记录

- `AviationSeats.follow` / `MOVING_UNTIL` / `LAST` 已删除（0.2.59 起乘客由座垫方块实体渲染）。
- `SeatNpcs.spawnOnSeat` / `clearSeat` 已删除；仅保留 `NPC_STRUCTURE` / `NPC_LOCAL` 标签常量用于清理旧存档遗留实体。
- `SableBridge.scanSeats` 的绘图区扫描分支已彻底移除，只读座位登记表。
- 配置键 `aeronautics.villagersInPlotSpace` 已移除（仅旧实体生成路径使用）。
- `AviationPassengerState` 的暂停不再是内存状态，改为持久化在 `VillageTransitData.pausedStructures`。