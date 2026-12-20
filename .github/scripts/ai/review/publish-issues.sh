#!/usr/bin/env bash

set -Eeuo pipefail

umask 077

echo "필수 환경변수 확인"

: "${GH_TOKEN:?GH_TOKEN is required}"
: "${REPO:?REPO is required}"
: "${PR_NUMBER:?PR_NUMBER is required}"
: "${ANALYSIS_SHA:?ANALYSIS_SHA is required}"

ISSUES_FILE="${ISSUES_FILE:-.analysis/issues.json}"

SCRIPT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)

LABEL="claude-review"
FIX_LABEL="FIX"
TITLE_PREFIX="[CLAUDE-REVIEW]"

[[ "$PR_NUMBER" =~ ^[1-9][0-9]*$ ]] || {
    echo "Invalid PR_NUMBER" >&2
    exit 1
}

[[ "$ANALYSIS_SHA" =~ ^[0-9a-f]{40}$ ]] || {
    echo "Invalid ANALYSIS_SHA" >&2
    exit 1
}

SHA_SHORT="${ANALYSIS_SHA:0:12}"

echo "게시 대상 Issue 검증"

python3 -I "$SCRIPT_DIR/validate-issues.py" \
    --issues "$ISSUES_FILE" \
    --ref "$ANALYSIS_SHA" \
    --pr "$PR_NUMBER" \
    --check-only

count=$(jq 'length' "$ISSUES_FILE")

if (( count == 0 )); then
    echo "게시할 이슈가 없습니다."
    exit 0
fi

TEMP_DIR=$(mktemp -d)

trap 'rm -rf -- "$TEMP_DIR"' EXIT

LABELS_FILE="$TEMP_DIR/labels.json"
EXISTING_FILE="$TEMP_DIR/existing.json"
COMMENTS_FILE="$TEMP_DIR/comments.json"
REQUEST_FILE="$TEMP_DIR/request.json"

echo "게시 대상 이슈: ${count}개"
echo "GitHub 라벨 확인"

gh api \
    "repos/$REPO/labels?per_page=100" \
    --paginate --slurp \
    | jq '[.[][] | .name]' \
    > "$LABELS_FILE"

if ! jq -e --arg name "$FIX_LABEL" \
    'index($name) != null' "$LABELS_FILE" > /dev/null; then

    echo "Required label '$FIX_LABEL' does not exist" >&2
    exit 1
fi

if ! jq -e --arg name "$LABEL" \
    'index($name) != null' "$LABELS_FILE" > /dev/null; then

    gh label create "$LABEL" \
        --repo "$REPO" \
        --description "Claude 기반 PR 머지 후 아키텍처 검토" \
        --color "7B61FF"

    echo "라벨 생성: $LABEL"
fi

echo "기존 Claude 리뷰 이슈 조회"

gh api \
    "repos/$REPO/issues?state=all&labels=$LABEL&per_page=100" \
    --paginate --slurp \
    | jq '[
        .[][] |
        select(has("pull_request") | not) |
        {
            number,
            state,
            body
        }
    ]' > "$EXISTING_FILE"

echo "이슈 게시 시작"

for ((i=0; i<count; i++)); do
    title=$(jq -r \
        --argjson i "$i" \
        --arg prefix "$TITLE_PREFIX" \
        '$prefix + " " + .[$i].title' \
        "$ISSUES_FILE")

    severity=$(jq -r \
        --argjson i "$i" \
        '.[$i].severity' \
        "$ISSUES_FILE")

    category=$(jq -r \
        --argjson i "$i" \
        '.[$i].category' \
        "$ISSUES_FILE")

    dedup_key=$(jq -r \
        --argjson i "$i" \
        '.[$i].dedup_key' \
        "$ISSUES_FILE")

    body=$(jq -r \
        --argjson i "$i" '
        .[$i] |
        .body +
        (
            if ((.evidence // []) | length) > 0 then
                "\n\n**근거 위치**\n" +
                (
                    [
                        .evidence[] |
                        "- `\(.path):\(.line)`"
                    ] | join("\n")
                )
            else
                ""
            end
        )
        ' "$ISSUES_FILE")

    marker="<!-- claude-dedup: ${dedup_key} -->"
    occurrence="<!-- claude-occurrence: PR-${PR_NUMBER}@${SHA_SHORT}:${dedup_key} -->"

    echo "----------------------------------------"
    echo "이슈 처리: $((i + 1))/$count"
    echo "제목: $title"
    echo "심각도: $severity"
    echo "분류: $category"
    echo "중복 방지 키: $dedup_key"
    echo "----------------------------------------"

    existing=$(jq -c \
        --arg marker "$marker" '
        [
            .[] |
            select(
                ((.body // "") | split("\n") | map(rtrimstr("\r"))) |
                index($marker) != null
            )
        ]
        ' "$EXISTING_FILE")

    existing_count=$(jq 'length' <<< "$existing")

    if (( existing_count > 1 )); then
        echo "동일 dedup_key를 가진 기존 Issue가 여러 개 존재합니다." >&2
        exit 1
    fi

    if (( existing_count == 1 )); then
        number=$(jq -r '.[0].number' <<< "$existing")
        state=$(jq -r '.[0].state' <<< "$existing")

        echo "기존 이슈 발견: #${number}"

        if jq -e \
            --arg occurrence "$occurrence" '
            .[0].body // "" |
            split("\n") |
            map(rtrimstr("\r")) |
            index($occurrence) != null
            ' <<< "$existing" > /dev/null; then

            echo "동일한 발견 내역이 이미 등록되어 있습니다."
            continue
        fi

        gh api \
            "repos/$REPO/issues/$number/comments?per_page=100" \
            --paginate --slurp \
            > "$COMMENTS_FILE"

        if jq -e \
            --arg occurrence "$occurrence" '
            any(.[][];
                (
                    (.body // "") |
                    split("\n") |
                    map(rtrimstr("\r")) |
                    index($occurrence)
                ) != null
            )
            ' "$COMMENTS_FILE" > /dev/null; then

            echo "동일한 재발견 댓글이 이미 등록되어 있습니다."
            continue
        fi

        if [[ "$state" == "closed" ]]; then
            case "$severity" in
                critical|major)
                    gh issue reopen "$number" --repo "$REPO"

                    echo "기존 이슈 재오픈: #${number}"
                    ;;
                minor)
                    echo "minor 이슈의 종료 상태를 유지합니다."
                    ;;
            esac
        fi

        jq -n \
            --arg occurrence "$occurrence" \
            --arg pr "$PR_NUMBER" \
            --arg sha "$SHA_SHORT" \
            --arg severity "$severity" \
            --arg body "$body" '
            {
                body: (
                    $occurrence +
                    "\n\nPR #" + $pr +
                    " (`" + $sha + "`)에서 동일한 문제가 다시 확인되었습니다." +
                    "\n\n심각도: " + $severity +
                    "\n\n" + $body
                )
            }
            ' > "$REQUEST_FILE"

        gh api \
            --method POST \
            "repos/$REPO/issues/$number/comments" \
            --input "$REQUEST_FILE" \
            --silent

        echo "✅ 재발견 내역 등록 완료: #${number}"
        continue
    fi

    echo "신규 이슈 생성"

    jq -n \
        --arg title "$title" \
        --arg marker "$marker" \
        --arg occurrence "$occurrence" \
        --arg body "$body" \
        --arg pr "$PR_NUMBER" \
        --arg sha "$SHA_SHORT" \
        --arg severity "$severity" \
        --arg category "$category" \
        --arg fix_label "$FIX_LABEL" \
        --arg review_label "$LABEL" '
        {
            title: $title,
            labels: [$fix_label, $review_label],
            body: (
                $marker + "\n" +
                $occurrence + "\n\n" +
                $body +
                "\n\n---" +
                "\n발견 PR: #" + $pr +
                "\n분석 SHA: `" + $sha + "`" +
                "\n심각도: " + $severity +
                "\n분류: " + $category
            )
        }
        ' > "$REQUEST_FILE"

    new_number=$(gh api \
        --method POST \
        "repos/$REPO/issues" \
        --input "$REQUEST_FILE" \
        --jq '.number')

    [[ "$new_number" =~ ^[1-9][0-9]*$ ]] || {
        echo "🔴 Issue creation failed" >&2
        exit 1
    }

    echo "✅ 신규 이슈 생성 완료: #${new_number}"
    jq \
        --argjson number "$new_number" \
        --arg marker "$marker" \
        --arg occurrence "$occurrence" '
        . + [
            {
                number: $number,
                state: "open",
                body: ($marker + "\n" + $occurrence)
            }
        ]
        ' "$EXISTING_FILE" \
        > "$TEMP_DIR/existing-next.json"

    mv "$TEMP_DIR/existing-next.json" "$EXISTING_FILE"
done

echo "이슈 게시 완료"
