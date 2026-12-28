# 赤峰校园通 · CampusHub

> 赤峰大学学生的校园生活聚合客户端 · **原生协议直连 · 纯本地运行 · 无自建后端**

![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF?logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4)
![Version](https://img.shields.io/badge/version-beta1.1-orange)

**[📥 下载最新安装包](https://github.com/ywen3165-ui/CFU-HUB/releases/latest)** · [核心功能](#-核心功能) · [界面预览](#-界面预览) · [服务状态](#-服务与能力) · [从源码构建](#-从源码构建) · [常见问题](#-常见问题) · [声明与隐私边界](#-声明与隐私边界)

> [!IMPORTANT]
> **非官方个人项目，公开测试中（beta1.1）。** 本应用与赤峰大学及学习通、完美校园、趣智校园、天猫校园、到梦空间等第三方服务均无隶属、合作或授权关系。所有接口来自公开协议研究与本人抓包，仅供学习交流与个人校园生活辅助使用；**不提供代签、自动签、模拟定位、人脸绕过或任何代操作**，请遵守学校规定及各平台服务条款。

## 📥 下载

**前往 [GitHub Releases](https://github.com/ywen3165-ui/CFU-HUB/releases/latest) 下载最新安装包 →**

- Android：下载 `CampusHub-beta1.1.apk` 直接安装（Android 8.0 及以上）
- 当前版本：**beta1.1**（versionCode 3，2026-12-29）
- 发布页：[Releases](https://github.com/ywen3165-ui/CFU-HUB/releases) · 源码自建见 [从源码构建](#-从源码构建)（`dist/` 是本地构建产物，不入库，请以 Releases 附件为准）

# 项目处于早期阶段，不完善，欢迎共同开发

## 项目简介

**赤峰校园通（CampusHub）** 是一个面向赤峰大学学生的第三方校园聚合客户端，把日常最常用的校园服务收进一个 Android App：学习通课程与课表、完美校园、趣智校园、天猫校园饮水机、到梦空间，以及快递取件、校历与校园地图、教务系统和学校官网入口。

- **纯本地运行**：没有自建中转服务器；账号、登录态、课表、设置全部保存在本机。
- **原生协议直连**：学习通、完美校园、趣智校园、天猫校园、到梦空间分别按其客户端协议实现，不套壳网页。
- **只做本人辅助**：签到、解锁饮水机、晚点名等操作都需要本人确认，不做自动打卡或代操作；遇到人脸识别、拍照上传等必须由官方 App 完成的校验，会引导去官方端完成。
- **两套界面风格**：内置「经典卡片」与「磨砂玻璃」两种风格，可在「我的 → 外观」即时切换；手机为底部半透明浮动 dock，宽屏（≥ 600dp）自动切为左侧导航栏。

当前版本 **beta1.1**（versionCode 3，2026-12-29）。安装包统一发布在 [GitHub Releases](https://github.com/ywen3165-ui/CFU-HUB/releases/latest)，`dist/` 为本地构建产物、不入库。

## 界面预览

> 开发过程截图（手机 360dp / 平板 800dp），最新界面以实际安装版本为准。

| 今日（磨砂玻璃） | 服务（磨砂玻璃） | 快递取件（深色） | 平板布局 |
|---|---|---|---|
| ![今日](docs/images/readme/today.jpg) | ![服务](docs/images/readme/services.jpg) | ![快递取件](docs/images/readme/express.jpg) | ![平板](docs/images/readme/tablet.jpg) |

## 核心功能

### 🏠 今日与整体界面

- **四个一级页面**：今日 / 课表 / 服务 / 我的；底部为浮动半透明 dock，内容可从下方滚过透出。
- **平板 / 宽屏适配**：宽度 ≥ 600dp 时 dock 自动变为左侧浮动导航栏，正文最大宽 920dp 居中，服务网格 3 / 4 / 5 列自适应。
- **今日页**：亮码入口、此刻卡片、今日课程时间线、常用服务（可编辑排序）、低频摘要；未登录学习通时显示紧凑登录引导。
- **外观**：「我的 → 外观」支持预设/自定义主题色、跟随系统/浅色/深色，以及「经典卡片」「磨砂玻璃」两套界面风格，修改即时生效并持久化。
- **全屏亮码**：校园码与洗澡使用码提供全屏亮码页（白底、临时提亮、倒计时、默认遮罩）。
- **应用图标**：桌面自适应图标与关于页图标已更换为自绘角色图标。

### 🎓 学习通

- **账号登录**：客户端走官方登录接口，登录态使用 Android Keystore 加密保存；不保存明文密码，不经过第三方服务器。
- **首页网格**：一级页为「紧凑账号卡 + 功能网格」；**我的课程**与**收件箱通知**下沉为独立二级页，课程详情（签到活动、作业、考试）保持逐级返回。
- **教务课表**：通过赤峰大学强智教务 SSO 自动获取；支持周次切换、回到本周、周六周日显示（可在课表设置关闭）、自定义背景图（选图后手动裁切/缩放 1.0x–4.0x，默认 Fit 完整显示不自动裁切）、课程详情与完整信息开关。
- **课堂签到**：支持普通、手势、签到码、位置、二维码等签到活动的查询与本人确认提交（部分类型为预检/需官方端完成）。
- **晚点名打卡（智慧学工查寝定位）**：每天 22:30–23:30；主动请求新鲜定位（GPS + 网络，带精度/来源/时间与缓存标注），统一转换为百度 **BD-09** 坐标后按圆形或 `path` 多边形围栏判定；提供可折叠「定位诊断」。要求人脸识别/拍照上传时状态明确标为「需人脸识别 · 请到官方完成」「需拍照上传 · 请到官方完成」，并一键拉起官方学习通或智慧学工移动端；**不伪造定位、不绕过人脸校验**。
- **通知 / 作业 / 考试**：近 30 天通知（二级页）；作业列表、多题型详情与本人提交（单选/多选/判断/填空/简答，支持拍照/相册多图、文件附件、录音与修改重交）；考试列表。

### 🍚 完美校园

- 密码 / 短信验证码登录（绑定本机设备）。
- 余额与近 60 天消费流水（只读）。
- **校园码**：17 开头 26 位动态码，可全屏亮码到食堂/商户扫码（算法与官方客户端对拍一致）。

### 🚿 趣智校园

- 手机号密码 / 短信验证码登录。
- **洗澡使用码**：8 位使用码查看、开关、候选换码、修改领取与生效倒计时。
- 水控设备开阀 / 关阀 / 结算、吹风机套餐、余额、账单（部分写操作需绑定设备 MAC/SN 后现场验证）。

### 🚰 天猫校园（直饮水机）

- **实时扫码导入设备**：CameraX 预览 + ZXing 连续识别饮水机二维码；相册选图与手动输入设备号兜底。
- 设备本机保存（最多 30 台）、查询设备详情、解锁接水、暂停/结束；解锁后需人在机器上按「开始/出水」键。
- **登录态**：天猫校园登录链路依赖官方 appkey 与 SecurityGuard 签名，第三方无法纯协议生成；当前使用官方天猫校园 `.confong.cn` 域的 `cookie2`（约 24 天有效），支持粘贴 Cookie 导入、Keystore 加密保存；root 设备可尝试直接从官方 App 读取。仅支持直饮水机（免费 0 元结单），不涉及洗浴计费设备与蓝牙门锁。

### 🎯 到梦空间（第二课堂）

- 网页扫码登录（官方 Web 协议 + CookieJar），查看活动列表、我的报名、已签到、我关注的、积分与成绩单（有数据时展示）。
- 活动报名、签到等操作以官方服务端结果为准。

### 📦 快递取件

- **身份码直达**：菜鸟身份码、淘宝身份码、拼多多身份码。
- **待取快递**：抖音（含极速版）、淘宝、拼多多、京东，按「深链 → 打开对应 App → 网页兜底」顺序尝试。
- **取件码备忘**：本地手动记录驿站/取件地点、取件码、备注，支持一键复制与删除；只保存在本机，不读短信、不联网、不保存平台账号。

### 📅 校历与校园地图

- **交互式校历**：内置赤峰大学 **2026–2027 学年**校历 JSON（第一学期 2026-08-31 起 20 周，寒假 2027-01-18–02-28；第二学期 2027-03-01 起 19 周，暑假 2027-07-12–08-29），离线可用；支持学期切换、当前周次、下一事件倒计时、按日期排序的事件时间线与倒计时。
- **官方校历**：应用内 WebView 打开赤峰大学官网《2026-2027学年校历》原文。
- **校园地图**：内置《赤峰学院校园示意图》（易班学生工作站制），应用内全屏查看，支持双指缩放 1x–4x、拖动与复位。
- 教学周按学校官方周历口径（周一～周日成行）锚定，不依赖学习通登录。

### 🌐 校园资源

- **教务系统**：内置 WebView 打开 `cxjw.cfu.edu.cn`。
- **学校官网**：内置 WebView 打开 `www.cfu.edu.cn`。
- **关于 / 免责声明与隐私**：版本、开发者、仓库地址、检查更新（GitHub Releases 预留）与免责声明三级页。

## 服务与能力

| 服务 | 已实现能力 | 当前状态 |
|---|---|---|
| 学习通 | 登录、我的课程、教务课表、签到、晚点名打卡、通知、作业、考试 | 已实现；核心协议 2026-12-26 真机验证。学习通新首页网格与晚点名定位修复（2026-12-29）通过编译与单测，等待窗口期真机复测 |
| 完美校园 | 登录、余额、近 60 天流水、26 位校园码 | 已实现；真机验证（短信登录、余额、流水、校园码逐位一致） |
| 趣智校园 | 登录、洗澡使用码、水控/吹风、余额、账单 | 已实现；使用码全流程真机验证；开阀/吹风待绑定设备后现场验证 |
| 天猫校园 | 直饮水机扫码导入、设备查询、解锁、暂停/结束、设备管理 | 已实现；页面流程、扫码识别与设备查询真机验证；登录态需导入 Cookie，解锁待本人设备实测 |
| 到梦空间 | 扫码登录、活动列表、我的报名、已签到、我关注的、积分 | 已实现；网页扫码与只读数据真机验证；成绩单/学分证书以学校数据为准 |
| 快递取件 | 身份码快捷入口、待取快递深链、本地取件码备忘 | 已实现；深链与网页兜底依赖手机已安装对应 App |
| 胖乖生活 | — | 仅服务声明占位，未开始接入 |

> 说明：2026-12-27 之后的设计重构、双界面风格、快递取件、校历与地图、学习通首页网格、晚点名坐标修复等改动目前仅通过 `:app:assembleDebug` 与对应模块单测，尚未逐页真机复测；协议类功能以实际接口返回为准。

## 最近更新

**2026-12-29 · beta1.1（versionCode 3）**

- **学习通首页网格化**：一级页改为「顶栏 + 紧凑账号卡 + 功能网格」，我的课程与收件箱通知下沉为二级页，修复登出/重登时在途请求竞态。
- **晚点名打卡修复**：改为主动获取新鲜定位，按官方智慧学工使用的 BD-09 坐标对齐 WGS-84 → GCJ-02 → BD-09，支持多边形围栏与 `path`；修正「需人脸识别」时仍显示「可以打卡」的问题，改为跳转官方完成。
- **校历与地图**：重做「校历与地图」页，内置赤峰大学 2026–2027 校历、官方校历 WebView 与可缩放校园示意图。
- **界面与交互**：手机底部半透明浮动 dock、平板左侧导航栏、服务网格自适应列数；「经典卡片 / 磨砂玻璃」双界面风格；快递取件服务（参考湖理校园通）；课表默认显示周末与背景手动裁切；新应用图标。
- **其他**：移除闪动校园相关模块与入口；天猫校园「应用内网页登录」「剪贴板导入」作为实验分支开发中，尚未并入 `main`。

更早的逐日变更记录见 [`docs/design/redesign.md`](docs/design/redesign.md) 与 [`docs/progress-checklist.md`](docs/progress-checklist.md)。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / 构建 | Kotlin 2.1.21、AGP 8.9.1、Gradle 8.11.1、JDK 17 |
| UI | Jetpack Compose（BOM 2024.12.01）+ Material 3、Navigation Compose、单 Activity |
| 网络 | OkHttp 4.12（各服务独立客户端与 CookieJar）+ kotlinx.serialization |
| 存储 | DataStore Preferences、Room、Android Keystore AES-256-GCM 凭证加密 |
| DI / 异步 | Koin 4、Coroutines / Flow |
| 扫码 / 相机 | CameraX 1.4.2 + ZXing core 3.5.3 |
| 平台 | Android only，minSdk 26（Android 8.0）/ compileSdk 36 / targetSdk 36 |

## 项目结构

```
CampusHub/
├── app/                  # Application、MainActivity、根导航、半透明 dock / 平板 rail
├── core/
│   ├── common/           # AppInfo、CampusResult、SchoolConfig
│   ├── designsystem/     # 主题、经典/磨砂玻璃 token、卡片/列表/状态组件
│   ├── network/          # CampusHttp、CookieJar、ProtocolLog
│   └── data/             # Keystore 凭证、SettingsStore、Room
├── service/
│   ├── contract/         # CampusService / ServiceDescriptor / Capability
│   ├── chaoxing/         # 学习通 + 教务课表 + 智慧学工晚点名
│   ├── quzhi/            # 趣智校园
│   ├── tmall/            # 天猫校园直饮水
│   ├── wanxiao/          # 完美校园
│   ├── daomeng/          # 到梦空间
│   └── pangguai/         # 胖乖生活（占位）
├── feature/
│   ├── today/            # 今日
│   ├── services/         # 服务（网格/列表、快递取件、校历与地图、WebView）
│   ├── me/               # 我的、外观、关于、免责与隐私
│   ├── chaoxing/         # 学习通界面（首页网格、课程、签到、晚点名等）
│   ├── quzhi/ tmall/ wanxiao/ daomeng/
│   └── home/             # 早期首页（保留）
├── docs/
│   ├── design/           # 设计重构记录 redesign.md
│   ├── protocol/         # 各服务协议笔记与抓包结论
│   └── images/readme/    # README 截图
├── scripts/build-debug.sh
├── captures/             # 抓包记录（不含账号密钥）
└── dist/                 # 本地打包产物（.gitignore 忽略，不入库）
```

## 从源码构建

环境要求：

- JDK 17
- Android SDK Platform 36、Build-Tools 36.0.0、Platform-Tools
- `local.properties` 指向本机 SDK（`sdk.dir=...`）
- 工程路径包含中文时，AGP 会拒绝非 ASCII 路径；建议通过 Windows 目录联接（Junction）映射到 ASCII 路径构建

```bash
# 建立 ASCII 路径联接（已存在可跳过）
powershell -Command "New-Item -ItemType Junction -Path D:\CampusHubBuild -Target 'D:\CampusHubWorkspace\CampusHub'"

cd /d/CampusHubBuild
export JAVA_HOME=/d/DevTools/jdk-17.0.21.1+2
export ANDROID_HOME=/d/DevTools/sdk
export GRADLE_USER_HOME=/d/DevTools/gradle-home
./gradlew :app:assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

```bash
# 运行单元测试
./gradlew :service:chaoxing:testDebugUnitTest \
          :service:tmall:testDebugUnitTest \
          :service:quzhi:testDebugUnitTest \
          :service:wanxiao:testDebugUnitTest \
          :service:daomeng:testDebugUnitTest

# 或使用脚本
bash scripts/build-debug.sh
```

## 常见问题

**Q：不像人写的**
A：确实，AI写的

**Q：为什么天猫校园不能像学习通一样直接输账号密码/验证码登录？**
A：我没能搞定，天猫校园的产生会话链路需要官方 appkey/appid 与 SecurityGuard 签名，第三方无法用纯 HTTP 协议复刻。目前需要在官方天猫校园 App 登录后导入包含 `.confong.cn` 域 `cookie2` 的 Cookie（约 24 天有效），仅保存在本机并由 Keystore 加密。除了手动导入Cookie也尝试了应用内网页登录自动导入，没有成功，目前来说root导入体验是最好的

**Q：为什么晚点名打卡需要跳转到学习通？**
A：因为没有抓接口，欢迎大家贡献PR

**Q：课表、成绩、晚点名、余额等数据准确吗？**
A：数据直接来自学校教务系统或对应服务接口，以官方系统显示为准；接口与规则调整时相关功能可能暂时失效，需要更新协议实现。

**Q：数据会上传到哪里？**
A：没有自建服务器。账号/Cookie 加密保存在本机，课表、设置、取件码备忘只保存在本机；只会在你主动操作时与对应学校系统或第三方平台通信。

**Q：为什么XX功能打不开**
A：因为还没抓接口或者单纯占位

**Q：为什么没有闪动校园**
A：闪动校园要顶号，而且不能代替它的核心功能，没意义

## 声明与隐私边界

- **非官方作品**：本软件非赤峰大学官方作品，与学校及学习通、完美校园、趣智校园、天猫校园、到梦空间等第三方服务不存在隶属、合作、授权或赞助关系。
- **个人学习用途**：仅供学习、交流与个人校园生活辅助使用，不得用于商业用途、违法用途或对第三方系统进行干扰、滥用。
- **不代操作**：签到、报名、解锁设备、晚点名等均需本人确认；不提供代签、自动签、模拟定位、伪造坐标、人脸绕过、支付改写或在线充值。
- **本地化与凭据**：登录态/凭据使用 Android Keystore 加密保存，不写入日志、不上传自建服务器；课表、通知、设置仅存本机。
- **第三方接口风险**：学习通、教务系统、天猫校园等接口来自公开协议研究与抓包，可能随官方更新失效；因使用本应用产生的账号、数据或服务风险由使用者自行承担。
- **商标与素材**：涉及的高校、平台名称、图标与接口权利归各自权利人所有；如权利人认为内容不当，请联系维护者处理。
- **按原样提供**：本软件按「现状」提供，不作任何明示或暗示的保证，不对使用产生的直接或间接损失承担责任。

## 开源致谢

本项目协议与设计参考了以下公开项目，感谢作者们的分享（仅作学习研究参考，各仓库版权与许可归原作者所有）：

- [The-Brotherhood-of-SCU/Bugaoshan](https://github.com/The-Brotherhood-of-SCU/Bugaoshan) — 校历结构、我的/关于页、自适应导航与整体设计语言参考
- [25lwww/HBPU-Hub](https://github.com/25lwww/HBPU-Hub) — 半透明浮动 dock、快递取件入口、课表呈现与 README 写法参考
- [huverse/SuperXD](https://github.com/huverse/SuperXD) — 学习通协议、雾光视觉与「磨砂玻璃」风格配色参考
- [AneryCoft/course_helper](https://github.com/AneryCoft/course_helper)、[Sibuxiangx/LoveACE](https://github.com/Sibuxiangx/LoveACE)、[oNya685/UBAA](https://github.com/oNya685/UBAA)、[chiyuki0325/NEUPass](https://github.com/chiyuki0325/NEUPass) — 校园客户端功能与交互参考
- [lmc2007/TMallKey](https://github.com/lmc2007/TMallKey)（MIT）— 天猫校园直饮水协议与签名思路（原仓库已按权利方要求清空，本项目仅保留协议结论）
- [chuhe0719/QuickJump](https://github.com/chuhe0719/QuickJump) — 快递身份码与待取快递深链方案
- [fuqiuluo/wanxiao-campus](https://github.com/fuqiuluo/wanxiao-campus)、[yehu-imei/linyu](https://github.com/yehu-imei/linyu)、[Solbrilo/quzhi-campus-third-party](https://github.com/Solbrilo/quzhi-campus-third-party)、[trader-songyuan/daomengKJ](https://github.com/trader-songyuan/daomengKJ) — 完美校园、趣智校园、到梦空间协议参考

## 许可

本仓库暂未附带开源许可证，默认保留所有权利，仅供学习交流使用。参考或借鉴的上游项目请遵循其各自许可证要求。

---

**开发者**：ywen3165-ui · **版本**：beta1.1（versionCode 3，2026-12-29） · **仓库**：https://github.com/ywen3165-ui/CFU-HUB
