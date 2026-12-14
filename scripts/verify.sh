#!/usr/bin/env bash
# 企业后台管理系统 · 一键验收自检
#
# 用法：
#   bash scripts/verify.sh             # 常规自检（不调用付费 AI 接口）
#   bash scripts/verify.sh --with-ai   # 额外真实调用一次 DeepSeek（会产生少量费用）
#
# 说明：
#   - 读取项目根目录 .env（不会打印任何密钥）；
#   - 只做只读检查与登录/登出，不改业务数据；
#   - 全部通过退出码 0，有失败退出码 1。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API="http://127.0.0.1:8432"
WEB="http://127.0.0.1:5173"
WITH_AI=0
[ "${1:-}" = "--with-ai" ] && WITH_AI=1

PASS=0
FAIL=0
SKIP=0

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red()   { printf "\033[31m%s\033[0m\n" "$1"; }
gray()  { printf "\033[90m%s\033[0m\n" "$1"; }
bold()  { printf "\n\033[1m%s\033[0m\n" "$1"; }

pass() { green "  ✅ $1"; PASS=$((PASS + 1)); }
fail() { red   "  ❌ $1"; FAIL=$((FAIL + 1)); }
skip() { gray  "  ⏭  $1"; SKIP=$((SKIP + 1)); }

expect_eq() { # expect_eq <名称> <实际> <期望>
  if [ "$2" = "$3" ]; then pass "$1 = $2"; else fail "$1 = ${2:-<空>}（期望 $3）"; fi
}

expect_ge() { # expect_ge <名称> <实际> <下限>
  if [ -n "$2" ] && [ "$2" -ge "$3" ] 2>/dev/null; then pass "$1 = $2"; else fail "$1 = ${2:-<空>}（期望 ≥ $3）"; fi
}

http_code() { curl -s -o /dev/null -m 10 -w '%{http_code}' "$@" 2>/dev/null; }

json_token() { python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; print((d.get("data") or {}).get("token") or "")' 2>/dev/null; }
json_perm_count() { python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; print(len((d.get("data") or {}).get("permissions") or []))' 2>/dev/null; }
json_records() { python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; x=(d.get("data") or {}); print(len(x.get("records") or x.get("list") or []))' 2>/dev/null; }
json_first_task() { python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; rows=((d.get("data") or {}).get("records") or []); print(rows[0].get("taskId") if rows else "")' 2>/dev/null; }

# ---------------------------------------------------------------- 读取配置
if [ -f "$ROOT/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  . "$ROOT/.env"
  set +a
else
  red "未找到 $ROOT/.env，数据库检查将跳过"
fi

MYSQL_USERNAME="${MYSQL_USERNAME:-root}"
MYSQL_PASSWORD="${MYSQL_PASSWORD:-}"

mysql_q() { # 查 enterprise_admin 库
  MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -P3306 -u"$MYSQL_USERNAME" -N -e "$1" enterprise_admin 2>/dev/null
}
mysql_s() { # 查系统库
  MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -P3306 -u"$MYSQL_USERNAME" -N -e "$1" 2>/dev/null
}

login_json() {
  curl -s -m 10 -X POST "$API/api/user/login" \
    -H 'Content-Type: application/json' \
    -d "{\"username\":\"$1\",\"password\":\"123456\"}"
}

# ---------------------------------------------------------------- 1. 基础服务
bold "1. 基础服务与端口"
for pair in 3306:MySQL 6379:Redis 5672:RabbitMQ 27017:MongoDB 9000:MinIO; do
  port="${pair%%:*}"
  name="${pair#*:}"
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    pass "$name ($port) 监听中"
  else
    fail "$name ($port) 未监听"
  fi
done

# ---------------------------------------------------------------- 2. 后端
bold "2. 后端接口与 Swagger"
expect_eq "GET /v3/api-docs" "$(http_code "$API/v3/api-docs")" "200"
paths=$(curl -s -m 10 "$API/v3/api-docs" | python3 -c 'import sys,json; print(len(json.load(sys.stdin).get("paths", {})))' 2>/dev/null)
expect_eq "OpenAPI paths" "${paths:-0}" "60"

# ---------------------------------------------------------------- 3. 数据库
bold "3. 数据库数据"
if [ -z "$MYSQL_PASSWORD" ]; then
  skip "未配置 MYSQL_PASSWORD，跳过数据库检查"
else
  expect_eq "表数量" "$(mysql_s "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='enterprise_admin'")" "18"
  expect_eq "用户数" "$(mysql_q "SELECT COUNT(*) FROM sys_user")" "7"
  expect_eq "角色数" "$(mysql_q "SELECT COUNT(*) FROM sys_role")" "6"
  expect_eq "权限数" "$(mysql_q "SELECT COUNT(*) FROM sys_permission")" "16"
  expect_eq "部门数" "$(mysql_q "SELECT COUNT(*) FROM department")" "4"
  expect_eq "公告数" "$(mysql_q "SELECT COUNT(*) FROM announcement")" "5"
  expect_eq "考勤数" "$(mysql_q "SELECT COUNT(*) FROM attendance")" "24"
  expect_eq "工资数" "$(mysql_q "SELECT COUNT(*) FROM salary")" "8"
  expect_eq "请假数" "$(mysql_q "SELECT COUNT(*) FROM leave_request")" "4"
  expect_eq "报销数" "$(mysql_q "SELECT COUNT(*) FROM reimbursement")" "4"
  expect_eq "审批实例数" "$(mysql_q "SELECT COUNT(*) FROM approval_instance")" "8"
  expect_eq "工作日志数" "$(mysql_q "SELECT COUNT(*) FROM work_log")" "8"
  expect_eq "任务数" "$(mysql_q "SELECT COUNT(*) FROM task")" "7"
  expect_ge "审计事件数" "$(mysql_q "SELECT COUNT(*) FROM sys_audit_event")" "4"
fi

# ---------------------------------------------------------------- 4. 登录与 RBAC
bold "4. 登录与权限（RBAC）"
ADMIN_JSON="$(login_json wangfang)"
EMP_JSON="$(login_json zhangwei)"
LEAD_JSON="$(login_json liming)"
ADMIN_TOKEN="$(printf '%s' "$ADMIN_JSON" | json_token)"
EMP_TOKEN="$(printf '%s' "$EMP_JSON" | json_token)"
LEAD_TOKEN="$(printf '%s' "$LEAD_JSON" | json_token)"

[ -n "$ADMIN_TOKEN" ] && pass "wangfang 登录成功" || fail "wangfang 登录失败"
[ -n "$EMP_TOKEN" ] && pass "zhangwei 登录成功" || fail "zhangwei 登录失败"
[ -n "$LEAD_TOKEN" ] && pass "liming 登录成功" || fail "liming 登录失败"

expect_eq "wangfang 权限数" "$(printf '%s' "$ADMIN_JSON" | json_perm_count)" "16"
expect_eq "zhangwei 权限数" "$(printf '%s' "$EMP_JSON" | json_perm_count)" "6"
expect_eq "liming 权限数" "$(printf '%s' "$LEAD_JSON" | json_perm_count)" "7"

if [ -n "$ADMIN_TOKEN" ] && [ -n "$EMP_TOKEN" ]; then
  expect_eq "管理员 /api/user/list" "$(http_code -H "Authorization: Bearer $ADMIN_TOKEN" "$API/api/user/list?pageNum=1&pageSize=5")" "200"
  expect_eq "员工 /api/user/list（越权）" "$(http_code -H "Authorization: Bearer $EMP_TOKEN" "$API/api/user/list?pageNum=1&pageSize=5")" "403"
fi

# 登出黑名单：先确认可用，再登出，确认 401
if [ -n "$EMP_TOKEN" ]; then
  before=$(http_code -H "Authorization: Bearer $EMP_TOKEN" "$API/api/user/info")
  curl -s -o /dev/null -m 10 -X POST -H "Authorization: Bearer $EMP_TOKEN" "$API/api/user/logout"
  after=$(http_code -H "Authorization: Bearer $EMP_TOKEN" "$API/api/user/info")
  if [ "$before" = "200" ] && [ "$after" = "401" ]; then
    pass "登出后旧 token 失效（200 → 401）"
  else
    fail "登出黑名单异常（$before → ${after}）"
  fi
fi

# ---------------------------------------------------------------- 5. 审批待办
bold "5. 审批中心待办"
if [ -n "$LEAD_TOKEN" ]; then
  TASKS_JSON="$(curl -s -m 10 -H "Authorization: Bearer $LEAD_TOKEN" "$API/api/approval/tasks?pageNum=1&pageSize=10")"
  expect_ge "liming 待办数" "$(printf '%s' "$TASKS_JSON" | json_records)" "1"
  TASK_ID="$(printf '%s' "$TASKS_JSON" | json_first_task)"
else
  skip "缺少 liming token，跳过待办检查"
  TASK_ID=""
fi

# ---------------------------------------------------------------- 6. 文件存储
bold "6. 文件存储（OSS / MinIO）"
expect_eq "MinIO 健康检查" "$(http_code "http://127.0.0.1:9000/minio/health/live")" "200"

if [ -n "$MYSQL_PASSWORD" ]; then
  ATTACH="$(mysql_q "SELECT attachments FROM reimbursement WHERE id=3")"
  OSS_URL="$(printf '%s' "$ATTACH" | python3 -c 'import sys,json
raw = sys.stdin.read().strip()
try:
    data = json.loads(raw)
except Exception:
    data = []
print(data[0] if isinstance(data, list) and data else "")' 2>/dev/null)"
  if [ -n "$OSS_URL" ]; then
    expect_eq "OSS 凭证代理" "$(http_code "$OSS_URL")" "200"
  else
    skip "报销 id=3 无凭证对象，跳过 OSS 代理检查"
  fi
fi

# ---------------------------------------------------------------- 7. Redis / MongoDB
bold "7. Redis 与 MongoDB"
expect_eq "redis-cli ping" "$(redis-cli ping 2>/dev/null)" "PONG"
mongo_count=$(mongosh --quiet --eval 'db.getSiblingDB("enterprise_logs").api_access_logs.countDocuments()' 2>/dev/null | tail -1 | tr -dc '0-9')
expect_ge "Mongo 访问日志条数" "${mongo_count:-0}" "1"

# ---------------------------------------------------------------- 8. 前端
bold "8. 前端"
WEB_CODE="$(http_code "$WEB")"
if [ "$WEB_CODE" != "200" ]; then
  sleep 1
  WEB_CODE="$(http_code "$WEB")"
fi
# Vite 可能只监听 IPv6 回环，localhost 解析失败时回退 [::1]
if [ "$WEB_CODE" != "200" ]; then
  WEB_CODE="$(http_code "http://[::1]:5173")"
fi
expect_eq "GET 前端 5173" "$WEB_CODE" "200"

# ---------------------------------------------------------------- 9. AI（可选）
bold "9. AI 能力（可选）"
if [ "$WITH_AI" = "1" ] && [ -n "${LEAD_TOKEN:-}" ] && [ -n "${TASK_ID:-}" ]; then
  ai_ok=0
  last_fallback=""
  for attempt in 1 2 3; do
    AI_JSON="$(curl -s -m 30 -X POST "$API/api/ai/approval-advice" \
      -H "Authorization: Bearer $LEAD_TOKEN" \
      -H 'Content-Type: application/json' \
      -d "{\"taskId\":$TASK_ID}")"
    AI_FALLBACK="$(printf '%s' "$AI_JSON" | python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; print((d.get("data") or {}).get("fallback"))' 2>/dev/null)"
    AI_MODEL="$(printf '%s' "$AI_JSON" | python3 -c 'import sys,json; d=json.load(sys.stdin) or {}; print((d.get("data") or {}).get("model") or "")' 2>/dev/null)"
    last_fallback="$AI_FALLBACK"
    if [ "$AI_FALLBACK" = "False" ] || [ "$AI_FALLBACK" = "false" ]; then
      ai_ok=1
      break
    fi
    sleep 1
  done
  if [ "$ai_ok" = "1" ]; then
    pass "审批 AI 研判成功（model=${AI_MODEL}，第 ${attempt} 次）"
  else
    fail "审批 AI 研判连续 3 次降级（fallback=${last_fallback}），检查 DEEPSEEK_API_KEY / 网络"
  fi
else
  skip "未启用 AI 检查（加 --with-ai 可开启）"
fi

# ---------------------------------------------------------------- 汇总
bold "自检汇总"
printf "  通过 %s / 失败 %s / 跳过 %s\n" "$PASS" "$FAIL" "$SKIP"
if [ "$FAIL" -eq 0 ]; then
  green "  🎉 全部通过"
  exit 0
else
  red "  ⚠️  存在失败项，请按 docs/11-验证流程.md 的排错表处理"
  exit 1
fi
