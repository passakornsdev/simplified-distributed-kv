import http from 'k6/http';
import { check } from 'k6';

const keyCount = 10000;
const requestTimeout = '3s';
const maxRetries = 3;
const baseUrl = (__ENV.BASE_URL || '').replace(/\/+$/, '');

if (!baseUrl) {
  throw new Error('BASE_URL is required.');
}

export const options = {
  vus: 300,
  duration: '10m',
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function () {
  const index = Math.floor(Math.random() * keyCount);
  const key = `failure-test-${index}`;
  const expectedValue = `failure-test-value-${index}`;
  let response;

  for (let attempt = 0; attempt <= maxRetries; attempt += 1) {
    try {
      response = http.get(`${baseUrl}/distributed/kv/${key}`, {
        timeout: requestTimeout,
        tags: { operation: 'get', name: 'GET /distributed/kv/:key' },
      });

      if (response.status !== 0 && response.status < 500) {
        break;
      }
    } catch (e) {
      console.error(e);
    }
  }

  check(response, {
    'GET returns 200': (result) => result.status === 200,
    'GET returns expected key and value': (result) =>
      result.body?.includes(`"key":"${key}"`) &&
      result.body?.includes(`"value":"${expectedValue}"`),
  });
}
