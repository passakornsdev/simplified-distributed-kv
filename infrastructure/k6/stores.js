import http from 'k6/http';
import { check } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

const store = __ENV.STORE || 'distributed';
const baseUrl = (__ENV.BASE_URL || '').replace(/\/+$/, '');
const supportedStores = ['distributed', 'monolith'];

if (!supportedStores.includes(store)) {
  throw new Error(`Unsupported STORE "${store}"; use distributed or monolith.`);
}

if (!baseUrl) {
  throw new Error('BASE_URL is required.');
}

const putLatency = new Trend('put_latency');
const getLatency = new Trend('get_latency');
const putRequests = new Counter('put_requests');
const getRequests = new Counter('get_requests');
const putSuccessRate = new Rate('put_success_rate');
const getSuccessRate = new Rate('get_success_rate');
const requestSuccessRate = new Rate('request_success_rate');

export const options = {
  stages: [
    { duration: '1m', target: 10 },
    { duration: '1m', target: 25 },
    { duration: '1m', target: 50 },
    { duration: '1m', target: 75 },
    { duration: '1m', target: 100 },
  ],
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function () {
  const randomNumber = Math.floor(Math.random() * 1000000000);
  const key = `k6-${store}-vu-${__VU}-iter-${__ITER}-${randomNumber}`;
  const value = `value-${__VU}-${__ITER}-${randomNumber}`;
  const url = `${baseUrl}/${store}/kv/${encodeURIComponent(key)}`;

  const putResponse = http.put(url, value, {
    headers: { 'Content-Type': 'text/plain' },
    tags: { store, operation: 'put', name: `PUT /${store}/kv/:key` },
  });
  putLatency.add(putResponse.timings.duration, { store });
  putRequests.add(1, { store });
  const putSucceeded = check(putResponse, {
    'PUT returns 200': (response) => response.status === 200,
  });
  putSuccessRate.add(putSucceeded, { store });
  requestSuccessRate.add(putSucceeded, { store, operation: 'put' });

  const getResponse = http.get(url, {
    tags: { store, operation: 'get', name: `GET /${store}/kv/:key` },
  });
  getLatency.add(getResponse.timings.duration, { store });
  getRequests.add(1, { store });
  const expectedKey = `"key":"${key}"`;
  const expectedValue = `"value":"${value}"`;
  const getSucceeded = check(getResponse, {
    'GET returns expected key and value': (response) =>
      response.status === 200 &&
      response.body.includes(expectedKey) &&
      response.body.includes(expectedValue),
  });
  getSuccessRate.add(getSucceeded, { store });
  requestSuccessRate.add(getSucceeded, { store, operation: 'get' });
}
