# CampusHub 验收清单（监督基线）

建立：2026-12-26 12:50（supervisor 首次审查）。main 每次汇报或准备暂停时按此核查，只用可验证证据，不采信口述。

## 证据分级

| 级别 | 含义 | 可接受证据 |
|---|---|---|
| A 真实验证 | 真机 + 真实账号/设备走通业务闭环 | `.workbuddy/shots/` 截图（时间晚于对应 APK 构建）、`adb logcat` 无 FATAL、实际响应/数据 |
| B 仅构建/UI | 编译安装启动正常、页面能打开，但未接真实服务 | adb 安装时间、启动截图、构建日志 |
| C 仅代码/单测 | 协议代码 + 本地单测通过，未联网/真机 | 单测结果 XML/日志（须晚于最后一次改码）、协议说明文档 |
| D 只有声明 | 仅 ServiceDescriptor/README 文案，无协议代码与 UI | 无 |

**未达到 A 的能力不得在 README/汇报中写“已验证/真机联调通过/可用”，只能写“已实现未联网验证”。**

## 每个服务的验收门槛（全部满足才算完成）

1. 协议实现真实：`service/<x>` 有独立协议客户端（非仅 descriptor），字段/签名/金额单位有来源与说明，写入 `docs/protocol/<x>.md`。
2. 有 UI 入口：`feature/<x>` 存在，应用路由/服务详情可进入，含登录与核心操作，支付/开阀/签到类操作有本人确认。
3. 构建安装成功：`:app:assembleDebug` 成功、`adb install -r` 成功、输出 `dist/` 对应 APK 且 sha256 与 `app/build/outputs/apk/debug/app-debug.apk` 一致。
4. 验证：单测结果有据可查（在 ASCII 副本跑的结果需把日志/XML 同步回工程，不要把旧的失败 XML 留在工程里）；真机走通登录 + 至少 1 个只读核心能力（不依赖支付/验证码）+ 1 个写操作只用测试性/可撤销场景，截图时间晚于当次 APK 构建，`adb logcat -b crash` 无本包 FATAL。
5. 文档更新：README「当前阶段」、能力矩阵、`docs/protocol/<x>.md` 与真实状态一致；未验证项如实标注，不写“真机通过”。
6. 需要用户输入才能闭环的项（账号、短信验证码、支付确认、学校私有入口）单独列为“阻塞项”，不计入未完成。

## 当前状态（12:50 审查结论）

| 服务 | 协议 | UI | 构建/安装 | 验证 | 结论 |
|---|---|---|---|---|---|
| 学习通 | 真实（ChaoxingClient 545 行 + Crypto/Parsing/SessionStore） | 有（feature:chaoxing） | 成功，已装真机 | **部分 A**：登录/课程/通知/作业/考试真机走过（截图 cx_home/cx_course1/cx_course2/cx_sign_dialog1 为 12:17–12:20，与 m1 APK 12:21 时间接近需以重装后截图为准；cx_assign/cx_exams/cx_inbox 为 11:52–11:53，早于 m1 APK，**不能作为最终版验证**） | 未闭环：签到仅验证 preSign=已签到，未实际提交；作业/考试/通知最终版真机截图缺失；教务课表 SSO、晚自习打卡未实现；作业提交/考试作答标为 PARTIAL |
| 趣智校园 | 真实（QzxyClient 543 行，按 linyu 公开文档） | 有（feature:quzhi） | 成功，m2 APK sha `4801042d…` | **仅 B/C**：只有 qz_login.png（12:28）登录页截图；3 项单测只覆盖密码/SMS 签名/auth 参数；登录、设备、开阀、账单**从未联网验证** | 未完成（阻塞：需用户趣智账号或短信验证码 + 水表 MAC/SN） |
| 天猫校园 | **D 仅声明** | 无 | 仅随骨架构建 | 无 | 未开始（官方 App 已装，参考仓库已就位） |
| 完美校园 | **D 仅声明** | 无 | 仅随骨架构建 | 无 | 未开始（官方 App 已装） |
| 到梦空间 | 真实（DaomengClient 310 行 + Crypto 114 行，按 dream-monitor 协议） | 有（feature:daomeng） | 成功，m3 APK sha 010ec355… 已装 12:56:56 | **仅 C**：4 项单测通过，真机因锁屏/无账号未启动验证；且 CampusHubRoot.kt 有重复 `composable("daomeng")` 与重复 when 分支，可能启动/导航异常 | 已实现未验证，需先修重复路由并真机启动确认 |
| 胖乖生活 | **D 仅声明** | 无 | 仅随骨架构建 | 无 | 未开始（官方 App 已装） |

## 已发现的不实/夸大点（要求更正）

1. README 顶部“学习通已接入登录/…/签到（本人确认）…真机联调通过”未说明签到未实际提交、作业/考试/通知最终版未截图验证；应改为如实措辞。
2. 服务能力矩阵写“参考就绪”，但 5 个服务只有 34 行 descriptor，无任何协议代码与 UI，与“参考就绪”易混淆；应标明“未开始”。
3. 工程内 `service/chaoxing/build/test-results/` 残留 04:04 的失败 XML（1 test, 1 failure）；单测实际只在 ASCII 构建副本运行，工程内无最新结果证据。要求把最终单测日志/结果同步回工程并清掉失败残留。
4. 项目工作日志保存在仓库外的本地 `.workbuddy/memory/` 目录（不入库）。

## 下一步应推进（不需用户输入，先做）

- 天猫校园（tmall）：按 `lmc2007/TMallKey` + 已有 `captures/` 中可能存在的抓包先移植协议 + UI；无账号时可做协议单测 + 真机登录页验证。
- 到梦空间 / 胖乖 / 完美校园：先读 `reference/` 对应仓库，逐个落协议与 UI。
- 每次汇报时 main 需列出：本周期新增/修改文件、APK sha256、安装时间、新增截图文件名、单测结果路径、哪些能力只是“已实现未验证”。

## 第二轮审查（13:05）

已核实：
- 到梦空间协议/UI/单测 4 项真实；docs/test-results 归档 4 份全绿（学习通 11、趣智 3、到梦 4）；m3 APK sha 与 app-debug 一致，设备 lastUpdateTime 12:56:56。
- 官方 App 已装：com.klcxkj.zqxy（趣智）、com.qiekj.user（胖乖）、com.skyplatanus.crucio（到梦）、com.newcapec.mobile.ncp（完美）、com.tmall.campus.and（天猫）。
- 锁屏属实：mCurrentFocus=NotificationShade，截图 lock_check.png（15KB 与历史锁屏一致）。

新发现问题（要求 main 修复）：
1. `app/.../CampusHubRoot.kt:153-170` 重复注册 `composable("daomeng")`，`:193-194` 重复 `"daomeng"` when 分支；m3 APK 装后从未启动，可能启动即崩。删除重复并向主干 `git`/干净构建后重装验证。
2. README「服务与能力矩阵（M0 声明）」仍把天猫/胖乖/完美写成“参考就绪/部分就绪”，与无任何协议代码的事实不符；必须改为“未开始”。
3. 已验证项只到 C，不得在交接/汇报中把到梦、趣智写为“可用”。

判定：仍可自主推进（修 bug + 实现剩余 4 服务），暂不向用户汇报；待剩余 4 服务代码/UI/单测就绪后统一汇报并索取解锁 + 各平台账号。

## 需要向用户汇报/索取的最小信息（仅这些）

- 趣智 / 天猫 / 完美校园 / 到梦空间 / 胖乖：各平台可用账号（或短信验证码配合），以及设备 MAC/SN、学校/校区选择。
- 需本人操作的场景：真实签到、开阀/取水/吹风机、刷饭卡 NFC、跑步开始（需用户在手机上确认）。
- 无法从公开资料获取的学校私有入口（如晚自习打卡）。


## 第三轮复核（2026-12-28 19:40，提交推送后）

### 复核结论（按本清单门槛）

| 项 | 结论 | 证据 |
|---|---|---|
| 协议实现真实 | 5 个服务满足（学习通/趣智/天猫/到梦/完美）；胖乖仅声明（未开始） | `service/*/protocol`、`docs/protocol/*.md` |
| UI 入口 | 6 个服务有 `feature/*`；胖乖无（仅说明页） | `feature/`、`CampusHubRoot.kt` |
| 构建/安装 | 构建通过（m23 sha256 `afb9f4a7…` 与 `app-debug.apk` 一致）；**m19–m23 未执行 `adb install`**（设备离线） | `dist/`、构建日志 |
| 单测 | 10 个测试类共 74 项全部通过（2026-12-28 重跑，`docs/test-results/` 已同步为本次结果） | `docs/test-results/*.xml` |
| 真机验证 | **最新停在 m18（12-27 01:19）**；m19–m23 的重构/新页面/实时扫码均未真机验证，README 已如实标注 | README 文首、`docs/design/redesign.md` |
| 文档一致性 | README 状态/路线图/页面描述已更新；`docs/progress-checklist.md` 补本轮复核 | README、本文档 |
| 已修复 | ① 主工程 `service/chaoxing/build/test-results/` 的 12-26 失败 XML 已删除；② `docs/test-results/` 全部换为 12-28 通过结果；③ `.gitignore` 去重并补 `*.jks`/`*.keystore`/`.env`/`*.log` | 本次提交 |
| Lint | `:app:lintDebug` 通过：**0 errors, 3 warnings**（allowBackup 弃用提示、mipmap-anydpi-v26 目录冗余、自适应图标缺 monochrome） | `docs/test-results/lint-summary.md` |

### 仍待处理（建议，未阻塞私有仓库使用）

1. **隐私/敏感数据**：当前跟踪文件已脱敏（真实账号/设备/密钥/本地环境信息统一放入本地 `docs/private/`，已 gitignore）；旧提交历史仍包含原始内容，若仓库改为公开或分享前需用 `git filter-repo` 重写历史。提交前由 `.githooks/pre-commit` + `scripts/check_privacy.py` 拦截常见隐私格式。
2. **LICENSE / 第三方声明**：仓库无 LICENSE；协议与界面参考了多个开源项目（README「参考仓库」已列出来源），分发前需补 LICENSE 与 NOTICE，并确认各参考项目许可（Apache-2.0 / MIT 等）的署名要求。
3. **CI**：无 GitHub Actions；建议补「单测 + assembleDebug」工作流。
4. **死代码**：`feature:home`（M0 旧首页）已无路由引用但仍被 `settings.gradle.kts` 与 app 依赖；建议删除。
5. **跨 feature 依赖**：`feature:today`、`feature:services` 依赖 `feature:chaoxing`（复用课表 presenter）；后续可把 `ChaoxingTimetablePresenter` 抽到共享层降低耦合。
6. **测试覆盖**：新增的 `sessionState()`、`TodayPresenter`、`QrScannerScreen`、`CampusCalendarScreen` 尚无单测/仪器测试。
7. **仓库名**：GitHub 仓库名为 `-`（中文名「校园通」被 GitHub 转换），可改为 `CampusHub` 提升可读性（改后需更新本地 `origin`）。
