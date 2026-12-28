# 学习通 · 赤峰大学教务课表 与 签到实测（2026-12-26）

## 1. 赤峰大学教务课表（已真机验证）

App 内 WebView 的 SSO 链路可用纯 HTTP 复现（`ChaoxingClient.fetchJwTimetable`）：

1. `GET https://v1.chaoxing.com/mobile/openRecentApp?incode=cfxyxs&mappId=20850530`
   - 带学习通会话 Cookie（`_uid/UID/xxtenc/vc3/uf/_d…`）、`X-Requested-With: com.chaoxing.mobile`、WebView UA
   - → `302` `https://vkb.jw.chaoxing.com/admin/api/xxtlogin?loginUrl=…&wfw_token=…&uid=…&fidEnc=…&mappIdEnc=…&wfwEnc=…&mappId=20850530&state=…`（动态参数由服务端生成，无需自行拼）
2. `GET xxtlogin`（同一 CookieJar）→ `302` `https://cxjw.cfu.edu.cn/admin/login2?role=xs&url=%2Fadmin%2Fapi%2FgetKbxx&enc1=<长hex>`
3. `GET login2` → `302` `https://cxjw.cfu.edu.cn/admin/api/getKbxx?role=xs&cpdx=`，同时下发教务 Cookie：`345978userinfo`、`345978UID`、`345978enc`、`puid`、`username`、`jw_uf*`（约 1 小时有效）、`route` 等
4. `GET getKbxx` → 200 HTML，隐藏域解析：
   - `id="xnxq"` → 学期（本次 `2026-2027-1`）
   - `id="userId"` → 教务加密学号串（80 位 hex，页面内嵌）
   - `id="xqid1"` → 校区筛选（`""` 表示全部）
   - `id="role"` → `xs`
5. `POST /admin/api/getZclistByXnxq`（form：`xnxq, role, userId, xqid`，`X-Requested-With: XMLHttpRequest`，`Referer: getKbxx 页面`）
   → `data`：
   - `dqzc`：当前周（本次 17）
   - `zclist[{zc, rqfw, minrq, maxrq}]`：20 周及日期范围（如 `17 → 12.21-12.27`、`minrq=2026-12-21`）
   - `jcsjszList[{jc, kssj, jssj}]`：10 节时间（08:00-08:45、08:55-09:40、10:00-10:45、10:55-11:40、14:30-15:15、15:25-16:10、16:30-17:15、17:25-18:10、19:00-19:45、19:55-20:40）
   - 另有 `jsxq, xqList, kbxssj, bpkkc`
6. `GET /admin/api/getXskb?xnxq=&userId=&xqid=&week=&role=xs` → `{ret:0,data:{kckbData:[...]}}`
   - 每条为一节课：`kcmc` 课程名、`tmc` 教师、`croommc` 教室、`jxlmc` 教学楼、`xingqi` 星期(1-7)、`djc` 节次、`zc`/`zcstr` 周次、`xqmc` 校区、`xf` 学分、`ksxs` 考核方式、`jxbzc` 授课班级、`kcbh` 课程编号、`jxbid/pkid/id` 等
   - 同一门课连续节次是两条记录（如周一 3、4 节），UI 合并为「第3-4节」，时间取 `jcsjszList` 起止
   - 真机结果（第17周，14 条合并为 8 个上课块）：周一 大学英语A(Ⅰ) 3-4 节 / 高等数学C（Ⅰ） 5-6 节 / 大学体育Ⅰ-塑形减脂 7-8 节；周二 无机及分析化学 3-4 节（实验楼0211）；周三 形势与政策 5-6 节（16-19周）；周四 高等数学C（Ⅰ） 3-4 节（单双周 5,7,…,19周）；周五 军事理论 9-10 节
   - 切「上一周」到第16周验证：12.14-12.20，形势与政策出现、部分课程变化；「本周」按钮回到第17周

实现位置：`ChaoxingClient.fetchJwTimetable / openJwSession / jwCall`，模型 `ChaoxingJwTimetable / ChaoxingJwLesson / ChaoxingJwPeriod / ChaoxingJwWeek`，解析 `ChaoxingParsing.parseJwLessons / jwWeeksText`（含单测）；界面 `TimetableScreen`（周次切换、今天标记、无课提示）。

## 2. 签到真实提交实测（2026-12-26 16:14 / 16:19）

测试方法：本人账号在官方学习通 App 新建课程 `CheckinTest`（默认班级，邀请码 64614492），再用同一账号通过邀请码以学生身份加入班级；在官方 App 教师端「班级 → 底部发起活动 → 课堂活动 → 签到」分别发起普通签到与签到码签到，然后用本 App（protocol `fetchActivities → fetchActiveInfo → preSign → sign`）提交。

- **普通签到**（16:14，30 分钟）：
  - 本 App 活动列表出现「普通签到 · 进行中」；打开弹窗 `preSign` 返回「可签到」；点「确认签到」→ `pptSign/stuSignajax` 返回成功 → 弹窗显示「✓ 签到成功」
  - 再次打开弹窗：`preSign` 返回「已签到」，按钮禁用并提示「这场签到已经完成了，无需重复签到」
  - 官方 App 教师端核对：「普通签到 · 已签：1 · 签到率 100%」
- **签到码签到**（16:19，签到码 2026）：
  - 弹窗要求输入签到码 → `checkSignCode` 通过 → `stuSignajax` 返回成功 → 「✓ 签到成功」
- 未实测：手势（同一 `signCode` 链路，理论一致）、位置（需在教师设定范围内，未伪造定位）、二维码（需扫码 enc）、拍照/人脸（不支持，提示去官方客户端）。

已知：活动列表的 `userStatus` 不能可靠表示已签到（参考 SuperXD 实测与本次观察），已签到状态以 `preSign` 为准。

## 3. 晚点名打卡（= 智慧学工「查寝定位打卡」，已真机验证查询；提交待 22:30 窗口实测）

用户确认「晚自习打卡」实际指学习通 → 应用中心 → 赤峰大学智慧学工 → 宿舍管理 →「晚点名打卡」，页面标题为 **查寝定位打卡**（`https://xgxt.cfu.edu.cn`，每天 22:30–23:30）。抓包：`captures/capture-<时间>.jsonl`。

### 3.1 认证：学习通 Cookie 换智慧学工会话（纯 HTTP 可复现）

```
GET https://passport2.chaoxing.com/api/otherdomaincookie
    ?domain=https%3A%2F%2Fxgxt.cfu.edu.cn%2Fpassport
    &backurl=https%3A%2F%2Fpassport.sso.../apis/login/setOk.do%3FspeFid%3D345978%26fid%3D345978
    &fid=345978                                         （带学习通会话 Cookie、WebView UA）
 → 302 https://xgxt.cfu.edu.cn/passport/api/302ohterdomain?e=…&time=…&enc=…&backurl=…
 → 302 https://sso.chaoxing.com/apis/login/setOk.do?speFid=345978&fid=345978
       并在 302 上下发 .cfu.edu.cn Cookie：fid、345978userinfo、345978UID、345978enc、route、JSESSIONID
GET https://xgxt.cfu.edu.cn/pedestal/user/ermLogin
 → {"success":true,"data":{"token":"eyJhbGciOiJIUzUxMiJ9…"}}   // 之后所有 xgxt 接口带请求头 x-token
```
其它头：`User-Agent: <WebView UA>`、`X-Requested-With: com.chaoxing.mobile`、`Referer: https://xgxt.cfu.edu.cn/mobile/`。
实测（Python 独立脚本 + App 真机）：学习通已登录 Cookie 可直接换到 xgxt 会话，无需 WebView。

### 3.2 查询当前状态

`GET https://xgxt.cfu.edu.cn/housemaster/sg/roomCheckPunch/getStudentInfo?cqfs=1`（头 `x-token`）

- 不在时间窗（实测 16:2x/16:4x）：
  `{"success":false,"code":20001,"message":"未到查寝时间（2026-12-26 22:30--2026-12-26 23:30）","data":{}}`
- 在时间窗（据前端 chunk `61123.a28227b0.js`）：
  `data = { cqrq:"2026-12-26", batch:{ id, ldId, cwId, xsId, bqfs, cqjssj, wgjssj, wgjssjlx, qdwz, pzyq, sfyxtsdk, tsdkxz, … }, result: null | { jg, sj, pcId, cqrq } }`
  - `batch.id` 查寝批次；`ldId/cwId/xsId` 楼栋/床位/学生；`bqfs=1` 定位打卡（其它值不是定位打卡方式）
  - `cqjssj` 正常截止 HH:mm；`wgjssj` 晚归截止 HH:mm
  - `qdwz` 是 JSON 字符串（`[{lng,lat,range,…}]`，查寝范围点与半径米）
  - `pzyq` 是 JSON 字符串 `{status:"0"|"1"|"2", rules:[{name,checked}], faceThreshold}`：0 无需拍照/人脸；1 需上传照片；2 需人脸识别
  - `result.jg`：已打卡结果（1=在寝/按时，2=晚归…）；`result.sj` 打卡时间

### 3.3 提交打卡（按前端 JS 实现，窗口内待实测）

前端 `clockIn` 逻辑（chunk `61123`）：

```js
JSON.stringify({
  jg: "1" | "2" | "4",   // 现时刻早于 cqjssj → 1；早于 wgjssj(可加 wgjssjlx 天) → 2；否则过期
  sj: "YYYY-MM-DD HH:mm:ss", rq: cqrq,
  pcId: batch.id, ldId, cwId, xsId,
  cqfs: "1",
  tp: {name,url,type} | 省略,   // 照片（pzyq.status=1 时必须，本 App 不支持）
  dkwz: "<定位反查地址>",
  lysbmc: "<蓝牙信标名>" | 省略,
  kzJson: { device_uid: "<localStorage DEVICE_UID，16 字节随机 hex>" }
})
→ DES-ECB/PKCS7，密钥 "QRCODENC"，输出小写 hex（模块 19030：XN(str,key)=CryptoJS.DES...ciphertext.toString()）
→ POST /housemaster/sg/roomCheckPunch/clockIn  body {"jsonStr":"<hex>"}（头 x-token）
→ {"success":true,...} 即签到成功
```
客户端约束（本 App 实现）：必须用系统真实定位；须落在 `qdwz` 任一点 `range` 内（Haversine）才可提交；要求拍照/人脸（pzyq.status=1/2）或 `bqfs!=1` 时提示去官方端；`jg` 按当前时间与 `cqjssj/wgjssj` 计算；`device_uid` 首次随机生成并加密持久化。**不伪造坐标、不代打**。

### 3.4 App 实现位置

- `ChaoxingClient.fetchEveningCheck()` / `submitEveningCheck(lat,lng,address)` / `ensureXgxtToken()`（5 分钟缓存）
- `ChaoxingParsing.parseEveningCheck()`（含单测：不在时间窗文案解析、在窗 batch/result 解析）
- `ChaoxingCrypto.desEncryptHex()`（含单测向量 `{"a":1}` → `97bcc4b479d2c7c9`）
- UI `EveningCheckScreen`：状态卡（未到查寝时间 + 时段 / 可以打卡 + 批次信息 / 今日已完成 + 打卡时间）、打卡要求卡（拍照/人脸/范围点数）、我的定位卡（系统定位 + 反查地址 + 是否在范围内 + 距离）、确认打卡按钮 + 二次确认弹窗；学习通首页入口卡片「晚点名打卡」。
- 真机验证（16:47）：进入页面显示「未到查寝时间（2026-12-26 22:30--2026-12-26 23:30）」「查寝时段：22:30–23:30（每天，仅在该时段内可打卡）」。
- 待实测：22:30–23:30 窗口内的批次信息展示与 clockIn 提交（需本人在校内查寝范围、手机真实定位）。

### 3.5 其它已排查位置（非目标）

学习通应用中心搜「晚自习/自习」无结果；赤峰大学(学生) tab 为教务类应用；智慧学工首页 19 个应用里除晚点名打卡外无自习相关；我学的课全部课程无晚自习课程。

### 3.6 晚点名定位修复、坐标系对齐与人脸结论（2026-12-29 晚真机反馈）

**现象**：用户人在宿舍（官方 App 页面地图显示已在蓝色范围内「已进入打卡范围」），本 App 却显示定位在校园北门附近并提示「不在查寝范围内」；官方页面「点击进行人脸识别签到」，本 App 顶部状态却写「可以打卡」。

**根因（代码 + 抓包证据）**：

1. **旧定位过期**：`readCurrentLocation()` 只读 `LocationManager.getLastKnownLocation()`，拿到的是系统缓存的旧位置（北门附近），不是用户此刻在宿舍的新鲜定位。
2. **坐标系偏差**：智慧学工 H5（`captures/capture-<时间>.jsonl` 中 `mobile/static/js/async/61123.a28227b0.js`）使用 **百度地图 JS API**（`BMap.Point` / `BMap.Circle` / `BMap.Polygon` / `BMap.getDistance`，模块 `32022`），把 `batch.qdwz` 的 `lng/lat` 直接画到百度地图并按 `range`/`path` 判定；原生桥 `getLocation` 返回的坐标类型若不是 `bd09` 还会用 `BMap.Convertor` 转为 `bd09`。因此 **qdwz 是 BD-09 坐标**。Android `LocationManager` 返回 WGS-84，在赤峰直接比较的偏差为 WGS-84→GCJ-02 约 551 米、GCJ-02→BD-09 约 880 米、合计约 1384 米——即使只转 GCJ-02 仍会偏约 880 米，10 米半径下必然误判。
3. **qdwz 实际字段**（来自 H5 模块 `32022` / `61123`）：每项 `{ lng, lat, range, path, zoom? }`，坐标 BD-09；`path` 非空（≥3 顶点）时官方按多边形围栏 `BMapLib.GeoUtils.isPointInPolygon` 判定，否则按以 `(lng,lat)` 为圆心、`range` 米为半径的圆判定（`BMap.getDistance <= range`）；`zoom` 只影响地图缩放。`pzyq` 为 `{status, rules, attchments, faceThreshold}`（`status: 0 无需 / 1 拍照 / 2 人脸`）。
4. **状态文案矛盾**：`photoStatus=="2"` 时状态卡仍写「可以打卡」，与下方人脸要求冲突。

**修复**：

- **主动新鲜定位**（`feature/chaoxing/EveningLocation.kt`）：Android 10+ 用 `LocationManager.getCurrentLocation(provider, CancellationSignal, executor, consumer)`（API 30+），API 26–29 用 `requestSingleUpdate`；同时请求 `NETWORK_PROVIDER`（室内/Wi-Fi 更稳）与 `GPS_PROVIDER`，首个新鲜 fix 后最多再等 2 秒挑精度最好的；总超时 12 秒。新鲜标准为定位时间 ≤ 60 秒；超时后才回退到 10 分钟内较新的 `lastKnown`（标记为缓存并在界面警告「可能不是你此刻的位置」）。权限未授予 / 定位开关关闭 / 无可用 provider / 超时都给出明确提示，不崩溃。返回原始 WGS-84 经纬度、水平精度（±米）、来源 provider、定位时间、真实反查地址。
- **坐标系对齐**（`service/chaoxing/.../protocol/ChaoxingGeo.kt`，纯函数 + 单测）：`wgs84ToGcj02()`（标准算法，境外不偏移）→ `gcj02ToBd09()` → `wgs84ToBd09()`；距离用 Haversine；`isInsideRange()` 按官方逻辑区分圆（`distance <= range`）与多边形（射线法）。界面判定与 `submitEveningCheck()` 客户端校验都统一用 BD-09 对齐后的点与 qdwz 比较。**换算只用于本机距离/围栏判定与诊断展示，不伪造、不改变真实定位；`clockIn` payload 格式不变（不含经纬度，仍提交真实反查地址 `dkwz`）。**
- **刷新体验**：进入页面（已有定位权限且可定位打卡）或点「获取当前位置 / 重新定位」自动等待新鲜定位，卡片显示「正在获取最新定位…」；拿到后显示地址、原始 WGS-84 经纬度、精度 ±X 米、来源、定位时间；精度 > 50 米或 > 范围半径时提示「当前定位精度较低（±X 米），建议到窗边或开启 GPS / 高精度定位后重试」并提供「重新定位」；不因精度差放宽范围判定。缓存定位单独红色提示。
- **解析健壮性**（`ChaoxingParsing.parseEveningCheck`）：`qdwz` 兼容 JSON 字符串/数组/单对象/再包一层字符串、数字为字符串、多点；`range` 兼容字符串/浮点（`radius`/`bj` 兜底），缺失或 ≤0 且非多边形时不再当作 0 米范围，`ranges` 为空并在 `rangeError` 写明原因；`path` 解析为多边形顶点；`pzyq` 兼容字符串/内嵌对象与数字 `status`；原始 `qdwz`/`pzyq` 存入模型供诊断展示。
- **界面**（`EveningCheckScreen`）：状态卡在 `photoStatus=="2"` 显示「需人脸识别 · 请到官方完成」、`=="1"` 显示「需拍照上传 · 请到官方完成」、`checkMode!=1` 显示「非定位打卡 · 请到官方完成」，不再显示「可以打卡」；这些情况主按钮改为「打开官方学习通 / 智慧学工完成」（优先拉起 `com.chaoxing.mobile`，未安装则浏览器打开 `https://xgxt.cfu.edu.cn/mobile/`，`AndroidManifest.xml` 增加 `<queries><package android:name="com.chaoxing.mobile"/></queries>` 满足 Android 11+ 包可见性）。`rawRows` 与坐标/范围点/距离/原始 `qdwz`/`pzyq` 收进可折叠的「定位诊断」，默认不占首屏。

**人脸识别调研结论（不做、不绕过）**：

- 官方流程（H5 模块 `92113` + `index.0cabb8c1.js`）：点击签到 → 原生桥 `faceRecognition`（`CLIENT_FACE_RECOGNITION_BLINK`，调用官方学习通 App 内置活体/人脸 SDK，需学习通客户端版本 ≥ 342，且受客户端人脸活体模式配置控制）完成活体采集并上传，返回照片 `url` → H5 再 `POST /housemaster/sg/verify/verifyImage`，body `{zp1: batch.xjzp（学籍照片）, zp2: 上传照片 url}` 取比对分，`score*100 >= pzyq.faceThreshold` 才允许打卡（`xjzp` 为空会提示「宿管系统中未维护照片」）。`pzyq.status=="1"` 时则要求上传照片（`tp` 字段）。
- 结论：**没有可直接由第三方 App 调用的纯 HTTP 人脸接口**——活体采集与上传依赖官方 App 原生桥/SDK；`verifyImage` 只是两张图的比对分接口，拿不到合法的活体照片（用学籍照片代替他人脸属于绕过校验，明确不做）。参考项目 SuperXD 的 `currentFaceId/faceEnc/faceCode` 是课堂签到的“预存人脸照片”方案，不适用于智慧学工晚点名活体流程，也未移植。已在网络检索，未发现公开可复用的智慧学工晚点名人脸实现。
- 后续若确需支持：需要官方/学校提供合法的人脸活体 SDK 或其授权接口；在此之前统一引导到官方学习通 → 应用中心 → 赤峰大学智慧学工 → 晚点名打卡完成。

**待真机验证**（22:30–23:30 窗口、本人宿舍内、真实定位）：
1. 页面自动显示「正在获取最新定位…」后给出宿舍地址与新鲜时间；对比「展开定位诊断」中 WGS-84 / GCJ-02 / BD-09 与范围点，确认对齐后进入 10 米范围（若 BD-09 对齐后仍偏差较大，请用诊断截图反馈实际 `qdwz` 原文再校正）。
2. 首次授权定位权限、关闭/开启系统定位、飞行模式（无网络定位）等异常路径的提示。
3. 位置打卡按钮可用后本人确认提交，核对官方端结果；若本次仍要求人脸识别，页面应显示「需人脸识别 · 请到官方完成」并能拉起官方学习通。
4. 精度提示：在室内看精度是否 >50 米或 > 半径，按提示到窗边/开启 GPS 重试。

实现位置：`ChaoxingGeo.kt`、`ChaoxingModels.kt`、`ChaoxingParsing.kt`、`ChaoxingClient.kt`、`EveningLocation.kt`、`ChaoxingController.kt`、`ChaoxingScreens.kt`、`app/src/main/AndroidManifest.xml`；单测 `ChaoxingGeoTest`（6 项）+ `ChaoxingParsingTest` 新增 4 项晚点名用例（共 22 项）。


## 4. 课程作业：详情、全题型作答与提交（2026-12-26 抓包 + 自建作业真机验证）

抓包：`captures/capture-20261226-171651.jsonl`（官方 App 提交单题）；另在 `CheckinTest` 自建 `AutoTestWork` / `AutoTestAll`（单选+多选+判断+简答）/ `AutoTestFill`（填空 2 空）验证。

### 4.1 详情链路（多题分页）

1. 列表：`GET /work/task-list?courseId&classId&cpi` → `mtaskmsgspecial` → 302 `task-work`。
2. task-work 页面 `jump()` 给出 `doHomeWork?...` 地址（初始无 index）。页面进度 `<b aria-hidden="true">1/4</b>` 为「当前题/总题数」。
3. **分页 URL 必须完全按答题页 JS `getTheNextQuestion` 的跳转构造**：
   `GET https://mooc1-api.chaoxing.com/mooc-ans/work/phone/doHomeWork?courseId=..&classId=..&workId=..&workAnswerId=<workRelationAnswerId>&knowledgeid=0&enc=<enc>&mooc=1&source=0&index=N`
   - 每页一题，`index=0..total-1`。
   - 实测坑 1：直接拿初始链接改 `index=N`（保留 `oldWorkId=&cpi=..&msgId=0&checkIntegrity=true` 等参数）时，服务端会忽略 index 一直返回第 1 题（页面长度/题目 questionId 与首页相同）。
   - 实测坑 2：**不带 index 的 doHomeWork 返回「上次停留的题」**（不是第 1 题；翻到末题后再次进入会直接给末题）。因此抓取时必须对包括第 1 题在内的每道题都显式带 `index=0..total-1`，不能把初始响应当作第 1 题。
   - 已提交作业（task-work 的 `doHomeWork?...&status=3` 链接）同样可分页抓取，用于「修改答案」。
   - 实现：`ChaoxingClient.fetchWorkDetail()` 用初始响应隐藏字段构造上面 URL，逐题 `parseWorkQuestion()`；若出现重复 questionId 视为抓取异常并提示重试，避免错题。
4. 隐藏字段：`workRelationAnswerId`（answerId）、`enc`、`encWork`、`source`、`vx`、`courseId`、`workRelationId`(=workId)、`classId`、`workTimesEnc`、`knowledgeid`、`uploadEnc`、`uploadUid`、`currentTime`（上传时间戳）；每题 `type{id}`（0 单选 / 1 多选 / 2 填空 / 3 判断 / 4 简答）、`score{id}`、`questionId`、`index`。
5. 题型解析（`ChaoxingParsing.parseWorkQuestion`）：
   - 单选/多选：`<span ... orichoice="A" ...>` + `<div class="centerSpan ...">选项文本</div>`。
   - 判断：`<span data="true|false" aria-label="A.对">` + `<p>对/错</p>`。
   - 填空：`name="answer{id}{blankNo}"`，空号来自 `blankNum{id}`（如 `1,2,`）。
   - 简答：`answer{id}` + `editorValue` 为 HTML。
   - 其他题型（连线/程序/…）标记不支持，界面提示到官方端完成。

### 4.2 提交（本人确认后提交；全题型 + 图片/附件/语音已真机验证）

`POST /mooc-ans/work/phone/doNormalHomeWorkSubmit?tempSave=true|false`（`X-Requested-With: XMLHttpRequest`，FormBody，Referer 为 doHomeWork URL）
- **多题流程**：按 `questions` 顺序逐题 `tempSave=true` 保存（每题带 `questionId`/`index`/`type{id}`/`score{id}` 与对应答案字段）→ 回读最后一题最新隐藏字段（`workPageUrl(.., lastIndex)`）→ 用最后一题再次 `tempSave=false` 正式交卷。响应 `{"status":true,"stuStatus":3}`（3=待批阅；5=待重做，按失败提示核对）。
- **`source` 必须为 `"1"`**（照抄页面隐藏值 0 会报「无效的作答记录」）。
- 各题型字段：
  - 单选 `answer{id}=A`；多选 `answers{id}=AC`（去重排序大写字母拼接）；判断 `answer{id}=true|false`；
  - 填空 `blankNum{id}=1,2,` + 每空 `answer{id}{blankNo}=<p>文本</p>`；
  - 简答 `answer{id}` 与 `editorValue` 同一份 HTML：文字 `<p>…</p>`、图片 `<p><img class="ans-ued-img" src="…"></p>`、附件 `<div class="editor-iframe"><iframe class="attach-iframe" module="insertAttach" ...></iframe></div>`、语音 `<p><iframe class="ans-insertaudio-module" module="_insertaudio" ...></iframe></p>`。
- 真机验证：`CheckinTest/AutoTestAll`（4 题：单选 1+1=? 选 B、多选选 A,C、判断选对、简答文字+相册图+txt 附件）提交成功 → 列表变「待批阅」；用 `selectWorkQuestionYiPiYue?questionLinkId=...&ut=s` 查看服务端保存的答案：客观题 B / AC / 对、简答含文字、750_1024 图片、`test_note.txt` 附件 iframe（objectid 完整）；随后对「待批阅」作业点「修改答案（重新提交）」，加入录音再次提交成功并覆盖原答案。
- 说明：`AutoTestFill` 填空作业由 Python 实测同一提交协议（2 空）返回 `status:true`；Kotlin 端按同一字段拼装，界面每个空一个输入框。

### 4.3 图片上传

`POST https://mooc1-api.chaoxing.com/upload-ans/edit/uploadBase64?uid=<uploadUid>&enc2=<uploadEnc>&t=<currentTime>&uploadtype=work`
multipart：`fileType=jpg`、`filePart=<图片字节 filename=xxx.jpg>`；返回 `status=true` + `objectid` + `url`（`origin` → `750_1024` 用于显示）。
界面：拍照（`TakePicture` + FileProvider，本地压到最长边 1600 JPEG q82）、相册（`GetContent`），可多张、可移除。已实现 `uploadWorkImage()`。

### 4.4 文件附件上传

`POST https://mooc1-api.chaoxing.com/upload-ans/ueditorupload/attachment?t=<currentTime>&enc2=<uploadEnc>&uid=<uploadUid>&uploadtype=work`
multipart：`upfile=<文件字节 filename=原文件名>`；返回 `{"state":"SUCCESS","objectid":"…","url":"/ueditorupload/read?objectId=…","original":"…","fileType":".txt","size":…}`。
答案 HTML：`<div class="editor-iframe"><iframe class="attach-iframe" module="insertAttach" objectid=… filename=… filetype=… filesize=… name=Base64(URLEncode(JSON)) style="display:block;width:100%;height:74px"></iframe></div>`（name 的 JSON：`{"objectid","name","type","size"}`，与 FuckChaoxing buildAttachmentHtml 一致）。
- 服务端有扩展名白名单：`.xml` 等返回 `{"status":false,"state":"暂不支持此类型文件","msg":"no permission"}`；客户端失败提示优先展示 `state`（如「附件上传失败：暂不支持此类型文件，no permission」）。普通 `.txt/.jpg/...` 可上传，界面限制 50MB。
- 已真机验证：`ui.xml` 被拒并显示正确提示；`test_note.txt`（46B）上传成功并写入答案，服务端查看页可见附件 iframe。

### 4.5 语音（录音）上传

页面「录音」按钮 → `voiceRecordHandler(object)` → `uploadFile(file, type, voiceUploadHandler)` → 与图片相同接口：
`POST /upload-ans/edit/uploadBase64?uid&enc2&t&uploadtype=work`，multipart `fileType=m4a`（或 amr 等音频扩展名）、`filePart=<音频字节 filename=xxx.m4a>`。
成功（`status:true` + `objectid`）后插入音频条 HTML（来自 `add-audio.js audioIframeStr`）：
`<p><iframe data="<objectid>" height="62px" width="auto" frameborder="0" allowtransparency="true" style="background-color:transparent;border-radius: 3px;overflow: hidden;z-index: 0;" scrolling="no" src="/ananas/common-modules/audioplay/audioplay.html?objectid=<objectid>" name="<文件名>" class="ans-insertaudio-module" module="_insertaudio" filename="<文件名>"></iframe></p>`
- 客户端实现：`ChaoxingClient.uploadWorkAudio()` + `buildAudioHtml()`；界面 `WorkDetailScreen` 简答区「录音」按钮（`RECORD_AUDIO` 动态权限、`MediaRecorder` MPEG_4/AAC m4a 44.1kHz 64kbps 存 cacheDir，停止后读入内存作为待上传语音），支持移除与提交前确认汇总（图片 N 张 / 语音 N 条 / 附件 N 个）。
- 已真机验证：`AutoTestAll` 修改答案 → 输入文字 + 录音「语音 1 · 17 秒 · 143 KB」→ 提交成功；服务端查看页存在 `ans-insertaudio-module` iframe（objectid 8ab09f9b094aa70cb410ae25d9a72c3b）。

### 4.6 会话/Cookie 注意点（真实 bug 修复）

`ChaoxingCookieJar.decode()` 原先直接 `Cookie.Builder().domain(domain)`：从磁盘恢复的域 Cookie 的 domain 带前导点（如 `.chaoxing.com`）会被 OkHttp 抛异常并被 catch 静默丢弃（encode 10194 字符 → decode 后部分 cookie 丢失），重启 App 后部分接口登录态不完整。修复：`domain.removePrefix(".")` 后再 build，修复后 20 个 cookie 全部恢复。

已实现位置：`ChaoxingModels.kt`（Work* 模型）、`ChaoxingParsing.kt`（`parseWorkPage/parseWorkTotal/parseWorkQuestion/extractWorkHidden`）、`ChaoxingClient.kt`（`fetchWorkDetail/workPageUrl/uploadWorkImage/uploadWorkAttachment/uploadWorkAudio/submitWork/postWorkQuestion`）、`ChaoxingController.kt`（`submitWork` 逐题上传/草稿）、`ChaoxingScreens.kt`（`WorkDetailScreen` 全题型作答/拍照/相册/文件/录音）。


## 7. 课表一级菜单与网格视图（2026-12-27，参考 25lwww/HBPU-Hub 湖理校园通）

- **入口**：底部一级导航改为「首页 / 课表 / 服务 / 我的」；`CampusHubRoot` 内共享 `ChaoxingTimetablePresenter`（跨 tab 保留状态，按周缓存），`composable("timetable")` 渲染 `ChaoxingTimetableTab`；左上「学习通」按钮/未登录页「去登录学习通」按钮跳到完整学习通流程，登录后返回课表 tab 自动恢复并拉取。
- **数据口径**：
  - 抓包复核 `getXskb?week=17` 返回 14 条 `kckbData`，其中 2 条 `zc/zcstr` 不包含第 17 周 → 接口返回整学期课程，必须前端按周过滤。
  - `ChaoxingJwLesson` 新增 `weekNumbers: List<Int>` 与 `activeInWeek(week)`；`ChaoxingParsing.parseWeekNumbers(zc, zcstr)` 优先解析 `zcstr` 逗号列表，其次 `zc` 范围/列表，解析不出返回空（按每周显示，避免漏课）。旧列表页 `TimetableScreen` 同样改为按周过滤。`ChaoxingParsingTest` 新增用例（总 18 项通过）。
  - 节次时间取 `getZclistByXnxq` 的 `jcsjszList`（`periods`），缺失时兜底 1..12 / 最大节次；每门课仍沿用原有按连续节次合并逻辑。
- **网格呈现（参考 HBPU-Hub 的课表页）**：
  - 七列（周一..周日，带日期，今日高亮列底色 + 头部胶囊） × 节次行（左侧节次号 + 开始时间，行高 54dp），纵向滚动；网格线/今日底色取主题色，深色模式自动适配。
  - 11 组柔和课程配色（浅色与深色各一套），按课程名 hash 稳定取色；课程块显示课程名、教室（1 节也显示）、≥3 节且开启「完整信息」时追加教师+周次；同格重叠课程合并为一个块，右上角 `+N` 角标，点击弹出该时段全部课程。
  - 周次切换：`‹ 第 N 周 ›` + 「本周 / 回到本周」胶囊 + 周日期范围；周次范围取 `weeks`（`getZclistByXnxq`），切周后缓存；顶部「刷新」强制重拉。
  - 开关：`完整信息`（简洁/详细）、`显示非本周`（非本周课程以 35% 透明度淡色显示，可点击看详情；对应接口返回整学期课程的口径）。
  - 点击课程弹窗：课程名、节次+起止时间、教师、地点（教室/教学楼/校区去重）、周次（非本周会标注）、学分、考核方式、授课班级。
  - 未登录 → 引导卡片；加载中 → 进度；失败（如教务 SSO/学习通登录失效）→ 错误横幅 +「重试」/「去学习通」；空周 → 网格上方提示。
- **构建**：`dist/CampusHub-0.1.0-alpha-m20.apk`（sha256 `4658345f2987c01ed907c7795e3cf498e71f1f43fb7e2d5deaaf969507e1390d`），dex 校验含「登录学习通后查看课表」「显示非本周」「完整信息」「回到本周」等入口字符串。设备离线未真机截图。
