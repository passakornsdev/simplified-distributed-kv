#!/usr/bin/env bash
set -euo pipefail

if [[ $# -gt 1 ]]; then
  printf 'Usage: %s [base-url-or-public-ip]\n' "$0" >&2
  exit 2
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

if ! command -v k6 >/dev/null 2>&1; then
  printf 'Error: k6 is required to run this benchmark.\n' >&2
  exit 1
fi

if [[ $# -eq 1 ]]; then
  base_url="$1"
else
  if ! command -v terraform >/dev/null 2>&1; then
    printf 'Error: terraform is required when no target is provided.\n' >&2
    exit 1
  fi

  base_url="$(terraform -chdir="$script_dir/../terraform" output -raw public_ip)"
fi

if [[ -z "$base_url" ]]; then
  printf 'Error: no EC2 public IP found in Terraform output.\n' >&2
  exit 1
fi

case "$base_url" in
  http://*|https://*) ;;
  *) base_url="http://$base_url" ;;
esac

status=0
for store in monolith distributed; do
  store_base_url="$base_url"
  if [[ "$store" == "monolith" ]]; then
    store_base_url="${base_url%/}:81"
  fi

  printf '\n=== k6 benchmark: %s store at %s ===\n' "$store" "$store_base_url"
  if ! STORE="$store" BASE_URL="$store_base_url" k6 run "$script_dir/stores.js"; then
    status=1
  fi
done

exit "$status"
