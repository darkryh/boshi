#!/usr/bin/env bash
set -euo pipefail
# The real helper uses absolute host paths. Exercise it only inside disposable Linux containers.
docker run --rm -i --network none --entrypoint bash -v "$PWD/ops/native:/input:ro" postgres:16 -se <<'LINUX'
set -euo pipefail
mkdir -p /opt/boshi-demo/releases /etc/boshi /mock
export PATH="/mock:$PATH"
echo demo >/etc/boshi/role
cat > /mock/systemctl <<'CMD'
#!/bin/bash
[[ $* != *boshi.service* ]]
CMD
cat >/mock/curl <<'CMD'
#!/bin/bash
while [[ "$1" != -D ]]; do shift; done
source /opt/boshi-demo/current/release.env
printf 'X-Boshi-Revision: %s\r\n' "$BOSHI_RELEASE_SHA" >"$2"
[[ "$BOSHI_RELEASE_SHA" != "$BAD" ]] && echo READY
CMD
printf '#!/bin/bash\nexit 0\n' >/mock/sleep
printf '#!/bin/bash\n[[ ! -e /backup-failure ]]\n' >/usr/local/sbin/boshi-native-backup
chmod +x /mock/* /usr/local/sbin/boshi-native-backup
one=$(printf '1%.0s' {1..40})
two=$(printf '2%.0s' {1..40})
export BAD
BAD=$(printf '3%.0s' {1..40})
digest=$(printf payload | sha256sum | cut -d' ' -f1)
release() { printf payload | bash /input/release.sh demo "$1" "$digest"; }
if bash /input/release.sh app "$one" "$digest"; then exit 1; fi
if bash /input/release.sh demo "$one" "$digest" </dev/null; then exit 1; fi
touch /backup-failure
if release "$one"; then exit 1; fi
[[ ! -e /opt/boshi-demo/current && ! -e /opt/boshi-demo/releases/$one ]]
rm /backup-failure
release "$one"
if release "$BAD"; then exit 1; fi
[[ $(readlink /opt/boshi-demo/current) == "releases/$one" ]]
release "$two"
bash /input/release.sh demo "$one" rollback
[[ $(readlink /opt/boshi-demo/current) == "releases/$one" ]]
echo NATIVE_RELEASE_OK
LINUX
stage=$(mktemp -d)
trap 'rm -rf -- "$stage"' EXIT
python3 ops/native/render-site.py demo.example.org mock-public-key abuse@example.org "$stage"
openssl req -new -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=demo.example.org \
    -keyout "$stage/privkey.pem" -out "$stage/fullchain.pem" 2>/dev/null
docker run --rm --network none --entrypoint nginx \
    -v "$stage:/etc/letsencrypt/live/demo.example.org:ro" \
    -v "$stage/demo.conf:/etc/nginx/conf.d/default.conf:ro" nginx:stable-alpine -t

# A loopback-only echo service simulates the demo origin in this isolated container.
cat > "$stage/upstream.conf" <<'NGINX'
server {
    listen 127.0.0.1:8091;
    location / { return 200 "$http_x_real_ip|$http_x_forwarded_for|$http_authorization|$http_cookie"; }
}
NGINX
docker run --rm -i --network none --entrypoint sh \
    -v "$stage:/etc/letsencrypt/live/demo.example.org:ro" \
    -v "$stage/demo.conf:/etc/nginx/conf.d/default.conf:ro" \
    -v "$stage/upstream.conf:/etc/nginx/conf.d/upstream.conf:ro" \
    -v "$stage/site:/srv/boshi-demo:ro" nginx:stable-alpine -se <<'LINUX'
set -eu
nginx
url=https://demo.example.org
fetch() { curl -skS --noproxy '*' --resolve demo.example.org:443:127.0.0.1 "$@"; }
fetch "$url/" | grep -q 'mock-public-key'
for path in ready ready/production health projects emails; do
    test "$(fetch -o /dev/null -w '%{http_code}' "$url/$path")" = 404
done
test "$(fetch -o /dev/null -w '%{http_code}' "$url/v1/demo/send")" = 403
result=$(fetch -X POST -H 'X-Real-IP: 192.0.2.4' -H 'X-Forwarded-For: 192.0.2.9' \
    -H 'Authorization: Bearer test' -H 'Cookie: session=test' "$url/v1/demo/send")
test "$result" = '127.0.0.1|||'
echo EDGE_ISOLATION_OK
LINUX
