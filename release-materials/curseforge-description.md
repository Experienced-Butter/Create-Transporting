# Create: Village Transit

**A Create addon that turns village travelling into a real economy: stations, platform lamps, passengers, nameplate ownership and income.**

Version 0.2.66 (Beta) · Minecraft 1.21.1 · NeoForge · Create 6.0.10+ · Create: Aeronautics optional

---

## What it is

Villagers want to travel. You give them stations, platforms and a vehicle, and they pay for the ride.

Place a **village station** and a **platform lamp**, connect the lamp to a train station or to a docking connector, and the loop starts: villagers gather at the platform, board when a vehicle arrives, get off at their destination, and the fare is shared between the vehicle's owner and the players who came along.

No vehicle needed to begin: stations, lamps and waiting villagers work on their own. Trains and Aeronautics vehicles are what turn it into an income.

---

## What you can do

**Run a village station.** Villagers and their needs are picked up automatically; different passengers want different things — travel, trade or a new home — and they will not wait forever.

**Set up a platform.** One lamp links a village to a second target: a Create train station, or (with Aeronautics) a docking connector. The lamp tells you at a glance whether everything is connected.

**Carry passengers by rail or by air.** Seats fill up when a vehicle stops. An occupied seat belongs to its passenger — you can look at the passenger to see where they came from and what they want, and you cannot take their seat.

**Fly your own routes.** With Create: Aeronautics, park a craft at a connector and it counts as a station stop. Passengers ride along, are drawn on their seats, and stay with the hull even while you push it around with a physics staff.

**Claim a vehicle with a nameplate.** The name on your craft decides who earns: the owner gets the larger share (even while offline), and everyone standing on board splits the rest. Bring no players and the owner keeps it all — automatic routes are a perfectly good business.

**Keep things tidy.** A passenger-mode control lets you pause boarding while rebuilding, or send everyone home without a penalty.

---

## Good to know

- **Vehicles are classified on the way.** A craft that stays near the ground (or the water) is treated as a car, boat or ground-effect vehicle; one that climbs high is treated as an aircraft. The two are rewarded differently, so a road vehicle is never judged by aircraft speed.
- **Every setting is adjustable**, from fares and the owner's share to how much a repeated route loses value over time.
- **Servers of any kind work.** Online-mode, offline-mode and multi-login servers (Mojang + third-party accounts) all keep separate, persistent wallets.
- **Your existing world is safe.** Upgrading from 0.1.x keeps saved data and your edited config.

---

## Requirements

| | |
|---|---|
| Minecraft | 1.21.1 |
| Loader | NeoForge |
| Required | Create 6.0.10 or newer |
| Optional | Create: Aeronautics (Sable) — without it the mod simply offers the village + train experience |
| Client | The mod on the client is only needed to see passengers rendered on physical structures |

---

## Beta notes

- Splitting and merging structures is implemented but has not yet been exercised on a busy server.
- Passenger rendering on physical structures requires the mod on the client side.
- Please report issues with the log lines that start with `[aviation]`, `[split]` or `[merge]`, or the crash report file.

---

# Create: Village Transit · 机械动力：通勤运输

**让村民真正「出行」的 Create 附属模组：站点、站台路灯、旅客、铭牌认领与收益分账。**

版本 0.2.66（Beta）· Minecraft 1.21.1 · NeoForge · 需要 Create 6.0.10+ · 航空学可选

---

## 这是什么

村民想出门。你给他们站点、站台和载具，他们为这一趟付钱。

放下一个**村庄站点**和一盏**站台路灯**，把路灯连到列车站点（装了航空学也可以连到对接连接器），循环就开始了：村民在站台聚集，载具到站时上车，到达目的地后下车，车费由**载具拥有者**和**同行的玩家**分掉。

没有载具也能先玩：站点、路灯和候车的村民本身就能运转；列车与航空学载具负责把它变成一份收入。

---

## 你能做什么

**经营一个村庄站点。** 村民与需求会自动统计；旅客有不同的目的——出行、交易、迁居——他们不会无限期等待。

**搭好一个站台。** 一盏路灯把村庄与第二个目标连起来：Create 列车站点，或（装了航空学时）对接连接器。路灯会直接告诉你是否接好了。

**用列车或飞机载客。** 载具停靠时座位会自动上下客。被旅客占用的座位属于他——你可以查看他是谁、从哪来、想做什么，但坐不上去。

**自己开航线。** 装了 Create: Aeronautics 后，把载具停在连接器上就算一次「到站」。旅客会跟着你飞，坐在他们的座位上；即使用物理手杖推动船体，他们也和船体一起移动。

**给载具命名，确定收入归属。** 铭牌上的名字决定谁收钱：拥有者拿大头（离线也照样入账），站在结构上的玩家分剩下的。船上没人时全部归拥有者——自动化航线是完全正当的生意。

**需要时能按下暂停。** 载客状态可以暂停上下客（改造载具时用），也可以让所有旅客无惩罚地回站。

---

## 值得知道的几点

- **载具会被自动分类。** 贴着地面（或水面）跑的算车 / 船 / 地效飞行器，飞得高的算航空器；两类收益不同，公路载具不会被按飞机的标准衡量。
- **所有数值都可调**，从车费、拥有者分成，到同一条线路重复跑时收益衰减的强度。
- **各种服务器都能用。** 正版、离线、以及正版 + 第三方账号混登的服务器，钱包各自独立且持久保存。
- **存档安全。** 从 0.1.x 升级会保留存档数据和你改过的配置。

---

## 需求

| | |
|---|---|
| Minecraft | 1.21.1 |
| 加载器 | NeoForge |
| 必需 | Create 6.0.10 或更新 |
| 可选 | Create: Aeronautics（Sable）——没有它时模组自动只提供村庄 + 列车玩法 |
| 客户端 | 只有想看到物理结构上的乘客时才需要客户端安装 |

---

## Beta 说明

- 结构的拆分与合并已实现，但还没有在繁忙服务器上长期验证；
- 物理结构上的乘客渲染需要客户端安装本模组；
- 反馈时请附上以 `[aviation]`、`[split]`、`[merge]` 开头的日志行，或崩溃报告文件。