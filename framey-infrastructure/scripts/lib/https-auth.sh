#!/usr/bin/env bash

validate_https_credentials() {
    : "${DEV_HTTP_USER:?DEV_HTTP_USER is required}"
    : "${DEV_HTTP_PASSWORD:?DEV_HTTP_PASSWORD is required}"
    if [[ "$DEV_HTTP_USER" == *:* || "$DEV_HTTP_USER" == *$'\n'* || "$DEV_HTTP_USER" == *$'\r'* ]]; then
        printf '%s\n' 'Invalid Basic Auth username' >&2
        return 1
    fi
}

framey_curl() {
    validate_https_credentials || return
    local authorization
    authorization=$(printf '%s' "$DEV_HTTP_USER:$DEV_HTTP_PASSWORD" | base64 | tr -d '\r\n') || return
    printf 'header = "Authorization: Basic %s"\n' "$authorization" | curl --config - "$@"
}

verify_https_access_control() {
    local base_url=$1
    local endpoint
    local status
    for endpoint in / /api-docs/member /api-docs/collage /api-docs/archive /api/v1/members /api/v1/collages /api/v1/archives; do
        status=$(curl --silent --show-error --max-time 10 --output /dev/null --write-out '%{http_code}' "$base_url$endpoint") || return
        if [[ "$status" != 401 ]]; then
            printf 'Unauthenticated access was not denied: %s (HTTP %s)\n' "$endpoint" "$status" >&2
            return 1
        fi
    done
}
