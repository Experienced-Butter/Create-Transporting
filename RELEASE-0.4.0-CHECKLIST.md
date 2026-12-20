# Create: Village Transit 0.4.0 发布检查单

> 状态（2026-12-20）：**候选版 0.4.0 已构建**，等待最后一轮人工复测（交易站绿色火焰/红石、交易站 GUI 去模糊、仓储管理员自动出货、收货箱新 GUI/HUD）。尚未上传、未 push。
> 手动验收步骤见 `v0.4-MANUAL-VERIFY.md`。

## 已完成 / 已验证

- [x] 344 个纯 Java 单元 + 性能冒烟测试通过（`gradlew build --no-watch-fs` → BUILD SUCCESSFUL）
- [x] 专用服务器实机加载 0.4.0-beta 成功（`Done`；无 dist/Screen 错误；无收货箱配方错误）
- [x] 客户端实机进入世界并截图确认：站台灯三行（第三行「交易站」）、货运控制台（文字清晰、11 个按钮）、村庄站点、旅客座垫、银行界面（标题「银行」）、收货箱界面（18 格/输入框/按钮）
- [x] 16 色牌照物品模型补齐；jar 内牌照贴图 16、模型 16、物品模型 16
- [x] `receiving_box` 配方改为 `create:light_blue_postbox` + `minecraft:emerald`；`market_station` 配方已加入
- [x] 金币兑换方块显示名改为「银行 / Bank」（旧注册 id `trade_station` 保留兼容）
- [x] 新交易站方块 `market_station`（显示名「交易站 / Trade Station」）注册、BE 保存 organizationId、右键打开货运控制台
- [x] 站台灯「村庄站点 / 交易站」二选一模式：`LampRecord.bindVillage/bindTradeStation/mode()` 集中互斥逻辑，槽 0/2、状态、点亮、红石卸客、收货箱组织模式与命令已按模式处理

## 0.4.0 正式版前必须完成

- [ ] 实际放置 `market_station` 方块并右键打开货运控制台（实机；模型/资源已由客户端日志确认无加载错误）
- [ ] `/cvtransit freight ...` 管理命令运行时验证（至少 market create/list、org create、join、village auto set、order list/accept/settle；`FreightWorldData` 市场/组织/join/自动配置/自动生成订单入队/队列 submitAction 已由 `-Dcvtransit.freightSelfTest` 运行时 PASS（pending=2）验证，但控制台输入仍未直接验证）
- [ ] Create 蛙港/包裹端口端到端实机：`FreightPackageItem` 经 Create 包裹物流流转并进入收货箱/结算（当前仅完成 PackageItem 继承、地址写入与收货箱 ItemHandler 能力）
- [ ] FTB Teams 实机环境验证（当前仅反射兼容骨架，本机未安装 FTB Teams）
- [ ] 客户端实机验证站台灯模式切换：绑定村庄后再绑定交易站（及反向）互斥生效、状态/点亮变化
- [ ] 备份/存档兼容检查：旧 `trade_station` id 存档仍显示为银行（注册 id 保留）；旧灯记录双绑定已在 `LampRecord.load` 归一化为村庄模式（代码已处理，仍需旧存档实机确认）
- [ ] 版本号 `0.4.0`、CHANGELOG/RELEASE_NOTES 定稿、`build/libs/create_village_transit-0.4.0.jar` 构建并核对内容
- [x] 将 `FreightSelfTest` 移入 debugAddon 或移除（已从 main source 移除；beta jar 已确认不含 `FreightSelfTest.class`）
- [ ] 发布材料（CurseForge/Modrinth 说明、截图、依赖列表）与用户明确授权上传（不自动上传、不自动 git push）

## 当前 beta 产物

- `build/libs/create_village_transit-0.4.0-beta.jar`
- 1,001,850 字节 / 2026-12-20 13:38:20（`gradlew clean build --no-watch-fs` 重新生成）
- SHA-256 `90622E2D3F3327559A1356B076E7C8B8DB644280EEECC77570E37C21A12A0849`
- 未上传、未 `git push`
