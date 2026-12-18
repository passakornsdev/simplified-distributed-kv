#!/usr/bin/env bash

set -euo pipefail

base_url="${1:-http://localhost:8080}"
store_path="${2:-distributed}"

case "$store_path" in
  distributed|monolith) ;;
  *)
    printf 'Usage: %s [base-url] [distributed|monolith]\n' "$0" >&2
    exit 2
    ;;
esac

base_url="${base_url%/}/${store_path}"

echo "$base_url"

keys=()
values=()

for index in {1..1000}; do
	random_number=$RANDOM
	key="test-key-${random_number}-${index}"
	value="test-value-${random_number}-${index}"
	keys[index]="${key}"
	values[index]="${value}"
	curl --fail --silent --show-error \
		-X PUT \
		-H "Content-Type: text/plain" \
		-d "${value}" \
		"${base_url}/kv/${key}" >/dev/null
done

for index in {1..1000}; do
	key="${keys[index]}"
	value="${values[index]}"
	response=$(curl --fail --silent --show-error "${base_url}/kv/${key}")
	if [[ "${response}" != *"\"key\":\"${key}\""* || "${response}" != *"\"value\":\"${value}\""* ]]; then
		printf 'Unexpected response for %s: %s\n' "${key}" "${response}" >&2
		exit 1
	fi
	printf '%s=%s\n' "${key}" "${value}"
done
