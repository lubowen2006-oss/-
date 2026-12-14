#!/usr/bin/env bash
# 用 OSS 官方 API 验证报销凭证的「存在 + 私有」
#
# 用法：bash scripts/verify-oss.sh
# 读取项目根目录 .env 里的 OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET（不会打印 Key）。
# 检查：桶 ACL=private、BlockPublicAccess=true、对象存在且大小/类型正确、匿名直连=403、后端代理=200。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API="http://127.0.0.1:8432"
OBJECT="${OSS_OBJECT:-reimbursement/20261210/be3b3fff3e5643e1aa87d9a7afa1e8d9.png}"

[ -f "$ROOT/.env" ] || { echo "未找到 $ROOT/.env"; exit 1; }
set -a
# shellcheck disable=SC1091
. "$ROOT/.env"
set +a

[ -n "${OSS_ACCESS_KEY_ID:-}" ] && [ -n "${OSS_ACCESS_KEY_SECRET:-}" ] || {
  echo "缺少 OSS_ACCESS_KEY_ID / OSS_ACCESS_KEY_SECRET"; exit 1;
}

OSS_OBJECT="$OBJECT" python3 - <<'PY'
import os, hmac, hashlib, base64, email.utils, urllib.request, urllib.error

key=os.environ['OSS_ACCESS_KEY_ID']; sec=os.environ['OSS_ACCESS_KEY_SECRET']
bucket=os.environ.get('OSS_BUCKET','wangyanshi')
endpoint=os.environ.get('OSS_ENDPOINT','https://oss-cn-beijing.aliyuncs.com')
host=endpoint.replace('https://','').replace('http://','')
obj=os.environ.get('OSS_OBJECT')
api=os.environ.get('API','http://127.0.0.1:8432')

def call(verb, resource, sub=''):
    date=email.utils.formatdate(usegmt=True)
    sts=f"{verb}\n\n\n{date}\n/{bucket}/{resource}{sub}"
    sig=base64.b64encode(hmac.new(sec.encode(), sts.encode(), hashlib.sha1).digest()).decode()
    url=f"https://{bucket}.{host}/{resource}{sub}"
    req=urllib.request.Request(url, method=verb)
    req.add_header('Date', date)
    req.add_header('Authorization', f"OSS {key}:{sig}")
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()

fail=0
def check(name, cond, detail=''):
    global fail
    if cond:
        print(f"  ✅ {name}" + (f"：{detail}" if detail else ''))
    else:
        print(f"  ❌ {name}" + (f"：{detail}" if detail else ''))
        fail=1

print("1. 桶权限（官方 API）")
st, _, body = call('GET', '', '?acl')
check("桶 ACL 查询成功", st == 200, f"HTTP {st}")
check("桶是 private", b"<Grant>private</Grant>" in body, "AccessControlList/Grant=private")

st, _, body = call('GET', '', '?bucketInfo')
check("bucketInfo 查询成功", st == 200, f"HTTP {st}")
check("已开启阻止公共访问", b"<BlockPublicAccess>true</BlockPublicAccess>" in body, "BlockPublicAccess=true")

print("2. 对象存在性（官方 API）")
st, hdr, _ = call('HEAD', obj)
size=hdr.get('Content-Length'); ctype=hdr.get('Content-Type'); etag=hdr.get('ETag','').strip('"')
check("对象存在", st == 200, f"HTTP {st}")
if st == 200:
    check("大小正确", size == '649611', f"{size} bytes")
    check("类型正确", ctype == 'image/png', str(ctype))
    print(f"     ETag={etag}")

print("3. 匿名访问（应为 403）")
url=f"https://{bucket}.{host}/{obj}"
try:
    with urllib.request.urlopen(url, timeout=15) as r:
        code=r.status
except urllib.error.HTTPError as e:
    code=e.code
check("直连被拒绝", code == 403, f"HTTP {code}")

print("4. 后端代理（应为 200 image/png 649611 bytes）")
try:
    with urllib.request.urlopen(f"{api}/uploads/oss/{obj}", timeout=20) as r:
        pcode=r.status; ptype=r.headers.get('Content-Type'); plen=len(r.read())
except Exception as e:
    pcode='ERR'; ptype=''; plen=0
check("代理可读", pcode == 200, f"HTTP {pcode}")
check("代理类型/大小正确", ptype == 'image/png' and plen == 649611, f"{ptype} {plen} bytes")

raise SystemExit(1 if fail else 0)
PY
status=$?
if [ "$status" -eq 0 ]; then
  echo "🎉 OSS 验证全部通过"
else
  echo "⚠️  存在失败项，按上面 ❌ 排查"
fi
exit "$status"
