#!/bin/sh
set -eu
mkdir -p /tmp/bookworm-ssh
cp /run/bookworm/identity /tmp/bookworm-ssh/identity
chmod 600 /tmp/bookworm-ssh/identity
set -- ssh -N -o BatchMode=yes -o ExitOnForwardFailure=yes \
  -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/run/bookworm/known_hosts \
  -o "HostKeyAlias=$BOOKWORM_SSH_ALIAS" -o ConnectTimeout=10 \
  -o ServerAliveInterval=20 -o ServerAliveCountMax=3 -i /tmp/bookworm-ssh/identity
for mapping in 13307:3307 16379:6379 27018:27017 15673:5672 25672:15672 18848:8848 19848:9848 18091:8091 17091:7091 19000:29100 19001:29101; do
  local_port=${mapping%:*}
  remote_port=${mapping#*:}
  bind_address=127.0.0.1
  if [ "$local_port" = 19000 ]; then bind_address=0.0.0.0; fi
  set -- "$@" -L "$bind_address:$local_port:127.0.0.1:$remote_port"
done
exec "$@" "bookworm-deploy@$BOOKWORM_SSH_HOST"
