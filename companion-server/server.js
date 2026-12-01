import http from 'node:http';
import crypto from 'node:crypto';
import { pathToFileURL } from 'node:url';
import express from 'express';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import { WebSocketServer } from 'ws';
import admin from 'firebase-admin';

export const ALLOWED_SIGNAL_TYPES = new Set([
  'message',
  'ack',
  'typing',
  'presence',
  'call_offer',
  'call_answer',
  'ice_candidate',
  'call_reject',
  'call_hangup',
  'group_call_join',
  'group_call_leave',
  'group_call_signal'
]);

export function generateTurnCredentials(uid, sharedSecret, ttlSeconds = 3600) {
  if (!sharedSecret || typeof sharedSecret !== 'string') return null;
  const expiry = Math.floor(Date.now() / 1000) + ttlSeconds;
  const username = `${expiry}:${uid}`;
  const credential = crypto
    .createHmac('sha1', sharedSecret)
    .update(username)
    .digest('base64');
  return { username, credential, ttlSeconds };
}

export function createCompanionServer(options = {}) {
  const ephemeralTtlMs = Number(options.ephemeralTtlMs ?? process.env.EPHEMERAL_QUEUE_TTL_MS ?? 72 * 60 * 60 * 1000);
  const maxQueuePerUser = Number(options.maxQueuePerUser ?? 500);
  const maxGroupParticipants = Number(options.maxGroupParticipants ?? process.env.MAX_GROUP_CALL_PARTICIPANTS ?? 6);
  const heartbeatMs = Number(options.heartbeatMs ?? 30_000);
  const wsMaxFramesPerWindow = Number(options.wsMaxFramesPerWindow ?? 30);
  const wsRateWindowMs = Number(options.wsRateWindowMs ?? 1000);
  const turnSharedSecret = options.turnSharedSecret ?? process.env.TURN_SHARED_SECRET ?? '';
  const stunUrl = options.stunUrl ?? process.env.STUN_URL ?? 'stun:stun.l.google.com:19302';
  const turnUrl = options.turnUrl ?? process.env.TURN_URL ?? '';
  const staticTurnUsername = options.turnUsername ?? process.env.TURN_USERNAME ?? '';
  const staticTurnCredential = options.turnCredential ?? process.env.TURN_CREDENTIAL ?? '';
  const turnTtlSeconds = Number(options.turnTtlSeconds ?? process.env.TURN_TTL_SECONDS ?? 3600);

  const ensureFirebaseAdmin = () => {
    if (!admin.apps.length) {
      const rawServiceAccount = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
      if (rawServiceAccount && rawServiceAccount.trim().startsWith('{')) {
        try {
          const parsedCred = JSON.parse(rawServiceAccount);
          admin.initializeApp({
            credential: admin.credential.cert(parsedCred),
            projectId: parsedCred.project_id || process.env.FIREBASE_PROJECT_ID || undefined
          });
          return;
        } catch {
          // Fall back to default credentials if inline JSON is malformed
        }
      }
      admin.initializeApp({
        projectId: process.env.FIREBASE_PROJECT_ID || undefined
      });
    }
  };

  const verifyToken =
    options.verifyToken ||
    (async (idToken) => {
      ensureFirebaseAdmin();
      return admin.auth().verifyIdToken(idToken);
    });

  const sendPush =
    options.sendPush ||
    (async (fcmToken, data) => {
      ensureFirebaseAdmin();
      await admin.messaging().send({
        token: fcmToken,
        data,
        android: { priority: 'high' }
      });
    });

  const app = express();
  app.set('trust proxy', 1);
  app.use(helmet());
  app.use(express.json({ limit: '64kb' }));

  const apiLimiter = rateLimit({
    windowMs: 60 * 1000,
    max: Number(options.apiRateMax ?? 120),
    standardHeaders: true,
    legacyHeaders: false
  });
  app.use('/api/', apiLimiter);

  // Ephemeral in-memory registries ONLY (zero persistent chat database)
  const activeSockets = new Map(); // uid -> Set<WebSocket>
  const directoryByUid = new Map(); // uid -> { phoneHash, publicKeyBase64, displayName, fcmToken }
  const uidByPhoneHash = new Map(); // phoneHash -> uid
  const ephemeralQueue = new Map(); // recipientUid -> Array<{ messageId, senderUid, envelope, expiresAt }>
  const activeGroupCalls = new Map(); // callId -> Set<uid>

  async function verifyBearerToken(authHeader) {
    if (!authHeader || !authHeader.startsWith('Bearer ')) return null;
    const idToken = authHeader.slice(7).trim();
    if (!idToken) return null;
    try {
      const decoded = await verifyToken(idToken);
      return decoded && decoded.uid ? decoded : null;
    } catch {
      return null;
    }
  }

  async function requireAuth(req, res, next) {
    const decoded = await verifyBearerToken(req.headers.authorization);
    if (!decoded) {
      return res.status(401).json({ error: 'Unauthorized' });
    }
    req.authUid = decoded.uid;
    return next();
  }

  app.get('/', (_req, res) => {
    res.json({ ok: true, service: 'boom-companion-relay', persistentChatStorage: false });
  });

  app.get('/ping', (_req, res) => {
    res.json({ ok: true, status: 'awake', timestamp: Date.now() });
  });

  app.get('/health', (_req, res) => {
    res.json({
      ok: true,
      service: 'boom-companion-relay',
      persistentChatStorage: false,
      onlineUsers: activeSockets.size,
      activeGroupCalls: activeGroupCalls.size,
      maxGroupCallParticipants: maxGroupParticipants
    });
  });

  app.post('/api/identity/register', requireAuth, (req, res) => {
    const { phoneHash, publicKeyBase64, displayName, fcmToken } = req.body || {};
    if (typeof phoneHash !== 'string' || !phoneHash || typeof publicKeyBase64 !== 'string' || !publicKeyBase64) {
      return res.status(400).json({ error: 'Invalid identity payload' });
    }
    const uid = req.authUid;
    directoryByUid.set(uid, {
      phoneHash,
      publicKeyBase64,
      displayName: typeof displayName === 'string' ? displayName.slice(0, 64) : 'BOOM User',
      fcmToken: typeof fcmToken === 'string' ? fcmToken : null
    });
    uidByPhoneHash.set(phoneHash, uid);
    return res.json({ registered: true });
  });

  app.post('/api/contacts/discover', requireAuth, (req, res) => {
    const hashes = Array.isArray(req.body?.phoneHashes) ? req.body.phoneHashes.slice(0, 500) : [];
    const matches = [];
    for (const hash of hashes) {
      if (typeof hash !== 'string') continue;
      const uid = uidByPhoneHash.get(hash);
      if (!uid || uid === req.authUid) continue;
      const profile = directoryByUid.get(uid);
      if (profile) {
        matches.push({
          phoneHash: hash,
          boomUid: uid,
          publicKeyBase64: profile.publicKeyBase64,
          displayName: profile.displayName
        });
      }
    }
    return res.json({ matches });
  });

  app.get('/api/turn-credentials', requireAuth, (req, res) => {
    if (turnUrl && turnSharedSecret) {
      const creds = generateTurnCredentials(req.authUid, turnSharedSecret, turnTtlSeconds);
      return res.json({
        stunUrl,
        turnUrl,
        username: creds.username,
        credential: creds.credential,
        ttlSeconds: creds.ttlSeconds
      });
    }
    if (turnUrl && staticTurnUsername && staticTurnCredential) {
      return res.json({
        stunUrl,
        turnUrl,
        username: staticTurnUsername,
        credential: staticTurnCredential,
        ttlSeconds: turnTtlSeconds
      });
    }
    return res.status(503).json({
      error: 'TURN credentials not configured on companion server',
      stunUrl
    });
  });

  const server = http.createServer(app);
  const wss = new WebSocketServer({
    noServer: true,
    maxPayload: 64 * 1024
  });

  server.on('upgrade', async (request, socket, head) => {
    const decoded = await verifyBearerToken(request.headers.authorization);
    if (!decoded) {
      socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
      socket.destroy();
      return;
    }
    wss.handleUpgrade(request, socket, head, (ws) => {
      ws.uid = decoded.uid;
      ws.isAlive = true;
      wss.emit('connection', ws, request);
    });
  });

  async function sendWakePush(targetUid, wakeType, extraData) {
    const entry = directoryByUid.get(targetUid);
    if (!entry?.fcmToken) return;
    try {
      await sendPush(entry.fcmToken, { wakeType, ...extraData });
    } catch {
      // Ignore expired/invalid FCM tokens
    }
  }

  function deliverOrQueue(targetUid, envelope) {
    const sockets = activeSockets.get(targetUid);
    if (sockets && sockets.size > 0) {
      const raw = JSON.stringify(envelope);
      for (const sock of sockets) {
        if (sock.readyState === 1) sock.send(raw);
      }
      return true;
    }

    if (envelope.type === 'message') {
      const queue = ephemeralQueue.get(targetUid) || [];
      if (queue.length < maxQueuePerUser) {
        queue.push({
          messageId: envelope.messageId,
          senderUid: envelope.senderUid,
          envelope,
          expiresAt: Date.now() + ephemeralTtlMs
        });
        ephemeralQueue.set(targetUid, queue);
      }
      sendWakePush(targetUid, 'wake_message', {
        conversationId: String(envelope.conversationId || 'inbox')
      });
    } else if (envelope.type === 'call_offer') {
      sendWakePush(targetUid, 'wake_call', {
        callId: String(envelope.callId || ''),
        callerUid: String(envelope.senderUid || ''),
        callerAlias: String(envelope.senderName || 'BOOM User'),
        callType: String(envelope.callType || 'AUDIO')
      });
    }
    return false;
  }

  function removePeerFromGroupCalls(uid) {
    for (const [callId, members] of activeGroupCalls.entries()) {
      if (!members.has(uid)) continue;
      members.delete(uid);
      if (members.size === 0) {
        activeGroupCalls.delete(callId);
      } else {
        const leaveNotice = {
          type: 'group_call_leave',
          callId,
          senderUid: uid,
          isGroup: true,
          timestamp: Date.now()
        };
        for (const memberUid of members) {
          deliverOrQueue(memberUid, leaveNotice);
        }
      }
    }
  }

  wss.on('connection', (ws) => {
    const uid = ws.uid;
    if (!activeSockets.has(uid)) activeSockets.set(uid, new Set());
    activeSockets.get(uid).add(ws);

    ws.rateWindowStart = Date.now();
    ws.rateFrameCount = 0;

    ws.on('pong', () => {
      ws.isAlive = true;
    });

    // Drain any buffered E2EE envelopes on reconnect (still requires explicit recipient ACK to delete)
    const now = Date.now();
    const pending = (ephemeralQueue.get(uid) || []).filter((item) => item.expiresAt > now);
    if (pending.length > 0) ephemeralQueue.set(uid, pending);
    else ephemeralQueue.delete(uid);

    for (const item of pending) {
      if (ws.readyState === 1) ws.send(JSON.stringify(item.envelope));
    }

    ws.on('message', (data) => {
      const currentNow = Date.now();
      if (currentNow - ws.rateWindowStart > wsRateWindowMs) {
        ws.rateWindowStart = currentNow;
        ws.rateFrameCount = 0;
      }
      ws.rateFrameCount += 1;
      if (ws.rateFrameCount > wsMaxFramesPerWindow) {
        if (ws.readyState === 1) {
          ws.send(JSON.stringify({ type: 'error', code: 'RATE_LIMITED', message: 'Too many frames' }));
        }
        if (ws.rateFrameCount > wsMaxFramesPerWindow * 2) {
          ws.close(1008, 'Rate limit exceeded');
        }
        return;
      }

      let env;
      try {
        env = JSON.parse(data.toString('utf8'));
      } catch {
        if (ws.readyState === 1) {
          ws.send(JSON.stringify({ type: 'error', code: 'INVALID_JSON' }));
        }
        return;
      }

      if (!env || typeof env !== 'object' || !ALLOWED_SIGNAL_TYPES.has(env.type)) {
        if (ws.readyState === 1) {
          ws.send(JSON.stringify({ type: 'error', code: 'INVALID_SIGNAL_TYPE' }));
        }
        return;
      }

      env.senderUid = uid;

      if (env.type === 'ack' && env.messageId) {
        const queue = ephemeralQueue.get(uid);
        if (queue) {
          const remaining = queue.filter((q) => q.messageId !== env.messageId);
          if (remaining.length > 0) ephemeralQueue.set(uid, remaining);
          else ephemeralQueue.delete(uid);
        }
        if (env.recipientUid) {
          deliverOrQueue(env.recipientUid, env);
        }
        return;
      }

      if (env.type === 'group_call_join') {
        if (typeof env.callId !== 'string' || !env.callId) return;
        const members = activeGroupCalls.get(env.callId) || new Set();
        if (!members.has(uid) && members.size >= maxGroupParticipants) {
          if (ws.readyState === 1) {
            ws.send(JSON.stringify({ type: 'error', code: 'GROUP_CALL_FULL', callId: env.callId }));
          }
          return;
        }
        members.add(uid);
        activeGroupCalls.set(env.callId, members);

        const targets = new Set(Array.isArray(env.recipientUids) ? env.recipientUids.slice(0, maxGroupParticipants) : []);
        for (const existingUid of members) targets.add(existingUid);
        targets.delete(uid);
        for (const memberUid of targets) {
          if (memberUid) deliverOrQueue(memberUid, env);
        }
        return;
      }

      if (env.type === 'group_call_leave') {
        if (typeof env.callId !== 'string' || !env.callId) return;
        const members = activeGroupCalls.get(env.callId);
        const targets = new Set(Array.isArray(env.recipientUids) ? env.recipientUids.slice(0, maxGroupParticipants) : []);
        if (members) {
          members.delete(uid);
          for (const existingUid of members) targets.add(existingUid);
          if (members.size === 0) activeGroupCalls.delete(env.callId);
        }
        targets.delete(uid);
        for (const memberUid of targets) {
          if (memberUid) deliverOrQueue(memberUid, env);
        }
        return;
      }

      if (env.isGroup && Array.isArray(env.recipientUids)) {
        for (const memberUid of env.recipientUids.slice(0, 100)) {
          if (typeof memberUid === 'string' && memberUid && memberUid !== uid) {
            deliverOrQueue(memberUid, env);
          }
        }
        if (env.type === 'message' && env.messageId) {
          ws.send(JSON.stringify({ type: 'ack', messageId: env.messageId, status: 'SENT' }));
        }
      } else if (typeof env.recipientUid === 'string' && env.recipientUid) {
        deliverOrQueue(env.recipientUid, env);
        if (env.type === 'message' && env.messageId) {
          ws.send(JSON.stringify({ type: 'ack', messageId: env.messageId, status: 'SENT' }));
        }
      }
    });

    ws.on('close', () => {
      const set = activeSockets.get(uid);
      if (set) {
        set.delete(ws);
        if (set.size === 0) {
          activeSockets.delete(uid);
          removePeerFromGroupCalls(uid);
        }
      }
    });
  });

  const heartbeatInterval = setInterval(() => {
    for (const sock of wss.clients) {
      if (sock.isAlive === false) {
        sock.terminate();
        continue;
      }
      sock.isAlive = false;
      sock.ping();
    }
  }, heartbeatMs);
  heartbeatInterval.unref();

  const ttlCleanupInterval = setInterval(() => {
    const now = Date.now();
    for (const [uid, queue] of ephemeralQueue.entries()) {
      const fresh = queue.filter((q) => q.expiresAt > now);
      if (fresh.length === 0) ephemeralQueue.delete(uid);
      else ephemeralQueue.set(uid, fresh);
    }
  }, 60 * 60 * 1000);
  ttlCleanupInterval.unref();

  server.on('close', () => {
    clearInterval(heartbeatInterval);
    clearInterval(ttlCleanupInterval);
    wss.close();
  });

  return {
    app,
    server,
    wss,
    state: {
      activeSockets,
      directoryByUid,
      uidByPhoneHash,
      ephemeralQueue,
      activeGroupCalls
    }
  };
}

const isEntrypoint =
  process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;

if (isEntrypoint) {
  const port = Number(process.env.PORT || 8443);
  const { server } = createCompanionServer();
  server.listen(port, () => {
    console.log(`BOOM companion server listening on port ${port} (persistentChatStorage=false)`);
  });
}
