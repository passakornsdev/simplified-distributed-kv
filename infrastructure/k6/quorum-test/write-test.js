import http from 'k6/http';
import { check } from 'k6';

const baseUrl = (__ENV.BASE_URL || '').replace(/\/+$/, '');

if (!baseUrl) {
  throw new Error('BASE_URL is required.');
}

export const options = {
  vus: 1000,
  duration: '5m',
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function () {
  const key = `quorum-test-${__VU}`;
  const value = `quorum-test-value-${Math.floor(Math.random() * 1_000_000)}`;
  const response = http.put(
    `${baseUrl}/distributed/kv/${encodeURIComponent(key)}`,
    value,
    {
      headers: { 'Content-Type': 'text/plain' },
      tags: { operation: 'put', name: 'PUT /distributed/kv/:key' },
    },
  );

  check(response, {
    'PUT returns 200': (result) => result.status === 200,
  });
}
