# 趣智校园协议与实现说明（M2）

来源：`yehu-imei/linyu`（MIT）的 `API-qzxy.md`、`QzxyService.kt`、`ProjectAuthContext.kt`、`UseCodePolicy.kt`。只参考协议与签名规则，独立写成 Kotlin。

## 已实现接口

| 能力 | 方法 | 路径 |
|---|---|---|
| 密码登录 | POST | `/user/login`（password = MD5 后 10 位大写） |
| 发送短信验证码 | GET | `/user/verification/code/get?telephone=&typeId=3&platform=1&secret=` |
| 短信登录/注册 | POST | `/user/registerAndLogin`（type=5） |
| **洗澡使用码（查看）** | GET | `/account/useCode/new` |
| **换一个（候选码，不生效）** | POST | `/account/useCode/new/generate` |
| **确定领取（修改生效）** | POST | `/account/useCode/new/set` |
| **使用码开关** | POST | `/account/useCode/new/status/update` |
| 钱包余额 | GET | `/account/wallet` |
| 设备信息（按 MAC） | GET | `/device/info/mac?macAddress=` |
| 开始洗澡（开阀） | POST | `/order/tcpDevice/downRate/rateOrder`（xfModel=0, snCode） |
| 开阀结果确认 | POST | `/order/tcpDevice/query/downRateResult`（轮询取 orderNo；errorCode=1 表示通讯慢） |
| 停止 / 关阀 | POST | `/order/tcpDevice/closeOrder` |
| 查询进行中订单 | POST | `/order/tcpDevice/query/rateOrder/using`（307 = 设备占用） |
| 消费结果查询 | POST | `/order/consumeOrder/result/query`（**consumeMoney 单位：厘**） |
| 账单列表 | GET | `/order/query/account/bill/list?month=yyyy-MM&billRequestType=2` |
| 吹风机套餐 | GET | `/device/mode/list?smallTypeId=&deviceId=` |
| 吹风机按套餐启动 | POST | `/order/tcpDevice/downRate/modeOrder`（xfModel=modeId, snCode） |

## 洗澡使用码（核心功能，2026-12-26 真机验证）

使用码是给热水器**物理键盘**输入的 8 位码，不想掏手机开阀时直接在设备上输码。

### 接口分工（三个接口容易混淆，v3.0.0 抓包确认）

| 接口 | 作用 | 是否改当前生效码 |
|---|---|---|
| `GET /account/useCode/new` | 查看当前码、开关状态、生效时间、今日领取资格 | 否 |
| `POST /account/useCode/new/generate` | 「换一个」：生成候选码（今日换码额度 -1） | 否 |
| `POST /account/useCode/new/set` | 「确定领取」：把候选码设为当前生效码 | **是（唯一）** |
| `POST /account/useCode/new/status/update` | 开启（`useCodeStatus=1`）/关闭（`0`） | 会改写 `useCodeStartTime` |

POST 表单都要带 `QzxyCrypto.authParams(session)`（`loginCode, userId, accountId, projectId, telephone, telPhone, phoneSystem=android, version=6.5.28`），并带 `Config-Project` / `Config-Keys` 头。

### 关键字段

`GET /account/useCode/new` 的 `data`：

| 字段 | 说明 |
|---|---|
| `useCode` | 8 位数字使用码；**没领过时返回 `null`**（不是空串） |
| `useCodeStatus` | `1`=已开启，`0`=已关闭 |
| `useCodeRandom` | 后三位，与手机号后三位相同（换码只换前五位） |
| `useCodeStartTime` | 当前码生效时间；每次 `set` 与 `status/update` 都会改写 |
| `resetAvailability` | 今天还能否领取新码：`1` 能 / `0` 不能 |
| `resetAvailabilityWarMark` | 不能领取时的原因（实测「1天只能领取一次使用码」） |

`POST .../generate` 的 `data`：`{"useCode":"84663364","remainTimes":15}` —— 候选码未生效；`remainTimes` 是今日剩余换码次数（每天 20 次，每换一次 -1）；候选码 3 分钟内不 `set` 作废。次数用完时响应 `errorCode=79`（客户端提示「今日换码次数已用完，请明天再来」）。

`POST .../set`：`useCode=<候选码>&<auth>`，成功返回 `{"success":true,"data":null}`。
`POST .../status/update`：`useCodeStatus=1|0&<auth>`。

### 客户端 / 界面实现

- `QzxyClient.useCode()` / `generateUseCode()` / `setUseCode(code)` / `setUseCodeEnabled(enabled)`；字段解析抽到 `QzxyUseCodeParsing.parseUseCode/parseCandidate`（单测 `QzxyUseCodeParsingTest` 5 项）。
- 界面 `QuzhiHomeScreen` 顶部「洗澡使用码」卡片：8 位码（后三位高亮）、开启/关闭开关、生效时间、刷新按钮；「更换使用码（重新领取）」弹窗：打开时自动换一个候选码，显示当前码 / 新码 / 今日剩余换码次数 / 3 分钟倒计时，支持「换一个」「取消」「确定领取」；`resetAvailability=0` 时按钮禁用并显示服务端原因。
- 取消零成本：不点「确定领取」不会改变当前生效码；只有 `set` 才改码，开关只改开关状态并刷新生效时间。

### 真机验证（2026-12-26，本人账号，趣智校园 6.5.32）

- **查看 / 开关 / 修改领取**全流程真机通过：使用码、生效时间、候选码、每日换码次数与「1天内只能领取一次使用码」的按钮禁用/恢复状态显示正常。
- 注意：使用码属于账号凭据，本仓库不记录具体代码值；真实记录保存在本地 `docs/private/quzhi-original.md`（已 gitignore），不入库。

## 约定与坑

- 认证参数（GET query / POST form 都要带）：`loginCode, userId, accountId, projectId, telephone, telPhone, phoneSystem=android, version=6.5.28`；`telephone` 与 `telPhone` 必须同时出现。
- 每个请求带 `Config-Project: <projectId>` 与 `Config-Keys`（见 `QzxyClient.CONFIG_KEYS`）。
- `success` 与 `errorCode` 需同时判断（HTTP 200 不代表成功）；登录失效按文案关键词/401/403 识别；换码次数用完 errorCode=79。
- 短信签名：`MD5(手机号前 3 位 + 后 4 位 + "klcx")`，密码：`MD5(password)` 取后 10 位大写。
- 金额：`consumeOrder/result/query` 的 `consumeMoney` 为**厘**（÷1000），账单列表里的 `consumeMoney` 为元（字符串）。

## 本 App 交互

- 登录：手机号 + 密码 或 短信验证码。
- 洗澡使用码（置顶卡片）：查看当前码/开关状态/生效时间；开关切换（本人点击即调用，成功后刷新）；「更换使用码（重新领取）」需本人点「确定领取」才生效，每日限 1 次、每日换码 20 次。
- 设备：输入 MAC（如 `AA:BB:CC:DD:EE:FF`，会查详情并识别联网热水器/吹风机）或直接输入 snCode。
- 热水器：开始洗澡 → 轮询确认订单 → 可停止 → 轮询 `queryUsing` 复核空闲 → 查结算金额 → 刷新余额/账单。
- 吹风机：设备详情 bigTypeId=7 时加载套餐，选择套餐 → modeOrder → 同样轮询与停止。
- 未实现：蓝牙直连、MQTT 实时事件、一卡通余额、历史账单翻月、微信/支付宝充值。


## 构建修正（2026-12-27 16:47）

- 现象：m18 包（01:19 从 ASCII 构建副本构建）里「更换使用码」入口缺失，首页使用码卡片没有修改按钮。原因：ASCII 构建副本的 `feature/quzhi` 源码停留在 12-26 12:27/13:16 的旧版，未同步后续的使用码 UI 改动（同时 `settings.gradle.kts`、部分 feature 模块也落后）。
- 处理：把主项目完整源码同步到 ASCII 副本后重新构建 `dist/CampusHub-0.1.0-alpha-m19.apk`（sha256 `eb1bf126906e42b12b7bed959f921760a4d834172760d047c05b7f821c431c9d`），已确认 dex 内含「更换使用码」「领取使用码」「使用码已更新」「校园码」「天猫校园」等入口字符串；覆盖安装 m19 即可（无需卸载，登录态保留）。
- 入口位置：趣智校园首页顶部「洗澡使用码」卡片 → 当前码下方按钮「更换使用码（重新领取）」→ 弹窗自动生成候选码，可「换一个」（每日 20 次额度）→ 3 分钟内点「确定领取」，当前码即刻更新。`resetAvailability=0`（当天已领取过）时按钮置灰并显示服务端原因「1天只能领取一次使用码」，次日恢复可点。
