#!/usr/bin/env bash
set -euo pipefail
# 工程目录含中文，AGP 对非 ASCII 路径不友好；通过 ASCII 联接目录 D:/CampusHubBuild 构建。
# 联接已在首次搭建时创建；若丢失，请在 Windows 上建立指向工程目录的目录联接（Junction）。
cd /d/CampusHubBuild
export JAVA_HOME="${JAVA_HOME:-/d/DevTools/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-/d/DevTools/gradle-home}"
./gradlew :app:assembleDebug "$@"
