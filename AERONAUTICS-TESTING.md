# 航空线测试指南（v0.2.26）

## 环境

- 服务端：`gradlew runServer`（`run/server`，4G 堆），需要 `run/server/mods` 内有 Sable 与 Aeronautics；
- 客户端：`client-smoke/`（**纯 jar** 的隔离测试端，classpath 不带 Create，避免 slim Create 与 Maven 依赖混用导致的 `swim_speed` 崩溃）。
  `client-smoke/run/mods` 只放 4 个 jar：Create 6.0.10、Sable 2.0.6、Aeronautics 1.3.2、本模组；
  该 run 已配置 `--quickPlayMultiplayer 127.0.0.1:25565`，启动即自动连服。

## 命令

| 命令 | 作用 |
|---|---|
| `/cvtransit sable 24` | 结构 id、铭牌名、登记座位数（只读登记表，不扫方块） |
| `/cvtransit seatrescan` | 重建座位登记 + 对齐装饰村民（`seats seen` / `travellers` / `cleared` / `purged`） |
| `/cvtransit dockbind <lx ly lz> <cx cy cz>` | 把路灯第二槽绑定到对接连接器（会写脏标记，重启不丢） |
| `/cvtransit links` | 路灯绑定与状态 |
| `/cvtransit dock <x y z>` | 连接器状态、所属结构、配对点 |
| `/cvtransit payouttest <distance>` | 用 3 名合成旅客跑一次航空结算，验证溢价/分账/封顶，不需要移动载具 |

## 判定

1. 座垫上的旅客 → 对接期间每个占座都有装饰村民（按目的着装），旅客下车后村民消失；
2. 右键占座 → 动作栏「这个座位已经被旅客占用」，聊天栏显示该旅客信息；
3. `/cvtransit payouttest 1000` → 日志出现 `[aviation] payout total … owner … riders …`，且铭牌主人按 `ownerShare` 入账；
4. 空座属正常：旅客数少于座位数时不会强行填满。

## 已知限制

- 开发客户端（`gradlew runClientQuick`）在 Sable 2.0.6 + NeoForge 21.1.228 下会因属性烘焙崩溃，故改用 `client-smoke`；
- 物理结构的方块坐标位于绘图区（百万级），所有对外表现必须经 `SableBridge.toWorld` 转换；
- 座位识别依赖座垫方块实体，**升级前已放置的座垫需执行一次 `seatrescan`**（或拆放一次）。
## 分体 / 合并验证（0.2.44+）

Sable 没有拆分事件，实现用「每秒快照比对」推断：

1. 记下当前 `cvtransit sable 24` 的结构 id 与 `seats`；
2. 用机械动力/航空学的**拆分**方式把载具切开（例如用切割或分离工具）；
3. 1 秒内日志应出现：
   ```
   [split] appeared=2 vanished=1
   [split] <旧id> main=<主体id> name=cctv_cgtn inherited=1 inheritedFor=5min
   [split] <旧id> -> transferred=X returned=Y
   ```
4. 检查两半：座位上的旅客跟着座位走，未匹配上的回站（`returned`）；
5. 合并时日志前缀为 `[merge] appeared=1 vanished=N`。

## 载客状态（0.2.46+）

| 命令 | 效果 |
|---|---|
| `/cvtransit passengers list` | 查看当前结构模式与在车人数 |
| `/cvtransit passengers pause` | 暂停上下客（改造载具时用） |
| `/cvtransit passengers resume` | 恢复正常 |
| `/cvtransit passengers clear` | 全部旅客无惩罚回站，模式恢复 NORMAL |