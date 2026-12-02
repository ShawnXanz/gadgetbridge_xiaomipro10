#!/usr/bin/env bash
set -euo pipefail

: "${GH_REPO:?Missing GitHub repository}"
: "${ARTIFACT_URL:?Full review report must be uploaded before publication}"
[[ "${BASE_SHA:-}" =~ ^[0-9a-f]{40}$ && "${HEAD_SHA:-}" =~ ^[0-9a-f]{40}$ ]]
[[ "${DIRECT_COUNT:-}" =~ ^[0-9]+$ && "${POSSIBLE_COUNT:-}" =~ ^[0-9]+$ ]]
[[ "${ARTIFACT_URL}" == https://github.com/"${GH_REPO}"/actions/runs/*/artifacts/* ]]

marker="<!-- gadgetbridge-upstream-review:${BASE_SHA}..${HEAD_SHA} -->"

gh label create upstream-review \
    --color 8250df \
    --description "Upstream Gadgetbridge changes awaiting manual review" \
    --force

# Use the REST issue list rather than eventually indexed issue search.
# Include closed issues: closing a review must not reopen the same range on retry.
existing="$(gh api --paginate --method GET "repos/${GH_REPO}/issues" \
    -f state=all -f labels=upstream-review -F per_page=100 \
    --jq '.[] | select(.pull_request == null) | [.body, .html_url] | @tsv')"
while IFS=$'\t' read -r body url; do
    if [[ "${body}" == "${marker}" || "${body}" == "${marker}"'\n'* || "${body}" == "${marker}"'\r\n'* ]]; then
        printf 'Review already published: %s\n' "${url}"
        exit 0
    fi
done <<< "${existing}"

summary="$(mktemp)"
trap 'rm -f -- "${summary}"' EXIT
cat > "${summary}" <<EOF
${marker}

Compared Codeberg Gadgetbridge revisions [\`${BASE_SHA:0:10}\`](https://codeberg.org/Freeyourgadget/Gadgetbridge/commit/${BASE_SHA}) and [\`${HEAD_SHA:0:10}\`](https://codeberg.org/Freeyourgadget/Gadgetbridge/commit/${HEAD_SHA}).

- Directly relevant: ${DIRECT_COUNT}
- Potentially relevant: ${POSSIBLE_COUNT}

[Download the full Markdown report](${ARTIFACT_URL}) (GitHub sign-in required; workflow artifacts expire).

No changes were merged automatically. Review the report before choosing what to integrate.
EOF

gh issue create \
    --title "[Upstream] Gadgetbridge updates: ${DIRECT_COUNT} direct, ${POSSIBLE_COUNT} possible" \
    --body-file "${summary}" \
    --label upstream-review
