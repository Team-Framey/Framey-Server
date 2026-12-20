#!/usr/bin/env bash

set -Eeuo pipefail

readonly REPO="${REPO:-Team-Framey/Framey-Server}"
readonly BRANCHES=(dev main)
readonly SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

phase() {
    printf '\n========== %s ==========\n' "$1"
}

info() {
    printf '[INFO] %s\n' "$1"
}

error() {
    printf '[ERROR] %s\n' "$1" >&2
}

validate_environment() {
    phase "Validate Environment"

    if ! command -v gh >/dev/null 2>&1; then
        error "GitHub CLI is required."
        exit 1
    fi

    if [[ ! "$REPO" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ ]]; then
        error "Invalid repository: $REPO"
        exit 1
    fi

    info "Repository: $REPO"
}

inspect_branch_rules() {
    local branch
    local rules
    local failed=0

    for branch in "${BRANCHES[@]}"; do
        phase "Effective Branch Rules: $branch"
        rules=$(gh api "repos/$REPO/rules/branches/$branch" --paginate --slurp)
        printf '%s\n' "$rules" | jq '.[][] | {type, ruleset_id, parameters}'
        if ! printf '%s\n' "$rules" | python3 "$SCRIPT_DIR/verify-rulesets.py" --branch "$branch"; then
            failed=1
        fi
    done
    return "$failed"
}

inspect_rulesets() {
    phase "Repository Rulesets"

    local ids
    local id

    ids=$(gh api \
        "repos/$REPO/rulesets" \
        --paginate \
        --jq '.[].id')

    if [[ -z "$ids" ]]; then
        info "No rulesets found."
        return
    fi

    while IFS= read -r id; do
        [[ -n "$id" ]] || continue

        if [[ ! "$id" =~ ^[0-9]+$ ]]; then
            error "Invalid ruleset ID: $id"
            return 1
        fi

        phase "Ruleset: $id"

        gh api \
            "repos/$REPO/rulesets/$id" \
            --jq '{
                id,
                name,
                enforcement,
                conditions,
                rules,
                bypass_actors,
                current_user_can_bypass
            }'

    done <<< "$ids"
}

main() {
    validate_environment
    inspect_branch_rules
    inspect_rulesets

    phase "Ruleset Inspection Completed"

    info "Repository ruleset inspection completed."
}

main
