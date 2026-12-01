import test from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { WebSocket } from 'ws';
import { createCompanionServer, generateTurnCredentials } from '../server.js';

function startTestServer(extraOptions = {}) {
  const tokens = {
    'token-alice': { uid: 'alice' },
    'token-bob': { uid: 'bob' },
    'token-charlie': { uid: 'charlie' },
    'token-u1': { uid: 'u1' },
    'token-u2': { uid: 'u2' },
    'token-u3': { uid: 'u3' },
    'token-u4': { uid: 'u4' },
    'token-u5': { uid: 'u5' },
    'token-u6': { uid: 'u6' },
    'token-u7': { uid: 'u7' }
  };

  const instance = createCompanionServer({
    verifyToken: async (idToken) => tokens[idToken] || null,
    sendPush: async () => {},
    turnSharedSecret: 'super-secret-coturn-key',
    turnUrl: 'turn:turn.boom.example:3478?transport=udp',
    heartbeatMs: 60_000,
    ...extraOptions
  });

  return new Promise((resolve) => {
    instance.server.listen(0, '127.0.0.1', () => {
      const addr = instance.server.address();
      resolve({
        ...instance,
        baseHttpUrl: `http://127.0.0.1:${addr.port}`,
        baseWsUrl: `ws://127.0.0.1:${addr.port}`
      });
    });
  });
}

function connectWs(baseWsUrl, token) {
  return new Promise((resolve, reject) => {
    const headers = token ? { Authorization: `Bearer ${token}` } : {};
    const ws = new WebSocket(baseWsUrl, { headers });
    ws._msgQueue = [];
    ws._msgListeners = [];
    ws.on('message', (raw) => {
      const msg = JSON.parse(raw.toString('utf8'));
      const listenerIdx = ws._msgListeners.findIndex((l) => l.predicate(msg));
      if (listenerIdx >= 0) {
        const [listener] = ws._msgListeners.splice(listenerIdx, 1);
        clearTimeout(listener.timer);
        listener.resolve(msg);
      } else {
        ws._msgQueue.push(msg);
      }
    });
    ws.once('open', () => resolve(ws));
    ws.once('error', reject);
  });
}

function nextMessage(ws, predicate = () => true, timeoutMs = 2000) {
  const bufferedIdx = ws._msgQueue.findIndex(predicate);
  if (bufferedIdx >= 0) {
    const [msg] = ws._msgQueue.splice(bufferedIdx, 1);
    return Promise.resolve(msg);
  }
  return new Promise((resolve, reject) => {
    const entry = { predicate, resolve, timer: null };
    entry.timer = setTimeout(() => {
      const idx = ws._msgListeners.indexOf(entry);
      if (idx >= 0) ws._msgListeners.splice(idx, 1);
      reject(new Error('Timed out waiting for WebSocket message'));
    }, timeoutMs);
    ws._msgListeners.push(entry);
  });
}

test('health endpoint confirms zero persistent chat storage', async (t) => {
  const srv = await startTestServer();
  t.after(() => srv.server.close());

  const res = await fetch(`${srv.baseHttpUrl}/health`);
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.ok, true);
  assert.equal(body.persistentChatStorage, false);
  assert.equal(body.maxGroupCallParticipants, 6);
});

test('unauthenticated WebSocket upgrade is rejected with 401', async (t) => {
  const srv = await startTestServer();
  t.after(() => srv.server.close());

  await assert.rejects(
    () => connectWs(srv.baseWsUrl, null),
    (err) => /401/.test(err.message)
  );
});

test('offline E2EE message buffers ephemerally and deletes immediately upon recipient ACK', async (t) => {
  const srv = await startTestServer();
  t.after(() => srv.server.close());

  const aliceWs = await connectWs(srv.baseWsUrl, 'token-alice');
  t.after(() => aliceWs.close());

  const sentAckPromise = nextMessage(aliceWs, (m) => m.type === 'ack' && m.messageId === 'msg-1');
  aliceWs.send(JSON.stringify({
    type: 'message',
    messageId: 'msg-1',
    recipientUid: 'bob',
    ciphertextBase64: 'b3BhcXVlLWUyZWU='
  }));
  const sentAck = await sentAckPromise;
  assert.equal(sentAck.status, 'SENT');

  // Verify buffered in memory while Bob is offline
  assert.equal(srv.state.ephemeralQueue.get('bob')?.length, 1);

  // Bob reconnects and receives the buffered opaque message
  const bobWs = await connectWs(srv.baseWsUrl, 'token-bob');
  t.after(() => bobWs.close());

  const delivered = await nextMessage(bobWs, (m) => m.type === 'message' && m.messageId === 'msg-1');
  assert.equal(delivered.senderUid, 'alice');
  assert.equal(delivered.ciphertextBase64, 'b3BhcXVlLWUyZWU=');

  // Still queued until Bob sends explicit ACK
  assert.equal(srv.state.ephemeralQueue.get('bob')?.length, 1);

  const forwardAckPromise = nextMessage(aliceWs, (m) => m.type === 'ack' && m.messageId === 'msg-1' && m.status === 'DELIVERED');
  bobWs.send(JSON.stringify({
    type: 'ack',
    messageId: 'msg-1',
    recipientUid: 'alice',
    status: 'DELIVERED'
  }));
  await forwardAckPromise;

  // Ephemeral envelope deleted immediately upon ACK
  assert.equal(srv.state.ephemeralQueue.has('bob'), false);
});

test('group call room enforces 6-participant cap and broadcasts disconnect leave', async (t) => {
  const srv = await startTestServer({ maxGroupParticipants: 6 });
  t.after(() => srv.server.close());

  const sockets = [];
  for (let i = 1; i <= 7; i++) {
    const ws = await connectWs(srv.baseWsUrl, `token-u${i}`);
    sockets.push(ws);
    t.after(() => {
      if (ws.readyState === 1) ws.close();
    });
  }

  // First 6 users join group call
  for (let i = 0; i < 6; i++) {
    sockets[i].send(JSON.stringify({
      type: 'group_call_join',
      callId: 'group-call-1',
      isGroup: true,
      callType: 'VIDEO'
    }));
    await new Promise((r) => setTimeout(r, 20));
  }
  assert.equal(srv.state.activeGroupCalls.get('group-call-1')?.size, 6);

  // 7th participant rejected with GROUP_CALL_FULL
  const errPromise = nextMessage(sockets[6], (m) => m.type === 'error' && m.code === 'GROUP_CALL_FULL');
  sockets[6].send(JSON.stringify({
    type: 'group_call_join',
    callId: 'group-call-1',
    isGroup: true
  }));
  const errMsg = await errPromise;
  assert.equal(errMsg.callId, 'group-call-1');

  // Unexpected socket disconnect notifies remaining peer(s)
  const leavePromise = nextMessage(sockets[0], (m) => m.type === 'group_call_leave' && m.senderUid === 'u2');
  sockets[1].close();
  const leaveMsg = await leavePromise;
  assert.equal(leaveMsg.callId, 'group-call-1');
});

test('TURN credentials endpoint mints valid coturn HMAC-SHA1 credentials', async (t) => {
  const srv = await startTestServer();
  t.after(() => srv.server.close());

  const unauthRes = await fetch(`${srv.baseHttpUrl}/api/turn-credentials`);
  assert.equal(unauthRes.status, 401);

  const authRes = await fetch(`${srv.baseHttpUrl}/api/turn-credentials`, {
    headers: { Authorization: 'Bearer token-alice' }
  });
  assert.equal(authRes.status, 200);
  const creds = await authRes.json();
  assert.ok(creds.username.endsWith(':alice'));
  assert.equal(creds.turnUrl, 'turn:turn.boom.example:3478?transport=udp');

  const expected = crypto
    .createHmac('sha1', 'super-secret-coturn-key')
    .update(creds.username)
    .digest('base64');
  assert.equal(creds.credential, expected);
  assert.ok(generateTurnCredentials('alice', 'super-secret-coturn-key', 600).username.includes(':alice'));
});

test('ping keep-alive endpoint and static TURN env fallback respond cleanly', async (t) => {
  const srv = await startTestServer({
    turnSharedSecret: '',
    turnUrl: 'turn:standard.relay.metered.ca:80',
    turnUsername: 'static-user',
    turnCredential: 'static-pass'
  });
  t.after(() => srv.server.close());

  const pingRes = await fetch(`${srv.baseHttpUrl}/ping`);
  assert.equal(pingRes.status, 200);
  const pingJson = await pingRes.json();
  assert.equal(pingJson.ok, true);
  assert.equal(pingJson.status, 'awake');

  const turnRes = await fetch(`${srv.baseHttpUrl}/api/turn-credentials`, {
    headers: { Authorization: 'Bearer token-alice' }
  });
  assert.equal(turnRes.status, 200);
  const turnJson = await turnRes.json();
  assert.equal(turnJson.turnUrl, 'turn:standard.relay.metered.ca:80');
  assert.equal(turnJson.username, 'static-user');
  assert.equal(turnJson.credential, 'static-pass');
});

test('WebSocket rejects unknown frame type and enforces rate limits', async (t) => {
  const srv = await startTestServer({ wsMaxFramesPerWindow: 2, wsRateWindowMs: 5000 });
  t.after(() => srv.server.close());

  const ws = await connectWs(srv.baseWsUrl, 'token-alice');
  t.after(() => ws.close());

  const invalidPromise = nextMessage(ws, (m) => m.type === 'error' && m.code === 'INVALID_SIGNAL_TYPE');
  ws.send(JSON.stringify({ type: 'unknown_hack_event' }));
  await invalidPromise;

  ws.send(JSON.stringify({ type: 'typing', recipientUid: 'bob', typing: true }));
  const ratePromise = nextMessage(ws, (m) => m.type === 'error' && m.code === 'RATE_LIMITED');
  ws.send(JSON.stringify({ type: 'typing', recipientUid: 'bob', typing: false }));
  const rateErr = await ratePromise;
  assert.equal(rateErr.code, 'RATE_LIMITED');
});
