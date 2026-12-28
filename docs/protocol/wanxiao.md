# 完美校园协议与实现说明（只读）

来源：`campus-electricity-monitor/wanxiao_login.py`（实测登录链路）、`wan-xiao-ykt/campus.mjs`（流水接口）、`fuqiuluo/wanxiao-campus`（Rust 参考），独立写成 Kotlin（未拷贝代码）。

## 登录（cam_iface46 信封）

1. 本地生成 RSA-1024；POST `https://app.17wanxiao.com/campus/cam_iface46/exchangeSecretkey.action`，body `{"key": <SPKI DER base64，每 64 字符换行>}`。
2. 响应是 RSA/PKCS#1 v1.5 密文的 base64；用私钥解密得到 `{session, key}`，`appKey = key.take(24)`。
3. 业务参数 JSON → `3DES/CBC/PKCS5(appKey, IV="66666666")` → base64 作为 `data`；
   外层 `{"session":"..","data":".."}`，请求头 `campusSign = sha256(外层原文)`（小写 hex）。
4. 密码登录：`/cam_iface46/loginnew.action`，`password` 为**逐字符**分别 3DES 加密后的 base64 数组，`type="1"`，`userName=手机号`。
5. 新设备风控：`code_=5` / “新设备”提示时，需短信验证：
   - 发码 `POST /cam_iface46/gainMatrixCaptcha543.action`（**必须带 543**，不带 543 的 `gainMatrixCaptcha.action` 发的短信对不上号）；参数 `action=registAndLogin, confirm=false, mobile, type=sms`。
   - 提交 `/cam_iface46/registerUsersByTelAndLoginNew.action`：`mobile, sms, type="2"`，**不能带 action/confirm**。
   - 发码与提交**必须复用同一个握手 session/appKey**；提交成功后该 `deviceId` 即成为受信设备，后续账密可直接登录。
6. 登录响应 `data` 用 `appKey` 3DES 解密 → `user`：`token`、`id`、`name/realName`、`ecardCustomerid`、`customId` 等。
   握手 session 即一卡通接口认的 token（响应里的 user.token 是账号级固定值，不是会话）。

## 查询（YKT 一卡通）

- `POST https://server.17wanxiao.com/YKT_Interface/xyk`，表单 `token=<握手 session>&method=<...>&param=<JSON>`。
- 卡资料：`method=WX_BASE_INFO`，`param="{}"` → `data.{name, stuNo, customerCode/customerName(学校), ecardCustomerid, userAccount, isBindEcard …}`。
- 余额：`method=XYK_BASE_INFO`，`param="{}"` → `body`(URL 编码 JSON) → `data.{mainFare(余额), cardNo, outid(学号), customerid, asn, scardsnr, lastFareDate, subsidyFare …}`。
- 流水：`method=XYK_TRADE_DETAIL`，`param={"beginDate":"yyyy-MM-dd","endDate":"yyyy-MM-dd","beginIndex":0,"count":50}`；`body` → `{totalCount, data:[{opdt, description, opfare, termName/accdscrp …}]}`。
  **实测坑**：`count` 传 99999 会返回 `code_=55 无效的参数`（不是 token/签名问题），传 50 即可。

## 真机验证（2026-12-26，本人账号）

- 短信验证码登录（手机端剪贴板取码）成功：新设备绑定一次即通过。
- 余额、姓名、学号、卡号与近 60 天流水解析正常（实测流水 11 条），字段与金额展示正常。
- 真实账号与个人流水样本保存在本地 `docs/private/wanxiao-original.md`（已 gitignore），不入库。

## 本 App 边界

- 只读：余额、消费流水；不实现充值、挂失、改密、付款码。
- NFC 碰一碰需要官方虚拟卡 / 系统钱包，第三方 App 不能自行模拟，保留为待抓包项。

---

## 校园码（动态二维码）

见 `docs/protocol/wanxiao-campuscode.md`（2026-12-26 调研+逆向阶段记录：无成熟开源方案；反编译链路与 `grep` 流程、官方 `LOG_HCE` 日志 oracle、`capec_bss.bin` 代码区证据）。
