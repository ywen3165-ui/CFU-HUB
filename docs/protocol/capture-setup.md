# 抓包环境与操作手册

本文只保留通用抓包流程；个人设备型号、Root/证书细节、本机绝对路径等环境信息保存在本地 `docs/private/`（已 gitignore，不入库）。

## 准备

- 电脑：Python 3.10+，`pip install mitmproxy`
- 手机与电脑连接同一个 Wi-Fi，手机关闭 VPN / 私人 DNS
- 手机 Wi-Fi → 手动代理 → 电脑局域网 IP + 端口 8080
- 仅在本人账号、本人设备上抓包；`captures/` 含登录凭据，**不要外传或提交到仓库**

## 开始抓包

```bash
# 按服务设置过滤（域名以实际为准；不设置则全量抓，再在 jsonl 里筛）
export CAPTURE_HOSTS="chaoxing.com,qiekj.com,17wanxiao.com,5idream.net"
mitmweb -s tools/capture/capture.py --listen-port 8080
```

1. 手机浏览器打开 `http://mitm.it` 安装并信任证书（Android 7+ 可能需要将证书安装为系统证书）。
2. 打开官方 App，**一次只操作一个功能**（例如只点一次“直饮水开阀”），方便对照。
3. `Ctrl+C` 停止；产物在 `captures/capture-*.jsonl`，每行一条 `request` / `response`，按 `id` 对应。

## Android 7+ 证书不生效时

官方 App 可能不信任用户证书（特别是做了证书固定的）：

1. 用 LSPatch 打包 / Xposed 模块关闭目标 App 的 SSL Pinning；
2. 或 root 后把 mitmproxy 证书移到系统证书目录；
3. 或改用 `mitmproxy` + `frida` / `objection` 绕过 pinning。

## 各待抓包项起步过滤

| 模块 | 候选域名（待实测确认） | 要抓的操作 |
|---|---|---|
| 学习通 · 晚点名打卡 | `chaoxing.com` / 学校自建域名 | 进入晚点名打卡页并完成一次打卡 |
| 胖乖生活 · 吹风机 | `qiekj.com` | 扫吹风机码 → 选设备 → 下单/支付 → 开锁 → 结束 |
| 到梦空间 · 个人分数 | `5idream.net` 等 | 进入“到梦服务 / 成绩单 / 学分”页面 |
| 完美校园 · 余额 / NFC | `17wanxiao.com` 等 | 打开卡余额 / 流水页；打开虚拟卡二维码页 |

> 抓包记录先本地保存，整理时会把 cookie / token 脱敏；`capture.py` 默认保留鉴权头以便固化协议，需要脱敏时设置 `CAPTURE_KEEP_AUTH=0`。不要把真实账号信息、设备标识、动态密钥写进仓库文档，统一放到 `docs/private/`。
