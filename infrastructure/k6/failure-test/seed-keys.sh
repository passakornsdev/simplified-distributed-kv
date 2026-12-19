#!/usr/bin/env bash
set -euo pipefail

if [[ $# -gt 1 ]]; then
  printf 'Usage: %s [base-url-or-public-ip]\n' "$0" >&2
  exit 2
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

if [[ $# -eq 1 ]]; then
  base_url="$1"
else
  if ! command -v terraform >/dev/null 2>&1; then
    printf 'Error: terraform is required when no target is provided.\n' >&2
    exit 1
  fi

  base_url="$(terraform -chdir="$script_dir/../../terraform" output -raw public_ip)"
fi

if [[ -z "$base_url" ]]; then
  printf 'Error: no EC2 public IP found in Terraform output.\n' >&2
  exit 1
fi

case "$base_url" in
  http://*|https://*) ;;
  *) base_url="http://$base_url" ;;
esac

store_url="${base_url%/}/distributed/kv"
parallelism="${SEED_PARALLELISM:-16}"
if [[ ! "$parallelism" =~ ^[1-9][0-9]*$ ]]; then
  printf 'Error: SEED_PARALLELISM must be a positive integer.\n' >&2
  exit 2
fi

printf 'Seeding 10000 keys into %s with %s concurrent requests.\n' \
  "$store_url" "$parallelism"

seq 0 9999 |
  STORE_URL="$store_url" xargs -P "$parallelism" -I '{}' sh -c '
    index="$1"
    curl --fail --silent --show-error \
      -X PUT \
      -H "Content-Type: text/plain" \
      --data-binary "failure-test-value-${index}" \
      "${STORE_URL}/failure-test-${index}" >/dev/null
  ' _ '{}'

printf 'Seeded keys failure-test-0 through failure-test-9999.\n'
