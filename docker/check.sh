#!/bin/sh
set -eu
cd /state/credentials
printf 'Authorization: Bearer %s\n' "$(cat token)" |
    curl -fsS --cacert server.pem -H @- https://127.0.0.1:8080/devices -o /dev/null
