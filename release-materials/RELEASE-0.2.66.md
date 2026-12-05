# Create: Village Transit 0.2.66 — 航空线 Beta

## 内容

- 物理结构（Sable 子层级）上的旅客运输：座垫识别、对接上下车、到站结算
- 载具分类：离地 ≤ `classification.aircraftThreshold`（默认 30，含水）为车/船/地效飞行器，
  否则为航空器；两类使用不同溢价
- 铭牌认领与分账：`ownerShare` 默认 0.6 给铭牌拥有者（离线也入账），其余给结构上的玩家；无人在结构时 100% 归拥有者
- 航空经济：`premium` 1.5、`groundPremium` 1.25、`speedBonus` 0.6、`hourlyCapPerStructure` 20000、
  `routeFatigueScale` 0.4
- 客户端渲染：乘客由座垫方块实体渲染，随结构同帧移动；开关 `aesthetics.renderStructureVillagers`（默认开）
- 工具与诊断：`/cvtransit sable|dock|dockbind|links|passengers|patience|payouttest|diag|wallet|seatrescan`

## 兼容性

- 0.1.x 存档与配置可直接沿用：数据只增字段，配置只追加键
- 依赖：Create 6.0.10、Sable 2.0.6、Create: Simulated（航空学）；均无 Sable 时模组降级为纯列车+村庄功能

## 已知限制

- 拆分/合并逻辑已实现但**未在服务器规模下验证**
- 旅客渲染需要客户端安装本模组
- 钱包名字目录首次启动为空，靠登录与分账逐步建立（0.2.64 起持久化）

## 验证状态

- `gradlew build test` 23/23
- 实机：座垫识别 5/5、上下车、到站结算（60/40 精确）、速度系数、载具分类（ground 1.0/10.0 格）、
  乘客渲染随结构移动、交易/列车回归正常