#!/usr/bin/env bash

set -euo pipefail

base_url="${1:-http://localhost:8080}"
base_url="${base_url%/}"

echo "$base_url"

for index in {1..2000}; do
	key="test-key-${index}"
	value="test-value-${index}"
	curl --fail --silent --show-error \
		-X PUT \
		-H "Content-Type: text/plain" \
		-d "${value}" \
		"${base_url}/kv/${key}" >/dev/null
done

for index in {1..2000}; do
	key="test-key-${index}"
	value="test-value-${index}"
	response=$(curl --fail --silent --show-error "${base_url}/kv/${key}")
	if [[ "${response}" != *"\"key\":\"${key}\""* || "${response}" != *"\"value\":\"${value}\""* ]]; then
		printf 'Unexpected response for %s: %s\n' "${key}" "${response}" >&2
		exit 1
	fi
	printf '%s=%s\n' "${key}" "${value}"
done
