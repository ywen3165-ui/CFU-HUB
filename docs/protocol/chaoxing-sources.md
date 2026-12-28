# 学习通：GitHub 可复用实现对照表

更新：2026-12-26。原则：**通用协议全部移植 GitHub 成熟实现；只对学校私有接口（赤峰大学教务课表、晚自习打卡等）用自己的抓包。**

本地已 clone 的参考仓库放在仓库外目录（不纳入版本控制）：

| 仓库 | 语言 | 可移植内容 |
|---|---|---|
| `huverse/SuperXD` | Dart | `lib/toolbox/chaoxing/`：登录（`chaoxing_client.dart`）、加密常量（`chaoxing_crypto.dart`）、HTTP/CookieJar（`chaoxing_http.dart`）、**签到全套**（`chaoxing_signer.dart`、`chaoxing_sign_flow.dart`、`chaoxing_sign_sheet.dart`）、活动/课程（`chaoxing_activity.dart`、`chaoxing_lessons.dart`）、IM（`chaoxing_im.dart`）、设备信息（`chaoxing_device.dart`） |
| `AneryCoft/course_helper` | Dart | `lib/api/`：`login.dart`（网页/验证码/APP 登录、用户信息、二维码登录）、`course.dart`（课程列表、活动列表合并）、`sign_in.dart`（签到与验证码）、`active.dart`、`quiz.dart`、`lib/utils/encrypt.dart`（AES/RSA/设备码/**inf_enc** 算法常量） |
| `25lwww/HBPU-Hub` | Kotlin | `XuexitongActivity.kt`：学习通登录 WebView + Cookie 保存 + 通知聚合（作业/考试/通知卡片），可直接参考 Android 侧 WebView 登录与 Cookie 同步 |
| `lihe-he/xuexitong` | 文档 | `docs/protocol.md`：2026-11 实测校准的完整协议（登录、活动、反作弊链、6 类签到、云盘） |
| `DanMo661/xuexitong-cli` | Python | 课表/课程/资料/作业/考试/章节进度/通知/云盘 CLI + MCP，接口路径与参数命名参考 |
| `Han-maker-wp/xuexitong-cli-skill`、`Jane-o-O-O-O/xuexitong-skill` | Python | 作业列表/题目/选项/暂存答案/提交、课件下载 |
| `eric-gitta-moore/chaoxing-sign-app` | TS | 学习通第三方版（多账号、6 种签到）UI 流程参考 |
| `flutter_chaoxing`（pub.dev） | Dart | 请求签名（inf_enc / cxsign / RSA-SHA256）、passport2 登录、滑块求解、通知/成绩/作业/直播/课程内容/课表/消息 |

> 其中 `DanMo661/xuexitong-cli`、`lihe-he/xuexitong`、`eric-gitta-moore/chaoxing-sign-app`、`Han-maker-wp/xuexitong-cli-skill` 本轮因网络（GitHub 直连/代理 502）未 clone 成功，下次网络恢复后补；`SuperXD`、`course_helper`、`HBPU-Hub` 已在本地可读。

## 能力 → 来源映射

| 本客户端能力 | 主要移植来源 | 说明 / 与抓包的差异 |
|---|---|---|
| 加密/签名（登录、`inf_enc`、设备码、RSA） | `SuperXD chaoxing_crypto.dart` + `course_helper encrypt.dart` | **已移植**到 `service/chaoxing/.../protocol/ChaoxingCrypto.kt`：AES-CBC 登录、AES-ECB 设备码、`inf_enc = md5(query + "&DESKey=Z(AfY@XS")`、固定 token |
| 登录 + 账号信息 | `SuperXD chaoxing_client.dart`（fanyalogin + userLogin4Uname.do） | **已移植**到 `ChaoxingClient.kt`；参考项目里密码登录用 `fanyalogin`，验证码登录用 `passport2-api .../v11/loginregister`，二维码登录也有现成实现 |
| 我的课程 | `course_helper course.dart` | **已移植**解析逻辑：`backclazzdata` → `channelList[].content.{id,cpi} + content.course.data[0].{id,name,teacherfactor,imageurl}`，`state==0` 为在修 |
| 课程详情 / 章节 / 任务 | `SuperXD chaoxing_activity.dart`、`chaoxing_lessons.dart`、`course_helper course.dart` | 下一步移植：`gas/clazz`、`gas/clazzperson`、`get-course-setting`、章节/任务点 |
| 作业 / 考试列表 | 本轮抓包的新接口（`work/task-list`、`exam-ans/exam/phone/task-list`），解析参考 `HBPU-Hub` 通知/作业聚合思路；题目/提交参考 `xuexitong-cli`、`xuexitong-skill` | 参考项目未覆盖新路径；已抓到真实请求与 HTML 壳，需再补抓一次详情页 |
| 通知 / 收件箱 | `HBPU-Hub XuexitongActivity.kt`（通知聚合）+ 抓包 `notice.chaoxing.com/...` | 红点/分页拉取已抓包 |
| 签到（普通/位置/二维码/手势/拍照/人脸） | `SuperXD chaoxing_signer.dart` + `chaoxing_sign_flow.dart`、`course_helper sign_in.dart` | **核心移植对象**：preSign、stuSignajax、checkSignCode、手势码、face/photo 参数构造都已实现；待有真实活动时补抓验证 |
| 课堂活动列表 | `course_helper course.dart getActiveList`（新旧两个接口合并） | 旧 `taskactivelist` 已抓包；新 `/v2/apis/active/student/activelist` 在参考里 |
| 教务课表（赤峰大学） | **仅本地抓包** `docs/protocol/chaoxing-2026-12-26.md` | 学校私有：`cxjw.cfu.edu.cn/admin/api/getXskb`，SSO 从 `vkb.jw.chaoxing.com/admin/api/xxtlogin` 进入 |
| 晚自习打卡 | 未找到通用实现（各校自建） | 需要你指出学校入口，再抓包 |

## 原生 vs 参考的取舍

- 登录：先移植 `SuperXD` 的 `fanyalogin` 账号密码登录（已写入 `ChaoxingClient`）；如果账号触发滑块/验证码，则 UI 提供 WebView 登录页兜底（`HBPU-Hub` 同款思路），成功后在 WebView `CookieManager` 读取 cookie 注入 `CookieJar`。
- 课表：优先看 `SuperXD` 的 `kb.chaoxing.com/pc/curriculum/getMyLessons` 是否能直接返回课表（无需学校 SSO）；若返回的课表不含赤峰大学教务周课表，再用抓到的 `cxjw` 接口 + WebView SSO。
- 签到：按 `SuperXD` 的 signer 直接移植，不做"自动抢签/代签"，只做本人点击确认后的提交。

## 已落地的首批代码（2026-12-26）

- `service/chaoxing/.../protocol/ChaoxingCrypto.kt`：AES-CBC/ECB、MD5、`encParams`（inf_enc）、设备码
- `service/chaoxing/.../protocol/ChaoxingModels.kt`：`ChaoxingAccount` / `ChaoxingUnit` / `ChaoxingCourse`
- `service/chaoxing/.../protocol/ChaoxingClient.kt`：`login` / `fetchAccount` / `fetchCourses`（OkHttp + 共享 CookieJar）
- `service/chaoxing/src/test/.../ChaoxingCryptoTest.kt`：加密与 `inf_enc` 单元测试
- Koin：`chaoxingModule` 新增 `single { ChaoxingClient() }`

下一批：把 `SuperXD`/`course_helper` 的课程详情、活动列表、签到（preSign/stuSignajax）移植进来，并接 UI 登录页 → 我的课程页。


## 第二批落地（2026-12-26 · 活动与签到 + UI）

- `protocol/ChaoxingParsing.kt`：活动列表 / 签到详情 / preSign 状态 / stuSignajax 结果 / 签到码校验 / 学习通课表解析（纯函数，规则来自 SuperXD）
- `protocol/ChaoxingSessionStore.kt`：`ChaoxingCookieJar`（可序列化）+ `ChaoxingSessionStore`（Cookie / 账号 / 虚拟 OAID 走 Keystore 加密存储）
- `protocol/ChaoxingClient.kt` 新增：`fetchActivities`、`fetchActiveInfo`、`preSign`、`sign`、`checkSignCode`、`fetchLessons`、`restoreSession`、`logout`
- `feature/chaoxing/`：登录页 → 我的课程 → 课程签到活动 → 本人确认签到对话框（普通 / 手势 / 签到码 / 位置；位置使用真实系统定位，不伪造坐标）
- 不支持项明确降级提示：二维码扫码、拍照上传、人脸识别、滑块安全验证、晚自习打卡
- 单测：`ChaoxingCryptoTest` 4 项 + `ChaoxingParsingTest` 5 项，全部通过
