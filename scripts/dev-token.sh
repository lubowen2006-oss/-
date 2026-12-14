#!/usr/bin/env bash
# 刷新演示用 token 到 /tmp（登录后写入，6 小时+有效；过期重新跑即可）
#
# 用法：
#   bash scripts/dev-token.sh                 # 生成 wangfang/zhangwei/liming 三个
#   bash scripts/dev-token.sh wangfang        # 只生成一个，并打印 token 前 20 位
#
# 输出文件：
#   wangfang -> /tmp/admin.token
#   zhangwei -> /tmp/emp.token
#   liming   -> /tmp/lead.token
#   其他账号 -> /tmp/<username>.token
#
# 注意：token 是凭证，文件权限设为 600；演示投屏时不要 cat 完整内容。
set -uo pipefail

API="${API:-http://127.0.0.1:8432}"
DEFAULT_USERS=(wangfang zhangwei liming)
USERS=("${@:-}")
[ -z "${USERS[0]:-}" ] && USERS=("${DEFAULT_USERS[@]}")

if [ "$(curl -s -o /dev/null -m 5 -w '%{http_code}' "$API/v3/api-docs" 2>/dev/null)" != "200" ]; then
  echo "❌ 后端未就绪：$API/v3/api-docs 不是 200"
  exit 1
fi

file_for() {
  case "$1" in
    wangfang) echo /tmp/admin.token ;;
    zhangwei) echo /tmp/emp.token ;;
    liming)   echo /tmp/lead.token ;;
    *)        echo "/tmp/$1.token" ;;
  esac
}

fail=0
for user in "${USERS[@]}"; do
  token=$(curl -s -m 10 -X POST "$API/api/user/login" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$user\",\"password\":\"123456\"}" \
    | python3 -c 'import sys,json;print((json.load(sys.stdin).get("data") or {}).get("token") or "")' 2>/dev/null)
  if [ -z "$token" ]; then
    echo "❌ $user 登录失败（账号/密码/后端）"
    fail=1
    continue
  fi
  out=$(file_for "$user")
  printf '%s' "$token" > "$out"
  chmod 600 "$out"
  echo "✅ $user -> ${out}（${#token} 字符，前 20 位 ${token:0:20}…）"
done

if [ "$fail" -eq 0 ]; then
  echo
  echo "提示：token 默认 8 小时过期；过期后重新执行本脚本即可。"
fi
exit "$fail"
