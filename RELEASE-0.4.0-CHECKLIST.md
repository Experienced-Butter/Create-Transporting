# Create: Village Transit 0.4.0 发布检查单

> 状态（2026-12-27）：**0.4.0 正式版已完成并合并到 `v0.4.x` / `main`（本地，未 push、未上传）。**
> 手动验收步骤见 `v0.4-MANUAL-VERIFY.md`；历史测试记录见 `v0.4-BETA-TEST-REPORT.md`。

## 已完成 / 已验证

- [x] 357 个纯 Java 单元 + 性能测试全部通过（`gradlew clean build --offline --no-watch-fs` → BUILD SUCCESSFUL）
- [x] 专用服务器与客户端实机加载 0.4.0 成功；无 freight 数据解析失败、无 NBT 保存溢出；启动时 `Dev joined`
- [x] 村庄↔村庄自动交易：未加载区块下完整跑通“生成 → 全局待发队列 → 列车装车 → 到站 → 核验结算 → COMPLETED”，与玩家交易并发
- [x] 交易站 `market_station` 方块放置、右键打开、订单创建/接单/取消/取消接单/补发/过期/自动接单双模式实机验证
- [x] StockTicker / 烈焰人库管 3 格内检测与创造板条箱无限面包读取；Create 打包请求成功提交
- [x] 多 mod 物品（`create:blaze_burner`）完整命名空间下单、打包、核验、结算
- [x] 同物品同地址并发订单匹配正常；取消/补发正常
- [x] Create 原版包裹：错误放入 c1 箱→红旗→列车带走→c3 到站核验结算；结算后原包保留并带 `cv_settled` 防重复；拆分包 576+448 累计完成 1024 订单
- [x] 收货箱 GUI 正常、交易站挂起/已完成隐藏、Esc 关闭不再被刷新包弹回；payload 压缩防超长踢人
- [x] 自动接单配置模式（最低价、未配置物品保持 OPEN）与取消账务日志验证
- [x] 已结算 domain package 状态 `DELIVERED`；历史完成订单旧包加载校正；旧 `DELIVERED` 无运输元数据兼容；终态订单历史裁剪
- [x] 压缩存档（`StateCompressed`）、`PendingWaybills`、`Mailboxes`、空白 State 保护与重启持久化验证
- [x] 交易站每秒刷新 `refreshOnly`、客户端行解析缓存、payload LRU 压缩缓存、自动接单/包裹匹配预索引优化审核通过
- [x] 版本号 `0.4.0`、CHANGELOG / README / 测试报告 / 检查单定稿
- [x] 最终产物构建并核对：
  - `build/libs/create_village_transit-0.4.0.jar`
  - 1,208,467 字节 / 2026-12-27 17:06:30
  - SHA-256 `ED6536B032AAF522402EAEF81485F2266C09499D130AEC819028DFC78BF5F60A`

## 按逻辑验收 / 未做完整实机

- [ ] 超过 18 个独立包裹的完整容量压力测试：当前按逻辑验收（原包保留 + `cv_settled` 防重复 + 端口缓冲/列车重试 + 已交付进度持久化），未在实机跑完整 30+ 包
- [ ] 24H 超时完整等待：按逻辑/代码验证到达包裹 `expiresAtMillis == Long.MAX_VALUE`，未真实等待 24 小时
- [ ] 内容异常包裹（错误物品/数量不足）：按逻辑验收不结算且保留，用户确认无需实机
- [ ] `/cvtransit freight` 旧管理命令控制台逐条实机重测（0.4.0 新增玩家交易均由交易站 GUI / 调试命令与实机流程验证）

## 外部环境 / 发布后事项

- [ ] FTB Teams 实机环境验证（本机未安装 FTB Teams；无该 mod 时安全降级）
- [ ] 发布材料（CurseForge/Modrinth 描述、截图、依赖列表）
- [ ] 用户明确授权后上传发布与 `git push`（本工程不自动上传、不自动 push）
