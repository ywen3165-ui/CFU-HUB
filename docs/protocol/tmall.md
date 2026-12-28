# 天猫校园（直饮水接水）协议与实现说明

来源：公开项目 `lmc2007/TMallKey`（MIT）的 `README.md` / `DEVDOC.md` / `fktm/water/{mtop,api}.py` / `fktm-android/.../water/*.kt` 与其探针结论。只参考协议与签名规则，独立写成 Kotlin。

范围：**仅直饮水机接水**（免费，0 元自动结单）。洗浴等按量计费设备、宿舍 VOC/掌门神通蓝牙门锁不在本模块。

## 1. 流程总览

```
扫码（饮水机屏幕二维码 / 手动输入设备号）
  → 解析 tmxy<数字> 或纯数字 resNo
  → mtop general.device.info（包装式）
       返回 deviceResponse.deviceCode = resNo、deviceId、名称/位置/在线状态等
  → 保存设备到本机（最多 30 台）
  → 解锁接水：mtop device.water.start（扁平参数，deviceId = resNo）
       服务端建单并远程开锁，返回 isvOrderId / shareServiceInfoId
  → 人到饮水机按机器上的「开始/出水」键才出水
  → 机器上按「暂停/结束」或 App 发 device.water.stop 结单（免费 0 元；不按则超时自动结单）
```

### 命名陷阱（实测对照，别混）

| 名字 | 示例 | 说明 |
|---|---|---|
| 二维码编号 | `tmxy869451084947543` | 带 `tmxy` 前缀，来自二维码 `id=` |
| 设备 ID | `869451084947543` | 去掉前缀；`fund.*` 接口的 deviceId 才是它 |
| 资源号 resNo | `630102040` | 水机编号，与设备 ID 无算术关系；**`water.start` 的 `deviceId` 要它**（用 `general.device.info` 的 `deviceResponse.deviceCode` 得到） |

- 二维码实测原文：`https://share.confong.cn/xh?id=tmxy869451084947543`；`/xh` 只是静态引导页。
- 解析规则：取 URL 的 `id` / `deviceCode` 参数，或在整串里找 `tmxy\d{10,20}`，否则整串为 9–20 位纯数字即 resNo。

## 2. 登录态（Cookie）——无法纯协议生成

参考项目实测结论：产生会话的路径（淘宝 H5 登录 / 淘宝 App 授权 / 短信登录 / 运营商一键登录）都要天猫校园 appkey/appid + SecurityGuard（`libsgsecuritybody`）签名，外部无法伪造。所以登录态采用**导入官方天猫校园已登录 Cookie**：

- 身份 = `.confong.cn` 域的 **`cookie2`**（约 24 天过期；同一 cookie2 名称还有 `.taobao.com` 域的，**不能顶掉 confong 那条**）。
- 同时可带 `_m_h5_tk`（形如 `<token>_<毫秒时间戳>`）、`_m_h5_tk_enc`、`_tb_token_`、`x5sec` 等。
- 本 App：`TmallClient.importCookies()` 解析用户粘贴的 Cookie 头 / 多行 Set-Cookie / JSON（过滤 `Domain/Path/Expires/Secure/HttpOnly` 等属性），要求至少含 `cookie2`，经 `CredentialStore`（Android Keystore 加密）保存；mtop 首调若无 `_m_h5_tk` 会自动握手（见下）并把刷新后的 Cookie 落盘。
- 获取方法（任选其一，勿把 Cookie 贴到仓库/日志）：
  1. 手机已登录官方天猫校园，用 mitmproxy/抓包工具抓任意一条 `confong.cn` / `h5api.m.taobao.com` 请求，复制请求头 `Cookie`。
  2. 参考项目 TMallKey 的方式（root 读官方 App WebView Cookie SQLite / 补丁版同步）导出。
- App 内「导入登录态」粘贴后即可扫码/解锁；「清除」只清 Cookie，保留设备列表。

## 3. mtop 网关

```
GET https://h5api.m.taobao.com/h5/{api}/{version}/
    ?jsv=2.7.2&appKey=12574478&t=<毫秒时间戳>&sign=<md5>&api=<api>&v=1.0
    &type=originaljson&dataType=json&data=<JSON>
sign = md5(token & t & appKey & data)      token = _m_h5_tk 的 "_" 前段（无下划线用整串）
```

- `data` 必须与签名时**逐字节一致**：紧凑 JSON（无空格、中文不转义），由 `TmallJson.stringify` 生成。
- 响应 `ret[0]` 以 `SUCCESS` 开头即成功。`FAIL_SYS_TOKEN_EMPTY / FAIL_SYS_TOKEN_EXPIRED(EXOIRED) / FAIL_SYS_SESSION_EXPIRED / FAIL_SYS_ILLEGAL_ACCESS` 会刷新 token 重试（最多 2 次）；首调没有 `_m_h5_tk` 必然先返回 `FAIL_SYS_TOKEN_EMPTY` 并 Set-Cookie 下发新 token，重试即可。
- 响应 Set-Cookie 只吸收 `cookie2` 的 `.confong.cn` 域版本（已有 cookie2 时，`.taobao.com` 的不覆盖）。
- 请求头：`User-Agent` 参考项目 WebView UA、`Referer: https://share.confong.cn/`、`Accept: application/json`、`Cookie: ...`。

## 4. 接口

| 用途 | api | 入参风格 | 关键参数 | 响应 |
|---|---|---|---|---|
| 设备详情 | `mtop.tmall.campus.share.applet.general.device.info` | **包装式** `{requestType:"DEVICE_INFO_GET", requestJson:"<内层JSON字符串>"}`；内层 `{isv:"CAMPUS", businessType:"WASH_AND_CARE", resNo:<tmxy 或 resNo>, paymentChannel:"TMXY_APP"}` | 扁平会返回 999 | `data.data.deviceResponse`（deviceCode=resNo、deviceId、deviceName、address、buildingName、campusAreaName、onlineStatus、deviceCanUse、runningStatus、faultStatus/faultInfo/errorMsg）与 `data.data.bizTimeConfig.isInBusinessTime` |
| 解锁接水 | `mtop.tmall.campus.share.applet.device.water.start` | **扁平** | `deviceId:<resNo>`, `paymentChannel:"TMXY_APP"`, `deviceConsumeSourceStr:"FAST_START"` | `data.isvOrderId`、`data.shareServiceInfoId` |
| 暂停/结束 | `mtop.tmall.campus.share.applet.device.water.stop` | 扁平（参考项目注明未真机验证，按同族接口拼；以实际返回为准） | `deviceId:<resNo>`, `paymentChannel:"TMXY_APP"`, `isvOrderId`（有则带） | `ret[0]` 为 SUCCESS 即成功 |
| 恢复 | `mtop.tmall.campus.share.applet.device.water.resume` | — | **不可用**：本 appKey 返回 `FAIL_SYS_UNAUTHORIZED_ENTRANCE`，暂停后只能 stop 再 start | — |

- 设备可用判定（`unlockable`）：`deviceCanUse && onlineStatus != OFFLINE && isInBusinessTime && faultText 为空`。
- 常见错误码映射见 `TmallMtopClient.CODES`（如 `UNKNOWN_DEVICE` 未知设备、`999` 风控/参数缺、`GET_CAMPUS_USER_ERROR` 账号无校园身份）。
- 宿舍蓝牙门锁（VOC，BLE 离线）与本链路无关，本模块不做。

## 5. App 实现位置

- `service/tmall/.../protocol/TmallModels.kt`：`TmallScannedCode`、`TmallWaterDevice`、`TmallStartResult`、`TmallSavedDevice`。
- `TmallMtop.kt`：`TmallJson`（紧凑 JSON）、`TmallMtopException`、`TmallCookieRules`（Set-Cookie 吸收规则）、`TmallCookieImport`（粘贴 Cookie 解析）、`TmallMtopClient`（签名/握手/请求）。
- `TmallParsing.kt`：二维码解析 `parseQr`、`parseDeviceInfo`、`parseStartResult`。
- `TmallWaterApi.kt`：`deviceInfo / start / stop`。
- `TmallClient.kt`：Cookie 导入/恢复/清除（Keystore 加密）、设备列表本机保存（最多 30 台，`rememberDevice/touchDevice/removeDevice`）、`queryDevice/unlock/stop`。
- `feature/tmall`：`TmallController` + `TmallScreens`（登录态导入弹窗；拍照/相册/手动输入导入设备；设备列表；解锁接水；当前订单提示与「暂停/结束」；ZXing core 识别二维码图片）。
- 入口：服务详情「打开天猫校园」→ 路由 `tmall`。

## 6. 真机验证记录

### 6.1 2026-12-26 20:35–20:45（协议+UI+扫码识别）

- 已通过：
  - 单测 18 项全过（签名黄金向量、紧凑 JSON、二维码解析、设备/启动响应解析、Cookie 解析与域规则、客户端设备列表/导入校验/无会话失败提示等）。
  - 真机安装进入「天猫校园」页面正常（登录态卡片、扫码导入、设备列表、说明）。
  - 导入 Cookie：粘贴 `cookie2=fake_test; _m_h5_tk=tok_1` → 提示已导入（2 个 Cookie）→ 清除后恢复未导入。
  - **相册选二维码识别**：用生成的 `https://share.confong.cn/xh?id=tmxy869451084947543` 二维码图片 → ZXing 解码 → 解析 → 调用 mtop `general.device.info` → 假 Cookie 返回登录态错误并显示「登录态已失效或无效，请重新导入天猫校园 Cookie」；证明扫码识别、解析、mtop 签名请求链路打通。

### 6.2 2026-12-26 21:05–21:16（真实登录态 + 真实设备详情）

- 获取登录态：用户在官方天猫校园 App 登录后，用 mitmproxy 抓取 `share.confong.cn` 请求，取请求头 Cookie（`.confong.cn` 域的 `cookie2`）。实测**只需 `cookie2=<32位hex>` 一条**即可完成 mtop 会话与 `_m_h5_tk` 自动握手（首调 `FAIL_SYS_TOKEN_EMPTY` 后自动重试成功），无需其它 cookie。
- **设备信息获取方式与 TMallKey 完全一致**：二维码 `tmxy…` 或 9 位资源号 → `general.device.info`（包装式 `requestType=DEVICE_INFO_GET` + 内层 `{isv:CAMPUS, businessType:WASH_AND_CARE, resNo:<query>, paymentChannel:TMXY_APP}`）→ `deviceResponse.deviceCode` 即 resNo。本项目 `TmallClient.queryDevice()` 已按此实现（`TmallParsing.parseQr` 支持 URL `id=`/`deviceCode=`、裸 `tmxy\d{10,20}`、9–20 位纯数字）。
- 用 TMallKey 自检设备 `630102040` 在真机 App 内实测：导入 `cookie2=...` → 输入 `630102040` → 查询成功，界面显示「已导入：凉水」，设备列表「凉水 / 观澜公寓B · 5楼西 / 编号 630102040」（返回数据为参考项目作者的学校设备：北京信息科技大学张家口校区；只读查询，验证后已从本机设备列表移除，未执行解锁）。
- 未验证（待用户提供本人机器编号）：
  - 用户所在学校（赤峰学院 · 10号公寓A区）饮水机的真实 `resNo`/二维码（此前屏摄照片无法解码，需清晰二维码图或二维码内容/9 位设备编号）；
  - `device.water.start` 解锁与 `device.water.stop` 暂停/结束（写操作，须本人在饮水机旁确认后执行；解锁后需按机器「开始/出水」键才出水，不按则超时 0 元结单）。
- 备注：官方 App 的饮水页数据由 WebView 通过原生 mtop 通道加载（不走系统代理，抓包只能看到 HTML 文档）；因此设备列表页无法直接抓包得到接口流量，设备编号走扫码/手动输入即可。


## 界面更新：扫码改为实时相机扫描（2026-12-27，m23）

- 原实现用 `ActivityResultContracts.TakePicture` 调系统相机拍一张照片再 ZXing 解码，与参考项目 TMallKey 的「连续扫码」不一致。
- 现改为 CameraX + ZXing 连续识别（`feature/tmall/QrScannerScreen.kt`）：
  - `PreviewView` 实时预览 + `ImageAnalysis`（`STRATEGY_KEEP_ONLY_LATEST`）逐帧取 Y 平面构造 `PlanarYUVLuminanceSource`，`MultiFormatReader` 只解析 `QR_CODE`；识别成功用 `AtomicBoolean` 去重后回调，自动走原有 `queryDevice → general.device.info → rememberDevice` 导入设备。
  - 全屏黑底界面：标题「扫描设备二维码」、提示「将饮水机二维码对准画面中央，识别后自动查询并导入」、中央 240dp 取景框、底部「打开/关闭手电筒」（`CameraControl.enableTorch`）与「取消」；`BackHandler` 返回即关闭。
  - 运行时权限：进入时申请 `CAMERA`，拒绝后显示说明 +「授权相机」/「去系统设置」/「取消」；清单新增 `CAMERA` 权限与 `camera` / `camera.autofocus` 两个 `required=false` 的 uses-feature。
  - 相册选图（`decodeQrFromUri`，最长边 1600 采样）与手动输入设备号保留为兜底；原「拍照扫二维码」按钮与 `TakePicture` 代码已删除。
- 依赖：CameraX 1.4.2（camera-core / camera-camera2 / camera-lifecycle / camera-view）+ 已有 zxing core 3.5.3。
- 验证：`:app:assembleDebug` 通过、`:service:tmall` 单测通过、dex 文案校验（扫描设备二维码 / 将饮水机二维码对准画面中央 / 打开手电筒 / 需要相机权限才能扫描设备二维码）通过，旧「拍照扫二维码」已不存在；**设备离线，未真机验证相机预览与识别**。
