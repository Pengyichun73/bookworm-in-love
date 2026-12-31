#!/bin/sh
set -eu
mkdir -p /tmp/bookworm-ssh
cp /run/bookworm/identity /tmp/bookworm-ssh/identity
chmod 600 /tmp/bookworm-ssh/identity
child=""
stop() { [ -n "$child" ] && kill "$child" 2>/dev/null || true; exit 0; }
trap stop TERM INT
failures=0
while :; do
  # 仅在认证和转发建立后标记成功，避免长连接断开时累计之前的失败。
  : > /tmp/bookworm-ssh/connected
  ssh -N -o BatchMode=yes -o ExitOnForwardFailure=yes \
    -o PermitLocalCommand=yes -o 'LocalCommand=echo ok > /tmp/bookworm-ssh/connected' \
    -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/run/bookworm/known_hosts \
    -o "HostKeyAlias=$BOOKWORM_SSH_ALIAS" -o ConnectTimeout=10 \
    -o TCPKeepAlive=yes -o ServerAliveInterval=20 -o ServerAliveCountMax=3 \
    -i /tmp/bookworm-ssh/identity \
    -L 127.0.0.1:13307:127.0.0.1:3307 \
    -L 127.0.0.1:16379:127.0.0.1:6379 \
    -L 127.0.0.1:27018:127.0.0.1:27017 \
    -L 127.0.0.1:15673:127.0.0.1:5672 \
    -L 127.0.0.1:25672:127.0.0.1:15672 \
    -L 127.0.0.1:18848:127.0.0.1:8848 \
    -L 127.0.0.1:19848:127.0.0.1:9848 \
    -L 127.0.0.1:18091:127.0.0.1:8091 \
    -L 127.0.0.1:17091:127.0.0.1:7091 \
    -L 0.0.0.0:19000:127.0.0.1:29100 \
    -L 127.0.0.1:19001:127.0.0.1:29101 \
    "bookworm-deploy@$BOOKWORM_SSH_HOST" &
  child=$!
  set +e
  wait "$child"
  status=$?
  set -e
  child=""
  if [ -s /tmp/bookworm-ssh/connected ] || [ "$status" -eq 0 ]; then
    failures=0
  else
    failures=$((failures + 1))
  fi
  printf '%s attempt=%s exit=%s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$failures" "$status"
  [ "$failures" -ge 5 ] && exit "$status"
  sleep $((failures < 3 ? 5 : 20))
done
