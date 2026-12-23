#!/bin/sh
set -eu
umask 077
cd /state

if [ ! -d credentials ]; then
    tmp=$(mktemp -d /state/.init.XXXXXX)
    trap 'rm -rf "$tmp"' EXIT
    openssl rand -hex 32 > "$tmp/token"
    openssl rand -hex 32 > "$tmp/password"
    keytool -genkeypair -alias server -keyalg RSA -keysize 3072 -storetype PKCS12 \
        -keystore "$tmp/server.p12" -storepass:file "$tmp/password" -validity 365 \
        -dname CN=localhost -ext SAN=DNS:localhost,IP:127.0.0.1
    keytool -exportcert -rfc -alias server -keystore "$tmp/server.p12" \
        -storepass:file "$tmp/password" -file "$tmp/server.pem"
    mv "$tmp" credentials
    trap - EXIT
fi

if [ ! -e home.db ] && [ -f /import/home.db ]; then
    for suffix in -wal -journal; do
        if [ -e "/import/home.db$suffix" ]; then
            echo "Import requires a standalone SQLite snapshot" >&2
            exit 1
        fi
    done
    [ "$(sqlite3 -readonly /import/home.db 'PRAGMA integrity_check')" = ok ]
    sqlite3 -readonly /import/home.db 'SELECT id FROM scenarios LIMIT 1' > /dev/null
    cp /import/home.db home.db.tmp
    chmod 600 home.db.tmp
    mv home.db.tmp home.db
fi

SMART_HOME_TOKEN=$(cat credentials/token)
SMART_HOME_KEYSTORE_PASSWORD=$(cat credentials/password)
export SMART_HOME_TOKEN SMART_HOME_KEYSTORE_PASSWORD
exec /opt/server/bin/server
