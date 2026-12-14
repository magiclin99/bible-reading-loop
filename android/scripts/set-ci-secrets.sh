#!/bin/bash
# 設定 .github/workflows/android-release.yml 簽章用的四個 repository secrets。
#
#   bash android/scripts/set-ci-secrets.sh
#
# 讀 ~/blr-secrets/android（可用 BLR_SECRETS_DIR 覆寫）：
#   blr-release.jks                                   → ANDROID_KEYSTORE_BASE64
#   signing.properties: storePassword, keyAlias, keyPassword
#                                                     → ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS, ANDROID_KEY_PASSWORD
# 每個值都經 stdin 交給 `gh secret set`：不印出、不放在命令列、不寫檔。
# 需要 gh 以 repo 擁有者登入（GH_TOKEN 也可）。可重複執行（覆寫這四個 secrets）。
set -euo pipefail

REPO="magiclin99/bible-reading-loop"
AND="${BLR_SECRETS_DIR:-$HOME/blr-secrets}/android"
PROPS="$AND/signing.properties"

die() { echo "set-ci-secrets: $*" >&2; exit 1; }
command -v gh >/dev/null || die "gh (GitHub CLI) is not installed"
for f in "$AND/blr-release.jks" "$PROPS"; do [ -s "$f" ] || die "missing or empty: $f"; done

prop() {   # Java .properties 的值，不印出；含反斜線的拒絕（Java 會反轉義）
    local v
    v="$(sed -n -E "s/^[[:space:]]*$1[[:space:]]*[=:][[:space:]]*//p" "$PROPS" | tail -n1 | tr -d '\r')"
    [ -n "$v" ] || die "$1 not found in $PROPS"
    case "$v" in *\\*) die "$1 in $PROPS contains a backslash; set this secret by hand" ;; esac
    printf '%s' "$v"
}

# 先全部檢查過再設定（管線中途失敗可能設成空值）
for k in storeFile storePassword keyAlias keyPassword; do prop "$k" >/dev/null; done
[ "$(basename "$(prop storeFile)")" = "blr-release.jks" ] \
    || die "storeFile in $PROPS does not point to blr-release.jks; check which keystore is the real one"

set_secret() { gh secret set "$1" -R "$REPO" >/dev/null; echo "set $1"; }

base64 < "$AND/blr-release.jks" | tr -d '\r\n' | set_secret ANDROID_KEYSTORE_BASE64
prop storePassword | set_secret ANDROID_KEYSTORE_PASSWORD
prop keyAlias      | set_secret ANDROID_KEY_ALIAS
prop keyPassword   | set_secret ANDROID_KEY_PASSWORD

echo "All four secrets are set on $REPO:"
gh secret list -R "$REPO"
