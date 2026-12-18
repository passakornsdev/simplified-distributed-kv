#!/usr/bin/env bash
set -euo pipefail

if [[ $# -gt 1 ]]; then
  printf 'Usage: %s [EC2-public-ip-or-hostname]\n' "$0" >&2
  exit 2
fi

script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

if [[ $# -eq 1 ]]; then
  target="$1"
else
  if ! command -v terraform >/dev/null 2>&1; then
    printf 'Error: terraform is required when no target is provided.\n' >&2
    exit 1
  fi

  target="$(terraform -chdir="$script_dir/terraform" output -raw public_ip)"
fi

if [[ -z "$target" ]]; then
  printf 'Error: no EC2 public IP found in Terraform output.\n' >&2
  exit 1
fi

case "$target" in
  http://*|https://*) ;;
  *) target="http://$target" ;;
esac
target="${target%/}"
monolith_target="${target}:81"

test_script="$script_dir/../distributed-store/scripts/test-keys.sh"

log_dir="$(mktemp -d)"
trap 'rm -f -- "$log_dir/distributed.log" "$log_dir/monolith.log"; rmdir -- "$log_dir"' EXIT

"$test_script" "$target" distributed >"$log_dir/distributed.log" 2>&1 &
distributed_pid=$!
"$test_script" "$monolith_target" monolith >"$log_dir/monolith.log" 2>&1 &
monolith_pid=$!

distributed_status=0
monolith_status=0
wait "$distributed_pid" || distributed_status=$?
wait "$monolith_pid" || monolith_status=$?

printf '%s\n' '--- Distributed store ---'
cat "$log_dir/distributed.log"
printf 'Distributed test exit status: %s\n' "$distributed_status"

printf '%s\n' '--- Monolith store ---'
cat "$log_dir/monolith.log"
printf 'Monolith test exit status: %s\n' "$monolith_status"

if [[ "$distributed_status" -ne 0 || "$monolith_status" -ne 0 ]]; then
  exit 1
fi
