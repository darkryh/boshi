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

# Website releases: accept rendered files, refuse everything else and keep the old page.
mkdir -p /srv/boshi-demo /tmp/site && cd /tmp/site
for name in favicon.svg site.css site.js privacy.html index.html; do echo "new $name" >"$name"; done
publish() { tar -cf ../site.tar ./* --transform 's|^\./||'; bash /input/site-release.sh "$(sha256sum ../site.tar | cut -d' ' -f1)" <../site.tar; }
echo old >/srv/boshi-demo/index.html
if bash /input/site-release.sh "$digest" <index.html; then exit 1; fi
echo 'content="local"' >index.html
if publish; then exit 1; fi
rm index.html; ln -s /etc/passwd index.html
if publish; then exit 1; fi
rm index.html
if publish; then exit 1; fi
[[ $(cat /srv/boshi-demo/index.html) == old ]]
echo 'new index.html' >index.html
echo extra >extra.html
publish
[[ $(cat /srv/boshi-demo/index.html) == 'new index.html' && ! -e /srv/boshi-demo/extra.html ]]
[[ $(stat -c%a /srv/boshi-demo/index.html) == 644 ]]
echo app >/etc/boshi/role
if publish; then exit 1; fi

# The deployment key may only reach the two release commands.
mkdir -p /usr/bin && printf '#!/bin/bash\nprintf "%%s\\n" "$*"\n' >/usr/bin/sudo && chmod +x /usr/bin/sudo
run() { SSH_ORIGINAL_COMMAND="$1" bash /input/ssh-release.sh; }
[[ $(run "sudo -n /usr/local/sbin/boshi-site-release $digest") == "-n /usr/local/sbin/boshi-site-release $digest" ]]
run "sudo -n /usr/local/sbin/boshi-native-release demo $one $digest" >/dev/null
for bad in "" id "sudo -n /usr/local/sbin/boshi-site-release x" "sudo -n /usr/local/sbin/boshi-site-release $digest; id"; do
  if run "$bad"; then exit 1; fi
done

# On a shared host the demo role is separate and its key cannot reach the application.
mkdir /etc/boshi-demo && echo demo >/etc/boshi-demo/role
publish
run_demo() { SSH_ORIGINAL_COMMAND="$1" bash /input/ssh-demo.sh; }
[[ $(run_demo "sudo -n /usr/local/sbin/boshi-site-release $digest") == "-n /usr/local/sbin/boshi-site-release $digest" ]]
[[ $(run_demo "sudo -n /usr/local/sbin/boshi-native-release demo $one rollback") == "-n /usr/local/sbin/boshi-demo-release demo $one rollback" ]]
for bad in "" id "sudo -n /usr/local/sbin/boshi-native-release app $one $digest" "sudo -n /usr/local/sbin/boshi-site-release $digest; id"; do
  if run_demo "$bad"; then exit 1; fi
done
echo SITE_RELEASE_OK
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
