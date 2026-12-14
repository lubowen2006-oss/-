#!/usr/bin/env bash
# JWT 过期 / 篡改演示（用本机密钥自签，验证后端会拒绝）
#
# 用法：bash scripts/jwt-demo.sh
# 读取 .env 的 JWT_SECRET（不会打印密钥），依次请求 /api/user/info：
#   1. 正常登录拿到的 token            → 200
#   2. 已过期 token（exp 在过去）      → 401
#   3. 被篡改 payload 的 token（签名不匹配）→ 401
# 结论：过期与篡改都由后端验签拦截，前端收到 401 会清登录态并跳登录页。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API="${API:-http://127.0.0.1:8432}"

[ -f "$ROOT/.env" ] || { echo "未找到 $ROOT/.env"; exit 1; }
set -a
# shellcheck disable=SC1091
. "$ROOT/.env"
set +a
[ -n "${JWT_SECRET:-}" ] || { echo ".env 缺少 JWT_SECRET"; exit 1; }

API="$API" python3 - <<'PY'
import os, json, time, uuid, hmac, hashlib, base64, urllib.request, urllib.error

api = os.environ['API']
secret = os.environ['JWT_SECRET'].encode()

def b64(raw: bytes) -> str:
    return base64.urlsafe_b64encode(raw).decode().rstrip('=')

def sign(header: dict, payload: dict) -> str:
    h = b64(json.dumps(header, separators=(',', ':')).encode())
    p = b64(json.dumps(payload, separators=(',', ':')).encode())
    sig = hmac.new(secret, f"{h}.{p}".encode(), hashlib.sha512).digest()
    return f"{h}.{p}.{b64(sig)}"

def call(token):
    req = urllib.request.Request(f"{api}/api/user/info")
    req.add_header('Authorization', f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, timeout=10) as r:
            return r.status
    except urllib.error.HTTPError as e:
        return e.code
    except Exception:
        return 'ERR'

def login():
    body = json.dumps({"username": "wangfang", "password": "123456"}).encode()
    req = urllib.request.Request(f"{api}/api/user/login", data=body,
                                 headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=10) as r:
        return json.load(r)['data']['token']

now = int(time.time())
header = {"alg": "HS512", "typ": "JWT"}

good = login()
print(f"1) 正常登录 token        -> /api/user/info {call(good)}   （期望 200）")

expired = sign(header, {"sub": "wangfang", "uid": 1, "jti": str(uuid.uuid4()),
                        "iat": now - 7200, "exp": now - 60})
print(f"2) 已过期 token（exp 在过去） -> /api/user/info {call(expired)}   （期望 401）")

# 拿正常 token 的 payload 改 uid，header/signature 原样保留，模拟篡改
h, p, s = good.split('.')
payload = json.loads(base64.urlsafe_b64decode(p + '=' * (-len(p) % 4)))
payload['uid'] = 999
tampered = f"{h}.{b64(json.dumps(payload, separators=(',', ':')).encode())}.{s}"
print(f"3) 篡改 payload 的 token   -> /api/user/info {call(tampered)}   （期望 401）")

print()
print("说明：后端 JwtAuthenticationFilter 捕获 JwtException => 清空 SecurityContext；")
print("受保护接口无认证 => AuthenticationEntryPoint 返回 401『未登录或token无效』；")
print("前端 axios 响应拦截器收到 401 => 提示『登录已过期，请重新登录』并跳 /login。")
PY
