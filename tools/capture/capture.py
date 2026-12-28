"""
mitmproxy addon：把指定域名的请求 / 响应按 JSONL 落盘，供协议固化使用。

用法（在 Windows 上）：
    pip install mitmproxy
    set CAPTURE_HOSTS=chaoxing.com,qiekj.com,17wanxiao.com,5idream.net
    mitmweb -s tools/capture/capture.py --listen-port 8080

产物：captures/capture-YYYYmmdd-HHMMSS.jsonl，每行一条 request / response，按 id 对应。
只抓本人账号的正常操作，captures/ 目录含登录凭据，不要外传或提交到仓库。
"""
from __future__ import annotations

import json
import os
import pathlib
import time

from mitmproxy import http

OUT_DIR = pathlib.Path(os.environ.get("CAPTURE_OUT", "captures"))
OUT_DIR.mkdir(parents=True, exist_ok=True)
OUT_FILE = OUT_DIR / time.strftime("capture-%Y%m%d-%H%M%S.jsonl")
HOST_FILTERS = [h.strip().lower() for h in os.environ.get("CAPTURE_HOSTS", "").split(",") if h.strip()]
MAX_BODY = int(os.environ.get("CAPTURE_MAX_BODY", str(512 * 1024)))
KEEP_AUTH = os.environ.get("CAPTURE_KEEP_AUTH", "1") == "1"
SENSITIVE_HEADERS = {"cookie", "authorization", "token", "sign", "set-cookie"}


def _match(host: str) -> bool:
    host = host.lower()
    return not HOST_FILTERS or any(fragment in host for fragment in HOST_FILTERS)


def _text(raw: bytes | None) -> str | None:
    if raw is None:
        return None
    if len(raw) > MAX_BODY:
        head = raw[:MAX_BODY].decode("utf-8", "replace")
        return f"{head}...[truncated, total {len(raw)} bytes]"
    return raw.decode("utf-8", "replace")


def _headers(headers) -> dict[str, str]:
    out: dict[str, str] = {}
    for key, value in headers.items():
        if not KEEP_AUTH and key.lower() in SENSITIVE_HEADERS:
            out[key] = "<redacted>"
        else:
            out[key] = value
    return out


def _append(record: dict) -> None:
    with OUT_FILE.open("a", encoding="utf-8") as handle:
        handle.write(json.dumps(record, ensure_ascii=False) + "\n")


def request(flow: http.HTTPFlow) -> None:
    if not _match(flow.request.pretty_host):
        return
    _append(
        {
            "type": "request",
            "id": flow.id,
            "ts": time.time(),
            "method": flow.request.method,
            "url": flow.request.pretty_url,
            "headers": _headers(flow.request.headers),
            "body": _text(flow.request.get_content(strict=False)),
        }
    )


def response(flow: http.HTTPFlow) -> None:
    if not _match(flow.request.pretty_host):
        return
    _append(
        {
            "type": "response",
            "id": flow.id,
            "ts": time.time(),
            "status": flow.response.status_code,
            "url": flow.request.pretty_url,
            "headers": _headers(flow.response.headers),
            "body": _text(flow.response.get_content(strict=False)),
        }
    )


def done() -> None:
    print(f"[capture] saved to {OUT_FILE.resolve()}")
