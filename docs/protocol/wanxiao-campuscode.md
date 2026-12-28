# 完美校园「校园码」逆向进展（2026-12-26 23:00–23:20，限时 30 分钟阶段记录）

目标：在 CampusHub 里查看本人完美校园动态校园码（付款码），配合已有的余额/流水只读块；不代刷、不批量。

## 1. GitHub/公开资料调研（限时内完成）

- **未找到成熟的完全一致开源实现**。`CapecHceCoreUtil`、`libCapecHceCore.so`、`getNewCapecKey`、`TSM01010`、`vitualcard` 等关键词在 grep.app / GitHub 均为 0 命中；完美校园相关开源项目（ReaJason/17wanxiaoCheckin、fuqiuluo/wanxiao-campus 等）只覆盖登录/打卡/水电/账单，没有校园码。
- 最权威旁证：新开普专利 **CN109670823A**（“一种虚拟校园卡系统解决方法”，2019）权利要求 7 明确“二维码采用 TOTP: Time-based One-time Password Algorithm，并采用三层安全解码机制” → 原生库 `generateTOTP` 是 TOTP 变体。
- 同类可参考实现：`kings-way/alipay-offline-code`（支付宝双离线码：`'28' + encrypt(INDEX) + HOTP(SEED, timestamp/3, 6)`），只有结构参考价值，算法不同。
- 官方 App 文案：“每分钟自动更新，限当面使用”。

## 2. 官方 App 内部链路（反编译自内存转储的解密 dex）

来源：`<本地解码目录>/sources/...`（自 `app0.dex/app1.dex/app2.dex` 反编译；官方 APK 经加固，需 root 从进程内存转储）。

- 入口：`FragmentHomeActivity`（点校园码）→ `CampusCodeHomePresenter.getQrCode(userInfo, UnionPayWayBean)` → `CampusCodeServiceApi.getCampusCodeKey(customerCode)` → `GetCampusCodeKeyResult`。
  - `GetCampusCodeKeyResult`：`{cardsnr, newUid, wanxiao:{d,e,t2,t3,time,version}, newcapec:{d,e,t2,t3,time,version}}`。
  - 取回的 JSON 经 `HceCoreTripleDESEncry.encrypt(... NC_PUBLIC_KEY)` 加密后存 SharedPreferences `virtual.card.campusCode.<customerCode><userId>.xml`；同时记录 `campusCodeKeyTimeDiff = serverTime - 本机时间`（毫秒）。密钥有效期校验：`|now-serverTime|/3600 < wanxiao.t2`（小时）。
- 拼码逻辑 `com/newcapec/mobile/campuscode/business/CampusCodeGenUtils.java`：
  ```
  gen17Code(keyBean, str, timeDiff) =
      CapecHceCoreUtil.generateTOTP(hex(d), hex(e),
          System.currentTimeMillis() - timeDiff, hex(str), keyBean.t3)   // 6 位
  genCode(keyResult, str) =
      StubApp.getString2(42081)                       // 固定前缀（尚未解出）
      + gen17Code(wanxiao, newUid, timeDiff).substring(2)
      + gen17Code(newcapec, cardsnr, timeDiff)
      + str                                           // UnionPayWayBean.campusCodeBankCardUnique（支付通道唯一号）
  ```
- 另一条 HCE 离线流程（供参考，已在此前抓包 `ncp_cap4` 验证）：`POST https://vmcard.59wanmei.com/tsm_iface/app_service.action`，body `{appVersion, cardsnr, command:"getNewCapecKey", customerCode:"804", imei, mobileModel, msisdn, os, partner:1, sessionId}` → `{d,e,t2,t3,time,version}`（这组 d/e 用于 HCE，不等同 CampusCode 的密钥）。
- 尚未抓到 `getCampusCodeKey` 本身（可能还有其他域名/走原生请求）；`StubApp.getString2(42081)` 前缀保存在加固字符串池，待运行时取值或从二维码内容反推。
- 校园码 UI 带 FLAG_SECURE，截屏/录屏全黑；`uiautomator` 也拿不到内容。

## 3. 原生库 `libCapecHceCore.so` 逆向

- 官方 APK（`com.newcapec.mobile.ncp` 6.0.0，arm64）中 159,288B；为加固后的壳库：`JNI_OnLoad`（0x566c）经 GOT 间接调用，dynsym 全是随机符号（如 `I5560LN1cGe`），真正的代码/字符串在运行时解密。
- 在 CampusHub 里直接 `System.loadLibrary("CapecHceCore")` → `UnsatisfiedLinkError: JNI_ERR returned from JNI_OnLoad`；先塞入官方 `files/zl/libjutils.so` 后虽然不再报 JNI_ERR，但 native 方法仍未注册（`No implementation found ... generateTOTP`）→ 结论：**不建议继续搬 .so**。
- 已从官方进程内存转储到解密后的真实代码+数据区（`/proc/<pid>/maps` 中 libCapecHceCore 后的 44KB `[anon:.bss] r-xp`），保存为 `<本地分析目录>/capec_bss.bin`。可见字符串：`Java_cn_newcapec_hce_util_CapecHceCoreUtil_generateTOTP`、`generateTOTPSha1`、`generateTOTPSha256`、`SHA256`、`AES_cfb128_encrypt`、`SHA1`、`PEM_read_bio_RSA_PUBKEY`，以及格式串 `%s_hmac_sha1=...`、`%s_hmac_sha256=...`、`%d%02d%010lld%06d`、`17%019lld%05d`、`%s_qrcode_data:%s`、`%s_totpCode=%s`、`%s_code:%s` 等。
- 反调试：进程用 tracer 子进程盯 `TracerPid`；杀 tracer 后 App 约 0.1s 内自杀退出；Frida 附加不可行。尝试 Frida Gadget 经 `wrap.<pkg>` 属性注入，被 SELinux 拒绝 `execute_no_trans`（exit 126），已恢复 wrap 属性并清理 Gadget 文件。
- 已清理在 CampusHub 中为排查临时加入的 `RootDebugReceiver`、`cn/newcapec/.../CapecHceCoreUtil.java`、`jniLibs` 中的官方 `.so`；重新构建 `dist/CampusHub-0.1.0-alpha-m17.apk`。

## 4. 重大突破：官方 App 把动态码每一步打进 logcat（tag `LOG_HCE`）

打开校园码页面后 `adb logcat -s LOG_HCE` 直接输出生成全过程（原文已移入本地 `docs/private/`，样例 dKey 对应 wanxiao 或 newcapec 其中一组）：

```
generateTOTP_cDkey=<dKey>
generateTOTP_currentTimeMillis=<毫秒时间戳>
generateTOTP_secondTime=<秒>
generateTOTP_minutesTime=<floor(second/180)>
generateTOTP_totalsec=<second % 180>
generateTOTP_minoffset=<totalsec / 60>
generateTOTP_secoffset=<totalsec % 60>
generateTOTP_cTime=<8 字节大端 hex>
generateTOTPSha1_hmac_sha1=<HMAC-SHA1 输出>
generateTOTP_d1=<6 位动态截断码>
generateTOTP_Cardsnr1=<输入 cardsnr 与 BCD 的 XNOR 结果>
generateTOTP_Cardsnr1_=<Cardsnr1 XOR secoffset>
generateTOTP_cardsnr1_k=<Cardsnr1_ 十进制>
generateTOTP_cNumber19=<19 位拼接结果>
generateTOTP_cNumber19Sort=<19 位置换结果>
generateTOTP_cNumber20Sort=<前补 0 的 20 位>
generateTOTP_cQr=<二维码数据>
generateTOTP_cDes3IV=<eKey 前 8 字节>
generateTOTP_cEkeyLast8=<eKey 后 8 字节>
generateTOTP_cDes3Key=<派生 24 字节密钥>
generateTOTP_cMacTmp=<MAC 中间值>
generateTOTP_cMac=<2 字节十六进制>
generateTOTP_iMac=<cMac 十进制>
generateTOTP_cToken=<"17" + cNumber19Sort + 5 位 iMac>
```

两次日志相隔 60s（`minutesTime` 不变、`secondTime` +60，`d1`/`Mac` 变化）→ 同一步长内码也会按秒/分钟偏移变化。

**这等于现成 oracle**：后续只需开官方校园码页并 `adb logcat -s LOG_HCE`（建议先用 `logcat -c`，并过滤），即可拿到任意时刻的输入与中间值，对拍自研实现；`%s_qrcode_data:%s` / `%s_totpCode=%s` 等字符串说明部分分支还会把最终 `qrcode_data` 打进日志（尚未在样例中命中，可继续翻页面/切换高能模式触发）。

## 5. 下一步（按优先级）

1. **锁定完整算法**：对 `capec_bss.bin` 中 `generateTOTP`/`generateTOTPSha1`/`generateTOTPSha256` 附近代码用 Capstone/IDA 反汇编（无 ELF 头，需按函数序言/字符串 xref 定位），或直接根据 trace 反推：HMAC-SHA1 的 key/message、d1 取数方式、Cardsnr XOR 0x38383838、`cNumber19` 拼接顺序、3DES-CBC/MAC 参数。
2. **拿到两组真实密钥**：抓 `getCampusCodeKey` 响应（或从 `virtual.card.campusCode.<customerCode><userId>.xml` 用运行时密钥解开；`NC_PUBLIC_KEY` 来自 `StubApp.getString2(6039)`）；并取 `UnionPayWayBean.campusCodeBankCardUnique` 与固定前缀 `StubApp.getString2(42081)`。
3. 在 `service/wanxiao` 中实现 `getCampusCodeKey` + 本机 TOTP 生成 + UI（展示本人校园码、倒计时刷新、FLAG_SECURE 或提示）；只展示本人码，不截屏缓存。

## 6. 证据/产物位置

- `docs/private/wanxiao-campuscode-trace.txt`（已 gitignore）：`LOG_HCE` 原始日志（52 行，两次生成）。
- 本机临时分析文件（不在仓库）：`<本地分析目录>/capec_bss.bin`（解密代码/数据 45,056B）、`libCapecHceCore.so`、`ncp_cap4/*.jsonl`（含 `getNewCapecKey`、卡信息 `scardsnr=<cardsnr>`、姓名等）、`<本地解码目录>`（反编译源码）、`<本地分析目录>`。
- 稳定包：`dist/CampusHub-0.1.0-alpha-m17.apk`，sha256 `4ecb6845808731282c40a2258c51d6edd5a820755a7af2e4a86417d38b8a79a1`，已安装并验证启动正常，调试接收器已移除。
- 设备清理：已删除官方 App 私有目录下临时 Gadget 文件、`wrap.com.newcapec.mobile.ncp` 已清空、系统代理为 `:0`。

## 7. 追加：对 trace 的精确核对（23:18–23:22）

- `cNumber19` 已验证就是格式串 `%d%02d%010lld%06d` 的产物（顺序：`minoffset`, `secoffset`, `cardsnr1_k`, `d1`）：
  - 例：1 + "56" + "<cardsnr1_k>" + "<d1>" = `<cNumber19>`；第二次 minoffset=2 → `<cNumber19>`（两者只差首位）。
- `generateTOTPSha1_hmac_sha1` 在同一 180s 窗口内两次调用完全相同（只依赖 `minutesTime`/`cTime`，不含 60s 内偏移）→ HMAC 的输入应只与 `cTime`（0x98718F，5 分钟步进）相关。
- `cNumber19Sort` 是 `cNumber19` 数字的一种固定**乱序重排**（非按数值排序）：对比两次 trace（输入仅第 1 位 1→2），输出仅第 13 位 1→2 → **输入第 1 位映射到输出第 13 位**，其余位置映射固定。需从反汇编或更多样例还原完整 19 位排列表。
- `cNumber20Sort`/`cQr` = `"0" + cNumber19Sort`。
- `iMac` = `cMac` 的十进制：`cMac=<cMac>`（hex）→ `iMac=<iMac>`。
- `cToken = "17" + cNumber19Sort + %05d(iMac)`（格式 `17%019lld%05d`），如 `17` + `<cNumber19Sort>` + `<iMac>` = `<cToken>`。
- 仍待解：HMAC key/message（用已知 `dKey`+`eKey` 与 `cTime` 反推 hmac_sha1）、d1 取 6 位的方式、DES3 的 key/IV 与 MAC 生成、固定前缀 `StubApp.getString2(42081)`。

## 8. 继续抓包（2026-12-26 23:27–12-27 00:10）：接口地址/信封 + 新 trace + 算法核对

- **清除本机密钥缓存并重开校园码**（`virtual.card.campusCode.<customerCode><userId>.xml` 备份后删除）→ 官方 App 重新生成成功，证明整条链路（取密钥/算码/展示）可重放；`getCampusCodeKey` 走 `https://app.59wanmei.com/campus/service_iface46/servicenew.action`（mitmproxy 抓包日志显示客户端对该域名 **TLS 证书校验失败**：`app.59wanmei.com` 有 pinning/自定义信任，其它 `*.59wanmei.com` 正常被代理）。
- 从官方进程堆内存（root 用 Frida 辅助进程调用 libc `pread/memmem` 扫描 /proc/PID/mem，3.3s 扫 2.4GB）读到：
  - 服务请求信封（UTF-16 JSON）：`{"appcode":"M002","customerid":804,"data":{},"dataValue":{},"deviceId":"<deviceId>","name":"hgZSe","nfcEnable":true,"qudao":"xiaomi","requestMethod":"service_iface46/servicenew.action","screenHeight":2245,"screenWidth":1080,"service":"XYM_001","serviceData":"XYM_001","systemType":"android","telphoneinfo":"15","telphonemodel":"<model>","userid":<userId>,"versioncode":"1050837101","versionname":"5.8.37"}`。
  - 另有带长 base64（RSA/3DES 密文）`data` 的同信封请求、`campusSign` 头、以及 `XYM_001` 服务返回的状态 JSON：`... "rst":"17code","needPayPlatformNfc":false,"needSetPwd":false,"newUid":"<newUid>","newcomer":false,"nfc":true,... "oneKeyPay":false,"oneKeyPayMenu":true ...`。
  - 密钥明文 JSON（UTF-16）：`{"cacheTime":1798300825000,"d":"<dKey>","e":"<eKey>","keyExpired":true,"resultCode":0,"resultMessage":"success","t2":1,"t3":3.0,"time":"20261227000025","timeDiff":-2415,"version":"0011"}`；前一天/key 轮换前为 `d=<dKey>,e=<eKey>,time=20261226234115`。**密钥在 00:00 轮换**（00:00:25 新 key 生效），`getNewCapecKey` 响应变异步：`{"d":..,"e":..,"resultCode":0,"resultMessage":"success","t2":1,"t3":3,"time":"2026122700002500","version":"0011"}`。
  - 另见 `XYM_001` 与 `newUid=<newUid>`、H5 URL `https://saas.17wanxiao.com/cardStyle/code.html`。
- **算法核对（4 次 `LOG_HCE` trace：23:11、23:11:56、23:33、00:06 新 key）**：
  - 步长 180s：`minutesTime=floor(secondTime/180)`、`cTime=大端 8B hex(minutesTime)`、`totalsec=sec%180`、`minoffset=totalsec/60`、`secoffset=sec%60`。
  - **`hmac_sha1 = HMAC-SHA1(key=dKey, msg=cTime 8B)` 已用 3 条 trace 全匹配**。
  - **`d1` = 标准 HOTP 动态截断**：offset=hmac[-1]&0xf，`(hmac[offset..offset+4] & 0x7fffffff) % 10^6`（3 条全匹配）。
  - `Cardsnr1_ = Cardsnr1 XOR (secoffset × 0x01010101)`（56→0x38383838、37→0x25252525、20→0x14141414 均验证）；`cardsnr1_k = decimal(Cardsnr1_)`。
  - `cNumber19 = "%d%02d%010lld%06d" % (minoffset, secoffset, cardsnr1_k, d1)`（3 条验证）；`cNumber20Sort="0"+cNumber19Sort`；`cToken = "17" + cNumber19Sort + "%05d"(iMac)`，`iMac = decimal(hex(cMac))`（`cMac=<cMac>→<iMac>`、`<cMac>→<iMac>`）。
  - `cNumber19Sort` = `cNumber19` 的固定下标重排（3 条 trace 约束下只有 3 个候选置换，尚差 1 条 trace 消除重复数字歧义；已知输入第 1 位→输出第 13 位）。
  - 仍待解：`Cardsnr1` 来源（可能是输入 `cardsnr`/`newUid` 经原生变换或时间相关生成，当前 4 个值：<Cardsnr1>、<Cardsnr1>、<Cardsnr1>）；`cDes3Key`（eKey 末 8B + 16B 派生）、`cDes3IV`（eKey 前 8B）、`cMacTmp/cMac` 的 3DES-CBC/MAC 细节；wanxiao 部分（`gen17Code(wanxiao,newUid).substring(2)`）在日志中只出现一次 generateTOTP，需再确认实际拼接/前缀 `42081`。
  - 新 trace（00:06，新 key）：d/e 与中间值均为动态派生数据，本仓库不复写具体值，详见本地 `docs/private/` 原文。


## 9. 算法完全还原与 CampusHub 落地（2026-12-27 00:20–01:20）

### 9.1 `capec_bss.bin` 反汇编补齐的细节（对 9 条 `LOG_HCE` trace 端到端验证 9/9 通过）

- **cNumber19Sort 置换表**（19 位固定重排，输出第 i 位 = 输入第 PERM[i] 位）：
  `PERM = [5,2,4,8,1,3,9,7,6,10,16,18,0,15,11,13,12,17,14]`
  - 例：`<cNumber19>` → `<cNumber19Sort>`；`<cNumber19>` → `<cNumber19Sort>`。
- **Cardsnr1**（`Charactersnr1` 来源已解）：`Cardsnr1[i] = ~(input[i] XOR bcd[i])`（i=0..2），第 4 字节复用 `bcd[0]`；其中 `input` 为传入的 4 字节十六进制串（newcapec 为 `scardsnr`，如 `12345678`），`bcd` 为 6 位 d1 的 BCD 3 字节（如 `d1=<d1>` → `97 61 73`）。
- **Cardsnr1_**：4 字节各 XOR `secoffset`（等价 `XOR (secoffset*0x01010101)`），转无符号 32 位十进制 `cardsnr1_k`。
- **cNumber19**：`String.format("%d%02d%010d%06d", minoffset, secoffset, cardsnr1_k, d1)`。
- **零售 MAC（ISO 9797-1 MAC 算法 3）**：
  - `K1 = eKey[8:16]`，`K2 = ~K1`（逐字节取反），`IV = eKey[0:8]`；
  - 输入 = `"0"+cNumber19Sort` 做 hex 解码的 10 字节，右侧补 `0x80` + 0 到 16 字节；
  - `DES-CBC(K1, IV)` 加密两块 → `D_K2` → `E_K1`，取前 4 字节 `cMacTmp`；
  - `cMac = %02X%02X(cMacTmp[0]^cMacTmp[2], cMacTmp[1]^cMacTmp[3])`，`iMac = parseInt(cMac,16)`。
- **cToken** = `"17" + cNumber19Sort + %05d(iMac)`（26 位）。**官方 App 展示的 17code 二维码内容就是该 26 位 cToken 本身**（`VirtualCardHomePresenter.getCode` 字节码显示直接以 `CapecHceCoreUtil.doGenerateTOTP(...)` 返回值构造 `ResHceCapecToken` 并交 `QRCodeUtil.Create2DCode`，无额外前缀/银行卡唯一号拼接）。

### 9.2 当前 5.8.37 实际接口（与 `CampusCodeServiceApi` 旧路径无关）

1. **登录响应里的 `user.bindEcardInfo[0].param.scardsnr`** 直接给出 `cardsnr`（示例 `12345678`，其十进制即 `asn=305419896`，两者互为 hex；实际值以登录响应为准）。
2. **取密钥**（TSM 明文接口，不套 3DES 信封，`campusSign` 也不需要）：
   - `POST https://vmcard.59wanmei.com/tsm_iface/app_service.action`（`vmcard.17wanxiao.com` 同样可用），`Content-Type: application/json`。
   - 请求 JSON（`HceGetNewCapecKeyReq.toString()`）：
     `{"appVersion":1050837101,"cardsnr":"12345678","command":"getNewCapecKey","customerCode":"804","imei":"<deviceId>","mobileModel":"<model>","msisdn":"<phone>","os":"android 15","partner":1,"sessionId":"<登录握手 sessionId>"}`
     - 需要**已登录的 sessionId**（仅完成握手未登录的 session 返回 `800122058 暂时无法提供服务`）；`imei` 不严格校验；`customerCode` 即登录用户 `customId`（804）。
   - 响应：`{"d":"...","e":"...","resultCode":0,"resultMessage":"success","t2":1,"t3":3,"time":"2026122701111100","version":"0011"}`；`time` 为服务器当前时间 `yyyyMMddHHmmss` + `00`（东八区），用于校准本机时钟；`d` 按整点轮换。
3. **本地生成**：`timeDiff = serverTime - 本机时间`，`code = generateTOTP(d, e, System.currentTimeMillis() - timeDiff, scardsnr, t3, 6)`，二维码内容 = `code`。
4. 其他旁证接口：
   - `command=getCampusCodeKey` 在 TSM 接口同样可用（返回 `cardsnr/newUid/wanxiao{d,e,t2,t3,time,version}/newcapec{...}`），但当前 17code 界面走的是 `getNewCapecKey + cardsnr` 这条；我们的登录态调用时服务端返回 `cardsnr=00000000`，不取它作 `scardsnr`。
   - `getNewCapecKey` 与 `getCampusCodeKey` 返回的 d 不同；官方日志 trace 与 `getNewCapecKey` 的 d 完全一致。
   - 新网关 `https://app.59wanmei.com/campus/service_iface46/servicenew.action` 需 3DES 信封（session+appKey，campusSign=sha256(body)），本次验证时已确认其可用于 XYM_001 动态组件，但不是校园码取密钥所必需。

### 9.3 落地实现（CampusHub）

- `service/wanxiao/.../protocol/WanxiaoCampusCode.kt`：`WanxiaoCampusCodeGen.generateTOTP(...)` 纯 Kotlin 实现上述算法（HMAC-SHA1、HOTP 截断、BCD/XNOR、置换、DES 零售 MAC），无 native 依赖。
- `WanxiaoClient.kt`：
  - 登录 `finishLogin` 从 `user.bindEcardInfo[0].param` 解析并持久化 `scardsnr/asn`（CredentialStore）；
  - 新增 `campusCode()`：TSM `getNewCapecKey` 拉密钥（内存缓存到下一整点前 1 分钟，`timeDiff` 用响应 `time` 校准），调用 `generateTOTP` 返回 26 位码；
  - 旧会话未保存 `scardsnr` 时返回“缺少校园卡参数，请退出后重新登录一次完美校园以同步虚拟卡信息”。
- `WanxiaoController` / `WanxiaoScreens`：首页新增校园码卡片，用 zxing `QRCodeWriter` 本地渲染二维码（不截图、不上传），每分钟自动刷新 + 手动刷新；提示仅本人使用。`WanxiaoService` 能力矩阵加入 `campus_code`。
- 测试：`service/wanxiao/src/test/.../WanxiaoCampusCodeTest.kt` 4 条官方向量（23:10:54、23:11:54、00:20:18、00:57:38、01:00:38 等均验证）全过；总单测 9 项（WanxiaoCryptoTest 5 + WanxiaoCampusCodeTest 4）。
- 真机冒烟：`dist/CampusHub-0.1.0-alpha-m18.apk`（sha256 `223e9e027d39c03385ebf3cbdfcbc95f551d8b8495813fe3441b4c81091f1cda`）已安装启动；实际登录/生成码需用本人登录态（本次联调触发过官方 `autoLogin` 旧 token，单会话策略可能已使旧 CampusHub 会话失效，重新登录一次即可同时拿到新的 `scardsnr`）。
- 安全/边界：仅展示本人校园码；不代刷、不保存二维码图片、不截图转发；不实现充值/挂失/改密。
