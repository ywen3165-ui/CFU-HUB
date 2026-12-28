# CampusHub 设计重构方案（P1–P4）

> 决策日期：2026-12-27。用户确认：① 首页改为「今日」聚合首页；② 分阶段推进；③ 系统色可自定义，默认 `#66CCFF`；④ 桌面小组件纳入 P4。
> 调研来源：GitHub 高校校园通/课表开源项目（25lwww/HBPU-Hub 湖理校园通、Inonvation/JUWPHub、huverse/SuperXD、2bitbit/oh-my-class-schedule、NS20060515/campuskit、GdeiAssistant-Android、weijianxian/fzu_assistant、dlam12138/UPCPocket、3beuml/ZZUPocket、Hutong1337/PalmZZU、dumixthestpd/sustech-mobile）。

## 1. 问题与目标

现状问题（已核对代码）：首页是 M0 骨架（指标卡 + 服务宫格 + 待抓包清单 + 接入原则）；「我的」是接入进度表；服务详情是能力矩阵，入口多走一层；各服务内页 `CampusTopBar` + `CampusCard` 堆叠，缺少统一的列表项、空态、错误态、骨架屏；课表只有列表/网格，没有「此刻/下一节」。

目标：首页回答「现在在哪、下一件是什么」；时效码类 1 次点击到达；低频查询收进目录；视觉先定 token 再铺页面。

## 2. 信息架构

底部导航 4 项：**今日 / 课表 / 服务 / 我的**。

- **今日**（按重要性分层）：顶栏（日期 · 第 N 周）→ 亮码区（校园码 / 洗澡码 / 饮水机）→ 此刻卡（正在上的课 / 下一节 + 倒计时）→ 今日课程时间线 → 常用服务（可编辑排序，持久化）→ 低频摘要（余额，仅已登录时）→ 页脚说明。签到/作业「待办条」放 P3。
- **课表**：七列 × 节次网格、周次切换、今日列高亮、重叠聚合角标、点击详情、「完整信息」「显示非本周」开关。
- **服务**：搜索 + 分组整行卡片（学习 / 生活 / 身份与支付）+ 登录状态；点击直接进入服务；未接入服务（如胖乖）进入说明页。
- **我的**：各服务登录态（已登录 / 待登录 / 过期，可去登录 / 重新登录 / 退出）、外观（主题色预设 + 自定义 `#RRGGBB`、深浅模式）、桌面小组件入口、备份与恢复、关于与免责声明、隐私说明。

## 3. 视觉与组件规范

- 主题：种子色推导整套 M3 语义色（浅色/深色各一套），默认 `#66CCFF`，可在「我的 → 外观」改；`SettingsStore`（DataStore）持久化主题色、深浅模式、常用服务。
- Token：卡片圆角 20dp、页面边距 20dp、1dp `outlineVariant` 描边、列表用 `Hairline` 分隔不套卡片；状态用「文字 + 颜色」（`StateTag`），不堆彩色底标签。
- 组件（`core/designsystem`）：`CampusPageScaffold`（含状态栏内边距）、`CampusGroupCard`、`CampusListItem`、`CampusChip`、`EmptyState`、`ErrorState`、`LoadingState`、`SkeletonRows`、`FooterNote`、`StateTag`、`QrSurface`（二维码恒白底 + 16dp 静区）、`CampusSpacing`。
- 状态六态：未登录 / 未同步 / 空 / 加载 / 失败 / 缓存过期；失败保留上次成功值并给「重试 / 去登录」。
- 码页：全屏白底、临时提亮并在离开时恢复、剩余有效秒数倒计时、默认遮罩需点击展开、`FLAG_SECURE` 禁截屏；不缓存二维码图片。

## 4. 不照搬

侧栏主导航、首页整周课表、整页横滑切 tab、悬浮胶囊 dock、两列平铺 11 项服务、11 色随机课程色、社区类功能、代签/刷课/模拟定位类实现。

## 5. 分阶段

| 阶段 | 内容 | 状态 |
|---|---|---|
| P1 | 设计系统与主题色；导航改 4 项；今日 / 服务 / 我的 页面 | 已完成（2026-12-27，m21） |
| P2 | 全屏亮码页（校园码 / 洗澡码）；此刻卡与今日课程 | 已完成（2026-12-27，m21） |
| P3 | 待办条（签到 / 作业 / 晚点名聚合 + 半屏详情）；各服务内页按模板收敛；底栏常驻；统一顶栏与 insets；QR 卡去硬编码深色 | 待办（下一步） |
| P4 | 桌面小组件（下一节 2×2 / 今明课表 4×2，只读本地缓存）；常用服务拖动排序；备份与恢复 | 待办 |

## 6. 约束

只处理本人账号；签到 / 作业 / 开阀等写操作需本人确认；不代做、不批量提交、不模拟定位；校园码与使用码仅本人使用；凭证 Keystore AES-256-GCM 加密，不外发。


## 7. P1+P2 落地记录（2026-12-27）

- 设计系统：`Theme.kt` 改为由种子色推导浅/深两套 `ColorScheme`（默认 `#66CCFF`，饱和度收敛到 0.35–0.72）；补 `headlineMedium`、圆角 token（卡片 20dp）、`CampusSpacing`；新增 `Patterns.kt`（`CampusPageScaffold` / `CampusGroupCard` / `CampusListItem` / `CampusChip` / `EmptyState` / `ErrorState` / `LoadingState` / `SkeletonRows` / `FooterNote` / `StateTag` / `QrSurface`）。
- 设置：`core:data` 新增 `SettingsStore`（DataStore）：主题色、深浅模式、常用服务；`MainActivity` 订阅后传给 `CampusHubTheme`。
- 今日页：新模块 `feature:today`（`TodayPresenter` + `TodayScreen`），复用根导航共享的 `ChaoxingTimetablePresenter`；此刻卡按 `periods` 时间计算正在上课 / 下一节倒计时；常用服务可勾选与上下移动并持久化；首页不显示二维码或完整使用码。
- 全屏码页：`WanxiaoCodeFullScreen`（二维码 = 26 位码本身，每 60 秒或窗口到期自动刷新，剩余秒数倒计时）与 `QuzhiUseCodeFullScreen`（8 位码、后三位高亮）；两者都默认遮罩 + 点击展开、`FLAG_SECURE`、临时提亮并在离开时恢复、不缓存图片。
- 服务页 / 我的页：搜索 + 分组整行卡片 + `StateTag` 登录状态，点击直接进入服务；未接入服务（胖乖）进入说明页；各服务 `sessionState()` 只读本地存储上报 `ACTIVE` / `LOGIN_REQUIRED`，`logout()` 调各自 client。
- 课表页：补当前节次整行高亮，课程色板收敛为固定 8 色。
- 验证：全量同步后 `:app:assembleDebug` 通过，6 个服务单测全部通过；dex 校验包含新界面与旧入口字符串；设备离线未真机验证。包：`dist/CampusHub-0.1.0-alpha-m21.apk`（sha256 `75ed09963946e50e43548d447629145a1c1da2b480e355ab42e8c208082f6bd2`）。


## 8. 「服务」页改为按服务聚合（2026-12-27 18:50，m22）

- 用户要求：服务页以「服务」为选项而不是软件；到梦空间聚合为「第二课堂」单独选项；学习通也可以作为单独选项；参考湖理校园通聚合校历、校园地图、教务系统、学校官网；校历与校园地图合并为一个选项。
- 新分组（`feature/services/ServicesScreen.kt`，`ServiceOption` + `ServiceTarget`）：
  - 学习：**学习通**（全部功能，进学习通流程）、**课表**（课表 tab）。学习通本身作为独立选项。
  - 第二课堂：**第二课堂**（到梦空间：活动报名 / 已签到 / 我关注的 / 学分成绩单）。
  - 生活服务：**校园码**（→全屏码页）、**校园卡余额与流水**（→完美校园）、**洗澡使用码**（→全屏码页）、**热水与吹风**（→趣智校园）、**饮水机接水**（→天猫校园）。
  - 教务与校园：**教务系统**（应用内 WebView `https://cxjw.cfu.edu.cn/`）、**校历与校园地图**（同一入口）、**学校官网**（应用内 WebView `https://www.cfu.edu.cn/`）。
- 行尾显示该服务对应软件的登录状态（已登录 / 待登录 / 登录态过期）；网页/本机类显示提供方（网页/本机/地图）。
- 校历与校园地图（`CampusCalendarScreen`）：页内上半部分为「本学期校历」——今天日期 + 当前周 + 全部周次与日期范围（来自教务 `zclist`，高亮本周；未登录学习通时给「去登录学习通」）；下半部分为「校园地图」——点击调用系统地图 `geo:0,0?q=赤峰大学`（无地图应用时 Toast 提示）。
- 应用内网页（`WebViewScreen`）：保留在应用内浏览，右上角「浏览器」可改用系统浏览器；非 http(s) 链接交系统处理；返回键先在网页内后退。
- 账号登录/退出仍集中在「我的」（账号天然按软件区分）。「今日」页常用服务仍按软件选择，未改动。
- 验证：`:app:assembleDebug` 通过，6 个服务单测全部通过，m22 dex 校验包含 学习通/课表/第二课堂/校历与校园地图/教务系统/学校官网/浏览器 等入口文案；设备离线未真机验证；`www.cfu.edu.cn` 与 `cxjw.cfu.edu.cn` 页面可达性未在真机验证（教务域名来自既有抓包）。


## 9. 服务页网格视图与审美调整（分支 `feature/services-grid`，2026-12-29，待审核）

- 参考项目：**不高山上 / Bugaoshan**（`The-Brotherhood-of-SCU/Bugaoshan`，四川大学校园助手）的「校园」页实现（`lib/pages/campus_page/`：`grid_card.dart`、`grid_view_switch.dart`、`item_accent.dart`、`section_header.dart`）。
- 借鉴点：分区标题用「4dp 主题色短竖条 + 加粗主题色文字」；功能入口用网格卡片（圆角卡片 + 柔和强调色图标容器 + 标题），每个功能绑定固定强调色（浅色 14% / 深色 24% 底色）；提供网格/列表切换并持久化；搜索框为胶囊形并带清除按钮。
- 变更：
  - `ServicesScreen.kt`：分区合并为 **学业**（学习通、课表、第二课堂）/ **生活服务**（校园码、校园卡、快递取件、洗澡码、热水吹风、饮水机）/ **校园资源**（教务系统、校历地图、学校官网）；默认 3 列网格（卡片宽高比 0.82，间距 12dp，短标题 `tileTitle`），卡片底部显示登录态/来源（已登录 / 待登录 / 网页 / 本机 / 地图）；右上角「列表 / 网格」切换；搜索为胶囊输入框；列表模式保留原整行卡片（含完整说明）。
  - `SettingsStore` 新增 `servicesGridView`（默认 `true`，DataStore 持久化）；`CampusHubRoot` 传入并回写偏好。
  - 强调色改用一组调和色板（对照 Bugaoshan `item_accent.dart` 的蓝/紫/青绿/琥珀/珊瑚等）。
- 分支：`feature/services-grid`（从 `main` 的 `43f8cc3` 切出）；未合并到 `main`，待用户审核。
- 验证：`:app:assembleDebug` 通过；6 个服务单测通过；分支包 `dist/CampusHub-0.1.0-alpha-m24-services-grid.apk`（sha256 `93483edc…06a15`，dist 不入库）；设备离线未真机截图。


## 10. 「我的」页改版与应用信息（分支 `feature/services-grid`，2026-12-29，待审核）

- 参考项目：**不高山上 / Bugaoshan** 的 `lib/pages/profile/`（`profile_page.dart`、`login_status_card.dart`、`profile_menu_card.dart`）：顶部主登录状态卡 → 信息/菜单卡。
- 改动：
  - **一级「我的」页**：顶部默认主账号卡「学习通」（大头像 + 已登录/待登录/登录态过期 + 账号名或引导文案 + 登录/打开/退出按钮）；其下保留「其他服务登录态」列表（完美校园/趣智校园/天猫校园/到梦空间，可去登录/退出）；再下方「设置与更多」菜单：外观、桌面小组件、备份与恢复、关于，点击进入二级页面；页脚显示应用名与版本。
  - **外观二级页** `AppearanceScreen`：主题色预设（40dp 色块 + 选中勾）、自定义 `#RRGGBB` 输入框、深浅模式分段选择，分区留白，解决之前「外观顶满一屏」的问题。
  - **关于二级页** `AboutScreen`：应用图标/名称「赤峰校园通」、当前版本、开发者「ywen3165-ui」、GitHub 项目地址（应用内网页打开）、**检查更新**（请求 GitHub `releases/latest`，解析 `tag_name` 与 `.apk` 资产；仓库未公开时 404 → 提示「项目尚未公开…」；发现新版本可跳转下载 APK，预留功能）、免责声明与隐私说明。
  - **桌面小组件 / 备份与恢复**：改为菜单入口 + 占位二级页。
  - 应用名 `app_name` 改为「赤峰校园通」；`versionName = "beta1.0"`、`versionCode = 2`；新增 `core:common AppInfo`（名称、版本、开发者、仓库地址、Release API）；`feature:me` 引入 OkHttp 用于检查更新。
- 验证：`:app:assembleDebug` 通过；APK badging 显示 `versionName='beta1.0'`、`application-label:'赤峰校园通'`；6 个服务单测通过；dex 文案校验通过；分支包 `dist/CampusHub-0.1.0-alpha-m25-me-redesign.apk`（sha256 `9fa25e03…c405`）。设备离线未真机截图。


## 11. 「关于」页改为参考不高山上的三段式，免责与隐私下沉三级（2026-12-29，待审核）

- 参考 `about_page.dart`：居中图标 + 应用名 + 一句话（**不使用卡片包裹**）→ 信息卡（每行一条：应用名称 / 当前版本 / 开发者）→ 链接与操作卡（每行一条：GitHub 项目地址 / 检查更新 / 免责声明与隐私）→ 居中页脚（应用名 · 版本、开发者）。
- 「免责声明与隐私」从关于页移除，改为三级页 `AboutLegalScreen`（纯文本分段，无大卡片），路由 `me/legal`。
- 「检查更新」改为单行入口，点击后请求 GitHub `releases/latest`，结果用 AlertDialog 呈现（未公开/已是最新/发现新版本并可下载最新安装包）。
- 改动文件：`feature/me/AboutScreen.kt`、新增 `AboutLegalScreen.kt`、`CampusHubRoot.kt`（新增 `me/legal` 路由）。分支包 `dist/CampusHub-0.1.0-alpha-m26-about-redesign.apk`（sha256 `e2e6c19f…4dca`，不入库）。


## 12. 课表 1:1 复刻不高山上呈现形式 + 自定义背景（2026-12-29，待审核）

- 参考源码：`lib/pages/course/main/course_page.dart`、`course_page_top_bar.dart`、`lib/pages/course/widgets/course_card.dart`、`grid_header.dart`、`grid_section_column.dart`、`grid_day_column.dart`、`course_grid_body.dart`、`lib/widgets/common/background_image_view.dart`、`lib/providers/app_config_provider.dart`。
- 对照参数：节次列宽 35dp、单周表头高 40dp、每节行高 72dp（默认 13 节可滚动）、课程卡背景不透明度 0.85、课程标题 13sp 粗体 + 地点/教师/周次 11sp、卡片圆角 8dp、卡片内边距 4dp、课程卡上下各留 1dp 间隙、默认隐藏周末（5 列，可在设置中开 7 列）、默认显示非本周课程（灰色半透明 + 「【非本周】」前缀，且不与本周课程槽位重叠）、表头有背景图时透明、无背景时 `surfaceContainerHighest`、日期用 `M-d`、今日列 `primaryContainer` 高亮 + 主题色加粗。
- 顶栏：第一行左侧 `2026/12/29` 日期（点击回到本周）+ 右侧 40dp 紧凑图标（刷新、课表设置）；第二行 `‹ 第 N 周 ›` + 「本周 / 回到本周」胶囊（窄屏两行，对照 `CoursePageTopBar` 的窄屏分支）。
- 背景：设置 → 自定义背景，从相册选图（`GetContent`）后复制到 `filesDir/timetable/background_<ts>.img`，路径存 `SettingsStore.courseBackgroundPath`；仅铺在表头与网格区域，亮色叠 30% 白 / 深色叠 35% 黑（对照 `backgroundImageOpacity=0.3`）；支持恢复默认。每次选图用新文件名以便重新解码。
- 课程色板：16 色高饱和调和色（橙/红/绿/紫/青/蓝/黄绿/粉/琥珀等），按课程名稳定取色；文字颜色按底色亮度自动取黑/白。
- 课表设置面板（ModalBottomSheet）：自定义背景（选择/更换/恢复默认）、显示周末、显示非本周课程、完整信息、刷新课表、打开学习通。
- 状态持久化：`SettingsStore` 新增 `courseBackgroundPath`、`courseShowWeekend`（默认 `false`）；`CampusHubRoot` 传给 `ChaoxingTimetableTab`。
- 验证：`:app:assembleDebug` 通过；6 个服务单测通过；m27 dex 文案校验（课表设置/自定义背景/恢复默认背景/显示周末/显示非本周课程/【非本周】 等）通过；`dist/CampusHub-0.1.0-alpha-m27-timetable-bugaoshan.apk`（sha256 `afc0c409…9c2d`）；设备离线未真机验证。


## 13. 模拟器逐页渲染验证与修复（2026-12-29，m28，分支 `feature/services-grid`）

- 验证环境：ApkStart 0.6.7（Android 14 模拟器，720×1280 @ 320dpi ≈ 360dp 宽，与手机同布局宽度）。ApkStart 默认「平板模式」会把密度压到 190dpi（≈606dp 宽），不代表手机，已在设置中关闭后验证；应用逐页 adb 截图检查。
- 已检查页面：今日（浅/深）、课表未登录空态、课表设置底部弹层、服务网格（浅/深）、服务列表（浅/深）、我的（浅/深）、外观（浅/深 + 切换）、关于、免责声明与隐私（三级）、校历与地图、学习通登录、完美校园登录、到梦空间扫码登录。
- 本轮修复：
  1. **服务页搜索框占位符折行**：占位文案改为「搜索服务或功能」并限制单行省略；输入框恢复正常 48dp 高度。
  2. **底部导航「服务」图标**：汉堡 Menu 改为自绘 2×2 四宫格 `ServicesGridIcon`。
  3. **深色模式状态栏/导航栏图标未反色**：`MainActivity` 按当前深浅模式设置 `isAppearanceLightStatusBars/NavigationBars`（原来深色下时间/电量几乎看不见）。
  4. **「待登录」状态颜色与操作链接同色**：`StateTag` 与 `ServicesScreen` 的 WARNING 色调改为 `onSurfaceVariant`，与「去登录」主色区分。
  5. **我的页其他服务顺序**：按 完美校园 → 趣智校园 → 天猫校园 → 到梦空间 → 胖乖生活（未接入放最后）排序。
  6. **今日页此刻卡登录空态过高**：由约 300dp 的大空态压缩为紧凑卡（头像 + 说明 + 全宽按钮），首屏可见「今日课程」与「常用服务」标题。
  7. **服务列表副标题普遍省略号**：精简各选项副标题（单行可完整显示），搜索匹配改用 `keywords` 字段保留「作业/签到/余额/流水」等关键词。
- 验证：`:app:assembleDebug` 通过，6 个服务单测通过；m28 在模拟器逐页截图确认上述修复生效；仍非真机验证。


## 14. 半透明浮动 dock、平板左侧导航与快递取件（2026-12-29，m30，分支 `feature/services-grid`）

- 参考：
  - **湖理校园通（HBPU-Hub）** 的浮动半透明 dock（底部居中、最大 420dp、圆角 32dp、surface 半透明、底部留白 96dp 供内容滚过）与快递取件页 `ExpressPage.kt`（菜鸟/淘宝/拼多多身份码、抖音/淘宝/拼多多/京东待取快递深链，深链 → App → 网页兜底；深链改编自 QuickJump，MIT）。
  - **不高山上（Bugaoshan）** 的 `adaptive_home_dock.dart`：宽屏用 `NavigationRail`（左侧）替代底部 `NavigationBar`，`home_dock_insets.dart` 用 InheritedWidget 只给滚动内容末尾留白、不改变 viewport 铺满（本实现用 `LocalDockInsets` + `DockContentFrame` 等价实现）。
- 导航改造（`app/CampusHubRoot.kt`、`core/designsystem/Dock.kt`）：
  - 手机（宽度 < 600dp）：底部浮动半透明 dock——圆角 32dp、最大宽 420dp、`surface` alpha 0.96（深）/ 0.95（浅）+ 底部渐变遮罩 + 阴影 + 1dp 描边；内容可滚到 dock 下方透出。
  - 平板/宽屏（≥ 600dp）：dock 移到左侧为浮动垂直导航栏（宽 84dp、圆角 30dp、顶部「赤」徽标 + 今日/课表/服务/我的），底部 dock 隐藏。
  - 顶层页面通过 `LocalDockInsets` 仅增加滚动内容底部留白（今日 / 服务 / 我的 LazyColumn、课表网格），并去掉此前 Scaffold `innerPadding` 与页面 `statusBarsPadding` 叠加导致的双重状态栏留白。
  - 平板下内容宽度上限 920dp 居中（`CampusPageScaffold` / `DockContentFrame`）；服务页网格列数随宽度自适应：<600dp 为 3 列、≥600dp 为 4 列、≥840dp 为 5 列。
- 快递取件（`feature/services/ExpressScreen.kt` + 服务页「生活服务 › 快递取件」入口）：
  - 身份码一键直达：菜鸟身份码（菜鸟裹裹）、淘宝身份码、拼多多身份码。
  - 待取快递：抖音待取快递（抖音/极速版）、淘宝待取快递、拼多多待取快递、京东待取快递；均按「深链 → 打开 App → 网页兜底」顺序尝试，失败时页面内提示。
  - 取件码备忘：本地手动添加「驿站 / 取件地点 · 取件码 · 备注」，列表支持一键复制、删除；存 `SharedPreferences("express_notes")`，不读短信、不联网、不保存平台账号。
- 验证：`:app:assembleDebug` 通过，6 个服务单测通过；模拟器（Android 14）实测：手机 720×1280@320（360dp）浅/深色与 1200×1920@240（800dp 平板）分别确认底部浮动 dock、左侧导航栏、4 列网格、快递取件页、添加取件码与未安装 App 的兜底提示；`dist/CampusHub-0.1.0-alpha-m30-dock-express.apk`。设备仍为模拟器，未真机验证。
- 已知取舍：未接第三方实时背景模糊库（如 Haze），半透明用「高 alpha + 底部渐变遮罩 + 阴影描边」实现；快递深链依赖手机安装对应官方 App，网页兜底实际跳转未在真机验证；未实现湖理的短信取件码自动读取与平台账号同步取件码（仅手动备忘）。


## 15. 两套界面风格（经典 / SuperXD）与应用内切换（2026-12-29，m31，分支 `feature/services-grid`）

- 参考：**SuperXD（huverse/SuperXD）** 的雾蓝配色与界面语言（`lib/theme/campus_palette.dart`、`campus_theme.dart`、README 截图）——柔和雾蓝/藕粉/暮紫渐变底、24dp 大圆角乳白半透明卡片（surface alpha ≈0.91、白描边 72%）、深蓝灰文字、白色磨砂悬浮底栏；第二风格命名「SuperXD 风格」。
- 设置：`core/data SettingsStore` 新增 `UiStyle { CLASSIC, GLASS }`、`AppSettings.uiStyle`（默认 CLASSIC）与 `setUiStyle`，DataStore 持久化；`MainActivity` 把 `UiStyle` 映射为 `CampusVisualStyle` 传给 `CampusHubTheme(style=…)`，切换立即生效。
- 设计系统（`core/designsystem/Style.kt`、`Theme.kt`）：
  - `CampusVisualStyle { CLASSIC, GLASS }`、`CampusStyleTokens`（卡片/分组卡/服务格子的圆角、颜色、描边）与 `LocalCampusStyle`。`CampusCard`、`CampusGroupCard`、服务页网格卡片、dock 全部改读 token。
  - **经典卡片**：现有 Material 3 实色卡片（18/20dp 圆角、outlineVariant 描边）、纯色背景、经典半透明 dock（alpha 0.95/0.96）。
  - **SuperXD 风格**：`superXdColorScheme` 把中性色/背景/表面换成 SuperXD 雾蓝值（浅色 bg #EFF3F5→#DFE7EE、surface #F6F9FC、onSurface #252D36；深色 #141A22→#1A2430、#263340、#E4ECF4），主题色仍由用户种子色推导；`CampusAppBackground` 画 fogSage/fogChampagne/fogPearl 三团雾光渐变；卡片 24dp 大圆角、表面 alpha 0.91（深色 0.88）、白描边；dock 更通透（alpha 0.93 浅 / 0.90 深）且选中项改为无实心胶囊、主色图标文字；服务页搜索框为乳白半透明胶囊。
- 外观页（`feature/me/AppearanceScreen.kt`）：新增「界面风格」区块，两张带缩小预览图的选项卡（经典卡片 / SuperXD 风格），点击即切换；「我的」里外观副标题改为「主题色 · 深浅 · 界面风格」。
- 验证：`:app:assembleDebug` 通过；模拟器（720×1280@320，360dp）实测 SuperXD 浅色/深色（今日、服务、外观）与经典风格深色切换均正常、可读；m31 安装包 `dist/CampusHub-0.1.0-alpha-m31-dual-style.apk`（sha256 ``）。未真机验证；SuperXD 风格未做背景实时模糊（依赖无 blur），用雾光渐变 + 乳白半透明近似。


## 16. 磨砂玻璃细节、应用图标与课表背景手动裁切（2026-12-29，m32，分支 `feature/services-grid`）

- **磨砂玻璃风格**：第二风格由「SuperXD 风格」更名为「磨砂玻璃」（外观页选项卡），仍是 SuperXD 雾蓝配色/渐变雾光/乳白卡片的视觉语言；该风格下底部 dock 外部区域改为**全透明**（去掉底部的横向渐变遮罩），只保留 dock 胶囊自身背景。
- **应用图标**：启动器图标换成用户提供的角色图（白底已抠除，生成自适应前景 `mipmap-*/ic_launcher_foreground.png`、渐变背景 `drawable/ic_launcher_background.xml`、旧式方形/圆形 `mipmap-*/ic_launcher.png|ic_launcher_round.png`）；「关于」页顶部图标同步改为该图。
- **课表默认显示周末**：`SettingsStore.courseShowWeekend` 默认改为 `true`（周六、周日 7 列），课表设置（二级界面）可关闭。
- **课表背景手动裁切**：选图后先进入「手动裁切背景图」弹窗（`BackgroundCropDialog.kt`）——初始 Fit 完整显示不自动裁切，支持双指缩放、拖动定位、滑杆 1.0x–4.0x 与「缩小/放大/重置」，裁切框比例取课表背景区域实际宽高比；确认后按框内画面生成 1080 宽 JPEG 并作为课表背景（`Surface` 叠层逻辑不变）。撤销了上一轮误加在课表网格上的缩放滑杆（`courseScale` 已移除）。
- 验证：`:app:assembleDebug` 通过，6 个服务单测通过；APK 资源校验包含各密度新启动图标与 about 图标、aapt2 badging `application-label:'赤峰校园通'`；`dist/CampusHub-0.1.0-alpha-m32-frosted-crop.apk`（sha256 `$sha`）。**本轮因 ApkStart 被关闭，未再起模拟器截图验证 UI**（磨砂玻璃 dock 去遮罩、裁切弹窗与启动图标实际渲染待下次运行/真机确认）。


## 17. 下线闪动校园（2026-12-29，m33，分支 `feature/services-grid`）

- 按用户要求整体移除「闪动校园 / 校园跑记录」功能：删除 `service:shandong` 与 `feature:shandong` 模块目录、`settings.gradle.kts` 与 `app/build.gradle.kts` 的模块引用、Koin `shandongModule`、`AppModule` 的 `ShandongService` 注册、`ServiceRegistry` 排序项、根导航 `shandong` 路由与 `openableServiceIds`、服务页「校园跑记录」选项、我的页「其他服务登录态」中的闪动校园，以及 `docs/protocol/shandong.md` 与对应单测结果。
- 验证：`:app:assembleDebug` 通过，剩余 5 个服务单测通过；APK 内无 shandong 资源/类/文案（dex 检索 Shandong/shandong/闪动/校园跑 均为 0）；`dist/CampusHub-0.1.0-alpha-m33-no-shandong.apk`（sha256 `1763a4c0d06f9f895158624ab83af118d13cf8e5a70b01f8f700de4cb05c74db`）。


## 18. 版本 beta1.1 与合并 main（2026-12-29）

- `app/build.gradle.kts`：`versionName = "beta1.1"`、`versionCode = 3`；`AppInfo.VERSION_NAME = "beta1.1"`（我的页、关于页与检查更新同步显示 beta1.1）。
- 安装包命名：`dist/赤峰校园通beta1.1.apk`（aapt2 badging 确认 `versionCode=3`、`versionName='beta1.1'`、label「赤峰校园通」，sha256 `d8773cbd3f039646c5f33849bcded425f93ecd4df63e469c6fa343027504504e`）。
- `feature/services-grid`（含 m28–m33 全部改动与闪动校园下线）合并入 `main`，并推送 `origin/main` 与 `origin/feature/services-grid`。


## 19. 参考不高山上重做校历系统（2026-12-29，m34，main）

- 参考不高山上 Bugaoshan：`assets/academic_calendar.json` 紧凑格式（eventTypes + semesters）、`AcademicCalendarService` 本地缓存→内置 asset→手动刷新远端、交互式校历（学期下拉/头卡/时间线/标签/倒计时）、官方校历 Tab、`AcademicCalendarSemester` 周次与学期结束日计算。
- 赤峰大学数据（2026-2027 学年，来自官网 2026-07-17《赤峰大学2026-2027学年校历》，`https://www.cfu.edu.cn/yxb/2026/0717/c1347a39661/page.htm`）：
  - 第一学期 2026-08-31（周一）起 20 周，第 20 周至 2027-01-17；寒假 6 周 2027-01-18 ~ 2027-02-28。
  - 第二学期 2027-03-01（周一）起 19 周，第 19 周至 2027-07-11；暑假 7 周 2027-07-12 ~ 2027-08-29。
  - 事件：两学期开学、中秋 2026-09-25、国庆 10/1-10/7、元旦 2027-01-01、寒假、清明 2027-04-05、劳动节 2027-05-01、端午 2027-06-09、暑假（法定节假日以学校当年通知为准）。
  - **周次口径修正**：不高山上 SCU 校历按周日～周六成行，但赤峰大学官方周历表是**周一～周日**成行，因此 `AcademicSemester.weekAnchor` 锚定到周一（`startDate.dayOfWeek.value - 1`）；第 W 周 = 锚点 + (W-1)*7 起 7 天，学期最后一天 = 锚点 + totalWeeks*7 - 1。
- 代码：
  - `feature/services/src/main/assets/academic_calendar.json`（新增，内置 2026-2027 两学期）。
  - `AcademicCalendar.kt`：模型 + 周次/事件激活/倒计时 + `AcademicCalendarRepository`（缓存 SharedPreferences「academic_calendar_cache」→ 内置 asset；右上角刷新拉取 GitHub Raw 同名 JSON，失败保留本地，空数据不写缓存）+ `OFFICIAL_CALENDAR_URL`。
  - `CampusCalendarScreen.kt` 重写：顶部「交互式校历 / 官方校历」胶囊切换；交互式含学期下拉（DropdownMenu）、学期头卡（第 N 周/距开学 N 天/已放假 + 开学日期/总周数 + 下一事件倒计时）、竖向时间线（圆点连线 + 标签：假期/开学/活动 + 日期区间 + 今天/进行中/还有 N 天/已过 N 天，当前事件高亮描边）、校园地图、页脚；官方校历用应用内 WebView 打开官网原文（支持返回键回退网页、右上角浏览器打开）。
  - 校历不再依赖学习通登录；`CampusHubRoot` 路由调用去掉 presenter/onOpenChaoxing 参数。
- 验证：`:app:assembleDebug` 通过；APK 确认包含 `assets/academic_calendar.json`（两学期）与 `AcademicCalendarRepository`/「交互式校历」「官方校历」文案；本地测试包 `dist/CampusHub-m34-calendar.apk`。ApkStart 仍未启动，未做模拟器截图验证。


## 20. 校园地图内置校园示意图（2026-12-29，m35，main）

- 采用用户提供的《赤峰学院校园示意图》（赤峰学院易班学生工作站 制，含第一版/第二版制作名单、学院楼宇图例、北门/东门/西门、明德大道等标注）；用 PIL 以相邻米色背景块修补清除右下角平台水印（未伤及正文文字），生成 1264×1502 JPEG。
- 资源：`feature/services/src/main/res/drawable-nodpi/campus_map.jpg`（新增 res 目录）。
- 页面：`CampusCalendarScreen` 的「校园地图 → 校园地图」由 `openMap` 跳系统地图改为打开应用内全屏 `CampusMapDialog`（深色底、Image Fit、双指缩放 1x–4x、单指拖动、复位、显示缩放百分比、关闭/返回键关闭）；列表副标题改为「赤峰学院校园示意图 · 支持双指缩放」，trailing「查看」；页脚补充图片来源。服务页该项副标题改为「校历日程 · 校园地图」。
- 验证：`:app:assembleDebug` 通过；APK 包含 `res/drawable-nodpi-v4/campus_map.jpg` 与 `CampusMapDialog` 相关类/文案；5 个服务单测通过；测试包 `dist/CampusHub-m35-campus-map.apk`（sha256 `7e7264509e90e09abc177fe5fd3d65f1d9665ae473f634537347c96b174eb0d2`）。未跑模拟器截图。


## 21. 晚点名打卡：定位修复与人脸/拍照引导（2026-12-29，已合并 main）

- **问题**（用户手机实测）：人在宿舍但本 App 显示定位在校园北门附近且「不在查寝范围内」；官方要求人脸识别时本 App 顶部仍显示「可以打卡」。
- **定位**：改为进入页面/点击后主动请求新鲜系统定位（`getCurrentLocation` / `requestSingleUpdate`，NETWORK + GPS，12 秒超时，2 秒宽限，仅超时回退 10 分钟内缓存并标注）；坐标系按官方 H5 证据对齐：智慧学工 H5 用百度地图（BMap），`qdwz` 为 BD-09，故 WGS-84 → GCJ-02 → BD-09 后再按圆（`range`）或多边形（`path`）判定。定位卡显示地址、原始经纬度、精度（±米）、来源、定位时间；精度 > 50 米或 > 半径时给出低精度提示与「重新定位」；不放宽范围判定、不伪造坐标。
- **状态与操作分清**：`pzyq.status=2` 状态卡显示「需人脸识别 · 请到官方完成」，`=1` 显示「需拍照上传 · 请到官方完成」，`bqfs!=1` 显示「非定位打卡 · 请到官方完成」；此时主操作按钮换成「打开官方学习通 / 智慧学工完成」（优先 `com.chaoxing.mobile`，未安装则浏览器打开 `xgxt.cfu.edu.cn/mobile/`），不再显示可点击的打卡按钮，也不显示矛盾的「可以打卡」。
- **信息层级**（按设计提醒「一页只做一件事、不要顶满首屏」）：状态卡（未到时间/已完成/可以打卡/需官方完成）→ 打卡要求卡（含范围摘要）→ 我的定位卡（仅可定位打卡时）→ 确认打卡按钮 → 可折叠「定位诊断」。`rawRows`、WGS-84/GCJ-02/BD-09 坐标、精度、距离、原始 `qdwz`/`pzyq` 全部收进默认折叠的诊断卡，仅用于排查截图，不提交服务器。所有组件沿用 `CampusCard`/`SectionHeader`/主题色 token，经典与磨砂玻璃风格均可读。
- **验证**：`:service:chaoxing:testDebugUnitTest` 通过（`ChaoxingGeoTest` 6 项 + `ChaoxingParsingTest` 22 项 + `ChaoxingCryptoTest` 5 项）；`:app:assembleDebug` 通过；未真机验证（待 22:30–23:30 窗口在宿舍实测新鲜定位、坐标对齐与官方端拉起）。

## 22. 学习通首页网格化与二级页层级（2026-12-29，已合并 main）

- 问题：学习通 `HomeScreen` 原为一条长 `LazyColumn`（顶栏 → 账号卡 → 教务课表 → 晚点名打卡 → 全部在修课程 → 全部近 30 天通知 → 页脚），信息过载、没有层级，违背「不顶满 / 一页只做一件事 / 长内容下沉二级」。
- 一级首页（`ChaoxingHomeScreen.kt` 的 `HomeScreen`）只保留 3 个区块：
  1. 顶栏 `CampusTopBar("学习通", 姓名 · 学校)`。
  2. 紧凑账号卡：圆形首字头像 + 姓名 / 学校 · UID + 右侧「退出登录」（保留原行为）。
  3. 功能网格：手机 2 列（2×2），宽屏（≥600dp）4 列；四个入口「我的课程 / 教务课表 / 晚点名打卡 / 收件箱通知」，副标题分别显示在修课程数、本周课程·赤峰大学教务、22:30–23:30·查寝定位、近 30 天通知条数（加载中显示加载状态）。卡片与 `ServicesScreen` 的 `ServiceGridTile` 同款：`LocalCampusStyle` 的 `tileShape / tileColor / tileBorder / dark`，1:1 等高，glyph 徽标「课」蓝、「表」绿、「点」橙、「信」紫，文字均用 `MaterialTheme.colorScheme`（经典 / 磨砂玻璃、浅色 / 深色均适配）。
  - 页脚保留一句「只支持本人账号的课程查看与签到，不提供代签、自动签或模拟定位。」
  - 数据预取：`controller.ensureHomeDataLoaded()` 在首次进入首页时后台触发一次 `loadCourses()` / `loadNotices()`（`homeDataRequested` 标记防重复，退出/重新登录重置）；加载失败仅在账号卡下方显示一行「部分数据加载失败 · 重试」，不再平铺大段错误。
- 二级页（同文件）：
  - 「我的课程」`CoursesScreen`：`CampusTopBar("我的课程", "在修课程 · 点击查看签到/作业")` + 带「刷新」的区块头 + 原课程卡片（课程名、教师 · 班级，点击 `openCourse`）；加载中、错误（重试 / 重新登录）、空态沿用原文案。
  - 「收件箱 · 通知」`NoticesScreen`：`CampusTopBar("收件箱 · 通知", "近 30 天 · 共 N 条")` + 带「刷新」的区块头 + 原通知卡片（标题、正文 3 行省略、时间）；加载中、错误（重试）、空态齐全。
- 路由与返回栈（`ChaoxingController.kt`）：新增 `ChaoxingStage.Courses` / `ChaoxingStage.Notices`，`ChaoxingFlow` 的 `when` 与 `BackHandler` 同步补齐；`openCourse` 记录 `courseReturnStage`（从课程列表进入回「我的课程」，首页直达回首页），`Work → Course → 课程列表 / 首页` 逐级返回；退出登录 / 重新登录 / boot 时重置该状态，原课表、晚点名、作业、签到流程不变。
- 验证：`:app:assembleDebug` 通过；`:service:chaoxing:testDebugUnitTest` 通过；未跑模拟器截图。
