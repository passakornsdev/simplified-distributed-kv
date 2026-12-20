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
  const response = http.get(`${baseUrl}/distributed/kv/${encodeURIComponent(key)}`, {
    tags: { operation: 'get', name: 'GET /distributed/kv/:key' },
  });

  check(response, {
    'GET returns 200': (result) => result.status === 200,
    'GET returns expected key': (result) => result.body?.includes(`"key":"${key}"`),
  });
}
