// Checks shared state across TWO backend instances (e2e/multi/multi-stack.ps1 up): one rate limit for both,
// presence written by one and seen in the shared Redis, chat frames and read receipts crossing instances, and the
// chat message limit counted across connections on both instances. Prints PASS/FAIL per check, no token or secret.
// Run: node e2e/multi/verify.mjs   (Node 22: global fetch and WebSocket)
import { execFileSync } from 'node:child_process';
import { Client } from '@stomp/stompjs';

const A = 'http://localhost:8081';
const B = 'http://localhost:8082';
const MEMBER_PASSWORD = 'E2e-Member-Pass1'; // e2e/support/accounts.ts: a test-only value
const AYLA = 'e2e-ayla@soulm.test';
const DENIZ = 'e2e-deniz@soulm.test';

let failures = 0;
function check(name, ok, detail = '') {
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  (${detail})` : ''}`);
  if (!ok) failures += 1;
}

async function call(base, method, path, { token, body } = {}) {
  const response = await fetch(base + path, {
    method,
    headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* plain text */ }
  return { status: response.status, json };
}

function redis(...args) {
  return execFileSync('docker', ['exec', 'soulm-mi-redis', 'redis-cli', ...args], { encoding: 'utf8' }).trim();
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function connect(base, token) {
  return new Promise((resolve, reject) => {
    const client = new Client({
      brokerURL: `${base.replace('http', 'ws')}/chat/websocket`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 0,
      onConnect: () => resolve(client),
      onStompError: (frame) => reject(new Error(frame.headers.message ?? 'STOMP error')),
      onWebSocketError: () => reject(new Error(`no WebSocket to ${base}`)),
    });
    client.activate();
  });
}

function listen(client, destination) {
  const frames = [];
  client.subscribe(destination, (frame) => frames.push(JSON.parse(frame.body)));
  return frames;
}

async function until(predicate, timeoutMs = 5000) {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    if (predicate()) return true;
    await sleep(50);
  }
  return predicate();
}

// 1. One HTTP rate limit for both instances: check-user allows 20 per minute per client address.
{
  const statuses = [];
  for (let i = 0; i < 26; i++) {
    const base = i % 2 === 0 ? A : B;
    statuses.push((await call(base, 'POST', '/api/users/check-user', { body: { email: `multi-${i}@example.test`, username: `multi_${i}` } })).status);
  }
  const allowed = statuses.filter((status) => status !== 429).length;
  check('HTTP rate limit is shared: 20 allowed over both instances, not 20 each', allowed === 20, `${allowed} allowed of 26`);
  check('after that both instances refuse', statuses.slice(20).every((status) => status === 429));
}

// 2. Sign in on different instances: a token from one is accepted by the other.
const ayla = await call(A, 'POST', '/api/auth/login', { body: { email: AYLA, password: MEMBER_PASSWORD } });
const deniz = await call(B, 'POST', '/api/auth/login', { body: { email: DENIZ, password: MEMBER_PASSWORD } });
check('both members sign in (Ayla on 8081, Deniz on 8082)', ayla.status === 200 && deniz.status === 200, `${ayla.status}/${deniz.status}`);
if (ayla.status !== 200 || deniz.status !== 200) process.exit(1);
const aylaToken = ayla.json.token;
const denizToken = deniz.json.token;
const aylaId = ayla.json.id;
const denizId = deniz.json.id;
check("a token issued by 8081 works on 8082", (await call(B, 'GET', '/api/users/profile', { token: aylaToken })).status === 200);

// 3. Match and a conversation, the steps spread over both instances.
await call(A, 'POST', `/api/likes/users/${denizId}/like`, { token: aylaToken });
await call(B, 'POST', `/api/likes/users/${aylaId}/like`, { token: denizToken });
const match = await call(B, 'POST', `/api/matches?user2Id=${aylaId}`, { token: denizToken });
check('the match is created', match.status === 200 || match.status === 201, String(match.status));
const conversation = await call(A, 'POST', `/api/conversations/${denizId}`, { token: aylaToken });
const conversationId = conversation.json;
check('a conversation is opened', conversation.status === 200 && Number.isInteger(conversationId));

// 4. Presence: Ayla connects to 8081; the entry is in the shared Redis, so 8082 sees her online.
const aylaOnA = await connect(A, aylaToken);
const aylaTopic = listen(aylaOnA, `/topic/conversations/${conversationId}`);
await sleep(300);
const presenceKey = `soulm:presence:${aylaId}`;
check('presence written by 8081 is in the shared Redis', Number(redis('ZCARD', presenceKey)) === 1, `ZCARD ${redis('ZCARD', presenceKey)}`);

// 5. A message sent on 8082 reaches the subscriber on 8081 (and the sender's own instance).
const denizOnB = await connect(B, denizToken);
const denizTopic = listen(denizOnB, `/topic/conversations/${conversationId}`);
const denizErrorsB = listen(denizOnB, '/user/queue/errors');
await sleep(300);
denizOnB.publish({ destination: '/app/sendMessage', body: JSON.stringify({ conversationId, content: 'Merhaba from 8082', isImage: false, clientMessageId: 'mi-1' }) });
check('a message sent on 8082 reaches the subscriber on 8081', await until(() => aylaTopic.some((frame) => frame.clientMessageId === 'mi-1')));
check('and the sender on 8082 gets it exactly once', await until(() => denizTopic.filter((frame) => frame.clientMessageId === 'mi-1').length === 1)
  && (await sleep(500), denizTopic.filter((frame) => frame.clientMessageId === 'mi-1').length === 1));
// Not checked here: whether 8082 skipped the push because Ayla is online on 8081. Firebase is off in this stack,
// so no push is ever sent; the presence entry above is what that decision reads (RedisPresenceRegistry.isOnline).

// 6. A read receipt from a REST call on 8082 reaches both instances' subscribers.
const read = await call(B, 'PUT', `/api/conversations/${conversationId}/read`, { token: aylaToken });
check('marking as read on 8082 succeeds', read.status === 204, String(read.status));
check('the READ receipt reaches the subscriber on 8081', await until(() => aylaTopic.some((frame) => frame.type === 'READ' && frame.readerId === aylaId)));
check('and the one on 8082', await until(() => denizTopic.some((frame) => frame.type === 'READ' && frame.readerId === aylaId)));

// 7. The chat limit (20 messages per 10 s per member) counts both of Deniz's connections, on both instances.
await sleep(10_500); // a fresh window
const denizOnA = await connect(A, denizToken);
const denizErrorsA = listen(denizOnA, '/user/queue/errors');
await sleep(300);
for (let i = 0; i < 12; i++) {
  denizOnB.publish({ destination: '/app/sendMessage', body: JSON.stringify({ conversationId, content: `burst B ${i}`, isImage: false, clientMessageId: `b-${i}` }) });
  denizOnA.publish({ destination: '/app/sendMessage', body: JSON.stringify({ conversationId, content: `burst A ${i}`, isImage: false, clientMessageId: `a-${i}` }) });
}
await until(() => aylaTopic.filter((frame) => /^[ab]-/.test(frame.clientMessageId ?? '')).length >= 20, 8000);
await sleep(1500);
const delivered = aylaTopic.filter((frame) => /^[ab]-/.test(frame.clientMessageId ?? '')).length;
const limited = [...denizErrorsA, ...denizErrorsB].filter((error) => error.code === 'RATE_LIMITED').length;
check('chat limit is shared: 20 of 24 messages delivered over two instances', delivered === 20, `${delivered} delivered`);
check('the other 4 are refused on the senders’ own error queues', limited === 4, `${limited} RATE_LIMITED`);

// 8. Disconnecting removes the presence entry at once.
await aylaOnA.deactivate();
await sleep(1000);
check('disconnecting on 8081 removes the presence entry', Number(redis('ZCARD', presenceKey)) === 0, `ZCARD ${redis('ZCARD', presenceKey)}`);

// 9. No key in Redis holds an address.
const keys = redis('KEYS', '*').split('\n').filter(Boolean);
check('no Redis key holds an e-mail address or IP', keys.every((key) => !/@|127\.0\.0\.1|0:0:0:0/.test(key)), `${keys.length} keys`);

await denizOnA.deactivate();
await denizOnB.deactivate();
console.log(failures === 0 ? '\nAll checks passed.' : `\n${failures} check(s) failed.`);
process.exit(failures === 0 ? 0 : 1);
