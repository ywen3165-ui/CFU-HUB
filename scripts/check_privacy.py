#!/usr/bin/env python3
"""提交前隐私检查：拦截常见个人隐私/凭据与本地私有目录。"""
import os
import re
import subprocess
import sys

BLOCKED_PREFIXES = (
    "docs/private/",
    "captures/",
    "dist/",
    ".design-notes/",
    "local.properties",
)
ALLOWED_PHONES = {"13800000000", "13800001111", "13800000001", "12345678901"}
ALLOWED_EMAILS = {"ywen3165-ui@users.noreply.github.com"}


def staged_files():
    out = subprocess.check_output(
        ["git", "diff", "--cached", "--name-only", "--diff-filter=ACMR"],
        text=True,
        encoding="utf-8",
        errors="ignore",
    )
    return [line.strip() for line in out.splitlines() if line.strip()]


def main():
    problems = []
    for f in staged_files():
        if f.startswith(BLOCKED_PREFIXES):
            problems.append(f"{f}: 私有/生成文件不应提交（个人记录放 docs/private/，已 gitignore）")

    diff = subprocess.check_output(
        ["git", "diff", "--cached", "--unified=0", "--", ".", ":(exclude)docs/private"],
        text=True,
        encoding="utf-8",
        errors="ignore",
    )
    current_file = ""
    added_lines = []
    for line in diff.splitlines():
        if line.startswith("+++ b/"):
            current_file = line[6:]
            continue
        if not line.startswith("+") or line.startswith("+++"):
            continue
        text = line[1:]
        added_lines.append(text)
        for m in re.finditer(r"(?<!\d)1[3-9]\d{9}(?!\d)", text):
            if m.group(0) not in ALLOWED_PHONES:
                problems.append(f"{current_file}: 疑似手机号 {m.group(0)}")
        for m in re.finditer(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}", text):
            addr = m.group(0)
            if addr not in ALLOWED_EMAILS and not addr.endswith(("example.com", "users.noreply.github.com")):
                problems.append(f"{current_file}: 疑似邮箱 {addr}")
        for m in re.finditer(r"(?<!\d)[1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)", text):
            problems.append(f"{current_file}: 疑似身份证号")
        if re.search(r"(?i)[A-Za-z]:[\\/]+Users[\\/]+(?!<)[^\s`\"']+", text):
            problems.append(f"{current_file}: 疑似本机用户目录路径")
        if re.search(r"(?i)cookie2=[0-9a-f]{24,}", text):
            problems.append(f"{current_file}: 疑似真实 cookie2")

    denylist = os.path.join("docs", "private", "denylist.txt")
    if os.path.exists(denylist):
        with open(denylist, encoding="utf-8") as fh:
            terms = [line.strip() for line in fh if line.strip() and not line.startswith("#")]
        joined = "\n".join(added_lines)
        if any(term in joined for term in terms):
            problems.append("检测到本地隐私词表 docs/private/denylist.txt 中的敏感内容")

    if problems:
        print("❌ 隐私检查未通过：", file=sys.stderr)
        for p in problems[:30]:
            print(" - " + p, file=sys.stderr)
        print("请脱敏，或把个人记录放到已被忽略的 docs/private/ 下。", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
