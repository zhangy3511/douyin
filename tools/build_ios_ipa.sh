#!/usr/bin/env bash
# 在 macOS 上构建「未签名 IPA」（arm64），用于 Sideloadly / AltStore / 爱思助手 / 牛蛙助手 / TrollStore 自签安装。
# 用法：bash tools/build_ios_ipa.sh [输出目录，默认 dist]
# 也可以在 GitHub Actions（.github/workflows/ios-ipa.yml）里无 Mac 云端执行。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IOS="$ROOT/ios"
OUT="${1:-$ROOT/dist}"
VERSION="1.0.0"
IPA="$OUT/StreakKeeper-${VERSION}-unsigned.ipa"

command -v xcodebuild >/dev/null 2>&1 || { echo "错误：需要 macOS 并安装 Xcode 15+（找不到 xcodebuild）"; exit 1; }
command -v zip >/dev/null 2>&1 || { echo "错误：找不到 zip"; exit 1; }
if ! command -v xcodegen >/dev/null 2>&1; then
  command -v brew >/dev/null 2>&1 || { echo "错误：缺少 xcodegen，且没有 Homebrew。请先安装：brew install xcodegen"; exit 1; }
  echo "==> 安装 xcodegen"
  brew install xcodegen
fi

echo "==> Xcode: $(xcodebuild -version | head -1)"
echo "==> 生成工程"
cd "$IOS"
xcodegen generate

echo "==> 编译 Release（arm64，跳过签名）"
xcodebuild \
  -project StreakKeeper.xcodeproj \
  -scheme StreakKeeper \
  -configuration Release \
  -sdk iphoneos \
  -derivedDataPath "$IOS/build/DerivedData" \
  ARCHS=arm64 \
  ONLY_ACTIVE_ARCH=NO \
  CODE_SIGNING_ALLOWED=NO \
  CODE_SIGNING_REQUIRED=NO \
  CODE_SIGN_IDENTITY="" \
  build

APP="$IOS/build/DerivedData/Build/Products/Release-iphoneos/StreakKeeper.app"
[ -d "$APP" ] || { echo "错误：未找到编译产物 $APP"; exit 1; }

echo "==> 打包 IPA"
STAGE="$IOS/build/ipa"
rm -rf "$STAGE"
mkdir -p "$STAGE/Payload" "$OUT"
cp -R "$APP" "$STAGE/Payload/"
rm -f "$IPA"
(cd "$STAGE" && zip -qry "$IPA" Payload)

echo "==> 完成：$IPA"
ls -lh "$IPA"
echo "下一步：用 Sideloadly / AltStore / 爱思助手 以你的 Apple ID 对 IPA 签名后安装到 iPhone（详见 ios/README.md）。"
