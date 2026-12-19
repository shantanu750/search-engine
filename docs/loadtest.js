import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  stages: [
    { duration: '15s', target: 10 },
    { duration: '30s', target: 25 },
    { duration: '15s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<150'],
  },
};

const QUERIES = [
  'spring boot actuator', 'auto configuration', 'spring security',
  'spring data jpa', 'embedded tomcat', 'flyway database migration',
  'caching redis', 'docker compose', 'logging configuration', 'metrics micrometer',
];

export default function () {
  const q = QUERIES[Math.floor(Math.random() * QUERIES.length)];
  const res = http.get(`http://localhost:8082/api/v1/search?q=${encodeURIComponent(q)}&page=0&size=10`);
  check(res, {
    'status is 200': (r) => r.status === 200,
    'has results': (r) => r.json('total') > 0,
  });
  sleep(0.2);
}
