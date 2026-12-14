#!/usr/bin/env bash
# 一键把演示环境重置为初始状态（可重复执行）
#
# 用法：
#   bash scripts/reset-demo.sh                # 重置数据库 + 修复头像 + 清缓存
#   bash scripts/reset-demo.sh --no-avatar    # 只重置数据库 + 清缓存（头像留到演示时上传）
#   bash scripts/reset-demo.sh --warm-ai      # 重置后再预热一次 AI（避免演示首次调用超时）
#
# 它做了四件事：
#   1. 执行 sql/reset_demo.sql（18 张表清空 + 重新导入演示数据，不删库不改结构）
#   2. 清空 Redis 里的 ent:cache:* / ent:auth:*（避免旧缓存/旧黑名单影响）
#   3. 给张伟重新上传一张头像并写回 sys_user.avatar（种子头像对象在本机 MinIO 不存在）
#   4. 打印重置后的基线数字，供对照
#
# 前提：五服务在跑；数据库密码从项目根目录 .env 读取（不会打印）。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API="http://127.0.0.1:8432"
AVATAR_SRC="$ROOT/项目代码/front/public/admin_03_vector-teamwork.jpg"
DO_AVATAR=1
WARM_AI=0

for arg in "$@"; do
  case "$arg" in
    --no-avatar) DO_AVATAR=0 ;;
    --warm-ai)   WARM_AI=1 ;;
    -h|--help)   sed -n '2,20p' "$0"; exit 0 ;;
    *) echo "未知参数：${arg}（支持 --no-avatar / --warm-ai）"; exit 2 ;;
  esac
done

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red()   { printf "\033[31m%s\033[0m\n" "$1"; }
gray()  { printf "\033[90m%s\033[0m\n" "$1"; }
bold()  { printf "\n\033[1m%s\033[0m\n" "$1"; }
fail()  { red "  ❌ $1"; exit 1; }

http_code() { curl -s -o /dev/null -m 10 -w '%{http_code}' "$@" 2>/dev/null; }

# ---------------------------------------------------------------- 读取 .env
[ -f "$ROOT/.env" ] || fail "未找到 $ROOT/.env"
set -a
# shellcheck disable=SC1091
. "$ROOT/.env"
set +a

[ -n "${MYSQL_PASSWORD:-}" ] || fail ".env 中缺少 MYSQL_PASSWORD"
MYSQL_USERNAME="${MYSQL_USERNAME:-root}"

mysql_cmd() {
  MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -P3306 -u"$MYSQL_USERNAME" --default-character-set=utf8mb4 "$@"
}

# ---------------------------------------------------------------- 1. 数据库
bold "1. 重置数据库"
[ -f "$ROOT/sql/reset_demo.sql" ] || fail "未找到 sql/reset_demo.sql"
if mysql_cmd enterprise_admin < "$ROOT/sql/reset_demo.sql" >/dev/null 2>&1; then
  green "   ✅ 已执行 sql/reset_demo.sql"
else
  fail "重置失败：MySQL 是否在跑？密码是否正确？（看 .env）"
fi

# ---------------------------------------------------------------- 2. 头像
bold "2. 修复张伟头像（MinIO）"
if [ "$DO_AVATAR" -eq 0 ]; then
  gray "   ⏭  --no-avatar：跳过（演示时在个人信息页手动上传）"
elif [ "$(http_code "$API/v3/api-docs")" != "200" ]; then
  gray "   ⏭  后端未启动，跳过头像上传（启动后可重跑本脚本）"
elif [ ! -f "$AVATAR_SRC" ]; then
  gray "   ⏭  找不到素材 ${AVATAR_SRC}，跳过"
else
  TOKEN=$(curl -s -m 10 -X POST "$API/api/user/login" \
    -H 'Content-Type: application/json' \
    -d '{"username":"zhangwei","password":"123456"}' \
    | python3 -c 'import sys,json;print((json.load(sys.stdin).get("data") or {}).get("token") or "")' 2>/dev/null)
  if [ -z "$TOKEN" ]; then
    gray "   ⏭  登录失败，跳过头像上传"
  else
    UPLOAD=$(curl -s -m 20 -X POST "$API/api/file/upload" \
      -H "Authorization: Bearer $TOKEN" \
      -F "file=@$AVATAR_SRC" -F "storage=minio")
    AVATAR_URL=$(printf '%s' "$UPLOAD" | python3 -c 'import sys,json;print((json.load(sys.stdin).get("data") or {}).get("url") or "")' 2>/dev/null)
    if [ -z "$AVATAR_URL" ]; then
      gray "   ⏭  上传失败：$UPLOAD"
    else
      mysql_cmd enterprise_admin -e "UPDATE sys_user SET avatar='$AVATAR_URL' WHERE username='zhangwei';" >/dev/null 2>&1
      if [ "$(http_code "$AVATAR_URL")" = "200" ]; then
        green "   ✅ 头像已更新：$AVATAR_URL"
      else
        red "   ⚠️  头像已写入数据库，但代理访问异常：$AVATAR_URL"
      fi
    fi
  fi
fi

# ---------------------------------------------------------------- 3. AI 预热（可选）
bold "3. AI 预热"
if [ "$WARM_AI" -eq 0 ]; then
  gray "   ⏭  未启用（加 --warm-ai 可预热一次）"
else
  LT=$(curl -s -m 10 -X POST "$API/api/user/login" \
    -H 'Content-Type: application/json' \
    -d '{"username":"liming","password":"123456"}' \
    | python3 -c 'import sys,json;print((json.load(sys.stdin).get("data") or {}).get("token") or "")' 2>/dev/null)
  TASK_ID=$(curl -s -m 10 -H "Authorization: Bearer $LT" "$API/api/approval/tasks?pageNum=1&pageSize=5" \
    | python3 -c 'import sys,json;r=(json.load(sys.stdin).get("data") or {}).get("records") or [];print(r[0]["taskId"] if r else "")' 2>/dev/null)
  if [ -z "$LT" ] || [ -z "$TASK_ID" ]; then
    gray "   ⏭  没有待办任务，跳过"
  else
    # 推理模型冷启动偶尔 >10s；最多 3 次，直到 fallback=false
    warm_ok=0
    for attempt in 1 2 3; do
      RESULT=$(curl -s -m 30 -X POST "$API/api/ai/approval-advice" \
        -H "Authorization: Bearer $LT" -H 'Content-Type: application/json' \
        -d "{\"taskId\":$TASK_ID}" \
        | python3 -c 'import sys,json
x=(json.load(sys.stdin).get("data") or {})
print("%s|%s|%s" % (x.get("fallback"), x.get("model"), x.get("costMs")))' 2>/dev/null)
      FALLBACK=${RESULT%%|*}
      REST=${RESULT#*|}
      printf "   第 %s 次：fallback=%s model=%s costMs=%s\n" "$attempt" "$FALLBACK" "${REST%%|*}" "${REST#*|}"
      if [ "$FALLBACK" = "False" ] || [ "$FALLBACK" = "false" ]; then
        warm_ok=1
        break
      fi
    done
    if [ "$warm_ok" = "1" ]; then
      green "   ✅ AI 已预热（演示时首次点击应能稳定返回）"
    else
      gray "   ⏭  三次都降级了：检查 DEEPSEEK_API_KEY / 网络；演示时会显示“AI 降级建议”，可再点一次"
    fi
  fi
fi

# ---------------------------------------------------------------- 4. Redis
bold "4. 清理 Redis 缓存 / 黑名单 / 限流"
if [ "$(redis-cli ping 2>/dev/null)" != "PONG" ]; then
  gray "   ⏭  Redis 未运行，跳过"
else
  removed=0
  for pattern in 'ent:cache:*' 'ent:auth:*'; do
    while IFS= read -r key; do
      [ -n "$key" ] || continue
      redis-cli del "$key" >/dev/null 2>&1 && removed=$((removed + 1))
    done < <(redis-cli --scan --pattern "$pattern" 2>/dev/null)
  done
  green "   ✅ 已清理 $removed 个 key（剩余 dbsize=$(redis-cli dbsize 2>/dev/null)）"
fi

# ---------------------------------------------------------------- 5. 基线核对
bold "5. 重置后基线"
COUNTS=$(mysql_cmd -N -e "SELECT
  (SELECT COUNT(*) FROM sys_user),
  (SELECT COUNT(*) FROM leave_request WHERE status='pending'),
  (SELECT COUNT(*) FROM reimbursement WHERE status='pending'),
  (SELECT COUNT(*) FROM sys_audit_event),
  (SELECT used_days FROM leave_balance WHERE user_id=3 AND year=2026 AND leave_type='病假');" enterprise_admin 2>/dev/null)
read -r USERS PENDING_LEAVE PENDING_REIMB AUDIT SICK_USED <<< "$COUNTS"

printf "   用户=%s  待审请假=%s  待审报销=%s  审计=%s  张伟病假已用=%s\n" \
  "${USERS:-?}" "${PENDING_LEAVE:-?}" "${PENDING_REIMB:-?}" "${AUDIT:-?}" "${SICK_USED:-?}"

ok=1
[ "${USERS:-0}" = "7" ] || ok=0
[ "${PENDING_LEAVE:-0}" = "2" ] || ok=0
[ "${PENDING_REIMB:-0}" = "2" ] || ok=0
[ "${AUDIT:-0}" = "4" ] || ok=0
[ "${SICK_USED:-0}" = "2" ] || ok=0

if [ "$ok" = "1" ]; then
  green "   ✅ 基线正确（7 / 2 / 2 / 4 / 2）"
  bold "完成"
  green "👉 演示前请刷新浏览器页面（旧页面可能还缓存着登录态和数据）"
  exit 0
else
  red "   ❌ 基线不符合预期，请检查是否导入 demo_seed.sql / 是否连接了正确的库"
  exit 1
fi
