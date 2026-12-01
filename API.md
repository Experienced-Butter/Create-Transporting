# Addon API（0.2.x）

面向第三方附属模组的稳定接口。内部包（`data`、`train`、`service`）随时可能重构，
**请只依赖 `com.experiencedbutter.villagetransit.api` 与本文档描述的行为**。

## 依赖

```gradle
dependencies {
    // 开发时
    modImplementation files("libs/create_village_transit-0.2.0.jar")
}
```

```toml
[[dependencies.your_mod]]
modId = "create_village_transit"
type = "required"        # 或 optional
versionRange = "[0.2.0,)"
ordering = "AFTER"
side = "BOTH"
```

## `api.VillageTransitApi`

| 方法 | 说明 |
|---|---|
| `Snapshot station(ServerLevel, BlockPos)` | 读取某个村庄站点的快照；没有站点返回 `null` |
| `long balance(ServerLevel, UUID)` | 钱包余额（单位：分，10 分 = 1 枚铜币） |
| `void addBalance(ServerLevel, UUID, long)` | 增减余额（负数扣款，不会低于 0） |
| `boolean aviationAvailable()` | 航空学整合是否已解析成功（Sable + Create: Simulated 都存在） |

`Snapshot` 字段：`state`（`UNBOUND/ACTIVE/STALE/INVALID`）、`villagers`、`employed`、
`beds`、`workstations`、`travellers`、`villageId`。

## 约定

1. **线程**：所有方法只能在服务端主线程调用（tick、命令、方块实体 tick 内）。
2. **单位**：金额一律是"分"（1 枚最低面额铜币 = 10 分）；移植成"币"请除以 10。
3. **只读优先**：`addBalance` 会写存档并 `setDirty()`，请勿在每 tick 调用。
4. **航空学**：`aviationAvailable()` 为 false 时，任何航空相关 API 都不可用，请不要假设它存在。

## 未来（v0.2.x 计划内）会补充的接口

| 接口 | 阶段 | 用途 |
|---|---|---|
| `ArrivalResult` / `ArrivalListener` | P3 | 监听一次到站结算（来源、人数、金额、归属） |
| `registerPayoutRule(PayoutRule)` | P4 | 自定义分账（例如工会税、保险） |
| `StructureInfo structure(ServerLevel, UUID)` | P2 | 物理结构的铭牌、认领人、载客状态 |
| `boardingState(ServerLevel, UUID)` | P5 | 读取/设置载客状态（正常/暂停/清空） |

这些接口会在加入时保持向后兼容（新增方法，不修改既有签名）。
