# 到梦空间协议与实现说明

## 一、登录方式：官方 H5 扫码登录（当前可用，已真机出码）

官方 App 5.0.1 改了 App 接口信封，参数集尚未完全对齐；登录与只读查询改走官方 Web 端（www.5idream.net），
流程与 `5idream-mcp` 一致：

1. `GET /scan_login/getSecurityId` → `{securityId, url, qrType}`；二维码内容为 `{"qrCode":"<url>?securityId=<id>","qrType":"4"}`（App 内用 ZXing 渲染）。
2. 用已登录的官方到梦 App 扫一扫并在手机上点确认。
3. `POST /scan_login/rollPoling?securityId=<id>&callback=cb`（JSONP）轮询：`result` 为 `dmkj_web_token`（`dummy`/500/90000017 表示未确认或过期）。
4. `GET /token/checkToken?token=<token>` 校验并取用户信息；之后请求带 `Cookie: dmkj_web_token=<token>`。
5. **实测坑**：`mycheckin`、`recordlist` 等接口除了 `dmkj_web_token` 还依赖 `getSecurityId/rollPoling/checkToken` 过程中服务端下发的会话 Cookie；必须把 token 写进 OkHttp CookieJar 并复用同一 client 的 jar，仅手写 `Cookie: dmkj_web_token=...` 会返回 `{"code":"400","result":"token不能为空"}`。App 重启后 restore 时用 `checkToken` 重新校验并填充 Cookie。
6. 已实现只读接口：

| 能力 | 路径 | 参数 |
|---|---|---|
| 我报名的活动 | `/activity/activity/myjoin` | `userid, page, rows` |
| 我签到的活动 | `/activity/activity/mycheckin` | `userid, page, rows` |
| 学分证书 | `/certificate/certificate/scorelist` | `userid, page, rows` |
| 成绩单 | `/certificate/certificate/recordlist` | `userid, page, rows` |
| 我关注的 | `/activity/activity/myfocuse` | `userid, page, rows`（同 myjoin 结构） |
| 活动详情 | `/activity/activity/activityrepublish` | `userid, activityId` → `result` 为活动完整原始字典：`name, status, reviewstatus, startdate/enddate/joinstartdate/joinenddate(毫秒), address, tribename, schoolname, collegename, catalog1name/catalog2name, activityLabelList[].labelname, joinmaxnum(-1=不限)/joinnum/joinmethod, listScore[].{name,unitcount,unit}, content/jointip(富文本), injoin/signUpId(报名状态)` |

## 二、App 5.0.1 新信封（已实现加解密，登录参数集未对齐）

来自 `dream-space-login-v2`（Frida Hook 官方 5.0.x 的 NativeUtil）：

- 公钥模数（十进制 309 位，RSA-1024）：`11160286...184299`，指数 65537，AES IV `1628092121312213`。
- 加 `j0`=毫秒时间戳，`i0`=MD5(SHA512(键排序紧凑 JSON) 奇数位→偶数位).upper()。
- 随机 16 位字母数字 sessionKey；AES-CBC/PKCS5 加密参数 JSON → base64（段0）；
  RSA/PKCS#1 v1.5 加密 sessionKey → base64（段1）；
  **整段** `段0 段1` 每 60 字符插一个空格，再整体 base64 作为表单 `d`。
- 实测结论（2026-12-26）：
  - 不加 60 字符空格 → 服务端返回 `11001 签名错误`；加空格后进入参数校验 → `11002 参数错误`。
  - 说明加解密/签名链路正确，但 `/v2/login/phone` 在 5.0.1 下的必填参数集与参考实现（phone/password/j0/i0）不一致，尚未逆全。
  - 已实现 `DaomengCrypto`（含 4 项单测）与 `DaomengClient`（新信封，待参数对齐后启用）；**不再用旧协议反复尝试密码，避免触发“密码错误”锁号**。
  - 曾两次旧协议登录失败（提示剩余 3 次），已停止自动尝试。

## 三、真机验证（2026-12-26，本人账号）

- 官方 App 扫码确认后轮询成功登录，显示本人姓名与「第二课堂」。
- 我报名的活动 `myjoin`：9 项；我签到的活动 `mycheckin`：8 项（修复 Cookie 传递后正常）。
- 学分证书 `scorelist` / 成绩单 `recordlist`：接口返回 200 但 `rows=[]`（该账号暂无证书/成绩单记录，界面显示“暂无学分/成绩单记录”）。学分汇总如需按活动明细计算（activityrepublish 的 listScore）可后续再做。
- 真实账号与活动明细保存在本地 `docs/private/daomeng-original.md`（已 gitignore），不入库。

## 四、边界

- 当前 UI 只读：我的报名、已签到、我关注的、活动详情（真机已验证：从“我的报名”点入活动详情，报名状态、活动/报名时间、地点、主办部落、所属单位、分类、标签、名额、积分与内容显示正常）（点击列表项进入：时间/报名时间/地点/主办部落/所属单位/分类/标签/名额/积分/报名要求/活动内容/报名状态）、学分/成绩单。
- 参考 dream-monitor/dmclient.py 已给出 App 端报名/取消接口（`/v2/signup/submit` 需 activityId+data+jPushId+remark+useNumber；`/v2/signup/cancel` 需 signUpId；均为 5.0.0 信封，与 5.0.1 j0/i0 未对齐），因此 Web 端报名/取消未开放，写操作仍到官方 App 完成，不做自动抢活动。
- 扫码仅作登录授权，不代替用户执行任何操作。
- 设备指纹（uuid / jPushId）按参考生成并长期复用；风控异常时可重置。
