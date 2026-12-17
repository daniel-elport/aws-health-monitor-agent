#!/usr/bin/env bash
# Usage: scripts/ask.sh "Are all services healthy?" [hours to look back, default 8]
set -euo pipefail
cd "$(dirname "$0")/.."

question=${1:?Ask something, for example: scripts/ask.sh "Are all services healthy?"}
hours=${2:-8}
answer=$(mktemp)
trap 'rm -f "$answer"' EXIT

aws bedrock-agentcore invoke-agent-runtime \
  --region "$(terraform -chdir=infra output -raw region)" \
  --agent-runtime-arn "$(terraform -chdir=infra output -raw runtime_arn)" \
  --content-type application/json \
  --accept application/json \
  --cli-binary-format raw-in-base64-out \
  --payload "$(jq -n --arg question "$question" --argjson hours "$hours" '{$question, $hours}')" \
  "$answer" > /dev/null

jq -r -f scripts/answer.jq "$answer"
