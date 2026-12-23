// Smoke test for sync error taxonomy + backoff helpers (pure functions).
import * as esbuild from 'esbuild';
import { mkdtempSync } from 'fs';
import { createHmac, webcrypto } from 'node:crypto';
import { tmpdir } from 'os';
import { join } from 'path';
import { pathToFileURL } from 'url';

const dir = mkdtempSync(join(tmpdir(), 'tempo-sync-'));
const out = join(dir, 'sync.mjs');

await esbuild.build({
  stdin: {
    contents: "export * from './src/background/sync'; export { handleSocketPairingMessage } from './src/background/socket-pairing'; export { PhoneSocket } from './src/background/websocket'; export { updateRecoveredAddress } from './src/background/pairing-recovery'; export { probePhone, encryptBody, decryptBody, signWsMessage } from './src/shared/security';",
    resolveDir: process.cwd(),
  },
  bundle: true,
  format: 'esm',
  platform: 'node',
  target: 'node18',
  outfile: out,
  logLevel: 'silent',
  plugins: [{
    name: 'mock-sync-storage',
    setup(build) {
      build.onResolve({ filter: /^\.\/storage$/ }, () => ({ path: 'storage', namespace: 'smoke' }));
      build.onLoad({ filter: /.*/, namespace: 'smoke' }, () => ({
        contents: [
          'getSettings', 'getPairing', 'retryFailedPlays', 'getLastQueuedPlayId', 'getQueuedPlayPage', 'saveSyncBackoff',
          'recordSync', 'recordConnectionSuccess', 'recordConnectionFailure', 'getConnectionHistory',
          'recordConnectionFailures', 'savePairing', 'updatePairingIfCurrent', 'withCurrentPairing', 'recordAuthFailure', 'recordHealthPing', 'clearConnectionHistory', 'getSyncCheckpoint', 'clearSyncCheckpoint',
          'saveSyncCheckpoint', 'markPlaysSynced', 'markPlaysFailed', 'cleanupOldRecords', 'enforceMaxRecords',
        ].map(name => `export const ${name} = (...args) => globalThis.tempoSmokeStorage.${name}(...args);`).join('\n'),
      }));
    },
  }],
});

const mod = await import(pathToFileURL(out).href);
const { isTransientSyncError, backoffDelayMinutes, SyncError } = mod;

let pass = 0, fail = 0;
function check(name, cond, detail = '') {
  if (cond) { pass++; console.log(`  ✓ ${name}`); }
  else { fail++; console.log(`  ✗ ${name}${detail ? ' — ' + detail : ''}`); }
}

console.log('\n[1] Error taxonomy: transient vs fatal');
{
  check('rate_limited is transient', isTransientSyncError('rate_limited'));
  check('server is transient', isTransientSyncError('server'));
  check('network is transient', isTransientSyncError('network'));
  check('unreachable is transient', isTransientSyncError('unreachable'));
  check('battery is transient', isTransientSyncError('battery'));
  check('auth is NOT transient', !isTransientSyncError('auth'));
  check('rejected is NOT transient', !isTransientSyncError('rejected'));
  check('unknown is NOT transient', !isTransientSyncError('unknown'));
}

console.log('\n[2] Exponential backoff: 0.5,1,2,4,8,… capped at 60');
{
  check('1 failure → 0.5 min', backoffDelayMinutes(1) === 0.5, `got ${backoffDelayMinutes(1)}`);
  check('2 failures → 1 min', backoffDelayMinutes(2) === 1, `got ${backoffDelayMinutes(2)}`);
  check('3 failures → 2 min', backoffDelayMinutes(3) === 2, `got ${backoffDelayMinutes(3)}`);
  check('4 failures → 4 min', backoffDelayMinutes(4) === 4, `got ${backoffDelayMinutes(4)}`);
  check('5 failures → 8 min', backoffDelayMinutes(5) === 8, `got ${backoffDelayMinutes(5)}`);
  check('10 failures → capped at 60', backoffDelayMinutes(10) === 60, `got ${backoffDelayMinutes(10)}`);
  check('0 failures → 0.5 min floor', backoffDelayMinutes(0) === 0.5, `got ${backoffDelayMinutes(0)}`);
}

console.log('\n[3] SyncError carries kind, status, retryAfter');
{
  const e = new SyncError('boom', 'rate_limited', 429, 30_000);
  check('kind preserved', e.kind === 'rate_limited');
  check('httpStatus preserved', e.httpStatus === 429);
  check('retryAfterMs preserved', e.retryAfterMs === 30_000);
  check('is an Error', e instanceof Error);
  const auth = new SyncError('denied', 'auth', 401);
  check('auth error has no retryAfter', auth.retryAfterMs === undefined);
}

console.log('\n[4] Permission blocks delivery without changing queued records');
{
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: 'Chrome' } });
  Object.defineProperty(globalThis, 'crypto', { configurable: true, value: webcrypto });

  let pairing = { phoneIp: 'tempo-paired.local', phonePort: 8765, authToken: 'fixture', generation: 'initial' };
  const history = [
    { ip: pairing.phoneIp, port: 8765, successCount: 10, lastSeen: 3 },
    { ip: pairing.phoneIp, port: 9877, successCount: 9, lastSeen: 2 },
    { ip: pairing.phoneIp, port: 9876, successCount: 8, lastSeen: 1 },
  ];
  const plays = [{ id: 11, title: 'First', status: 'queued' }, { id: 12, title: 'Second', status: 'queued' }];
  const syncResults = [];
  const successes = [];
  const requests = [];
  const alarms = [];
  let grant = false;
  let revokeAfterProbe = false;
  let livePort = 8765;

  globalThis.chrome = {
    permissions: { contains: async () => grant },
    alarms: { clear: async name => { alarms.push(['clear', name]); }, create: (...args) => alarms.push(args) },
  };
  let pairingWrites = Promise.resolve();
  const serialize = operation => {
    const result = pairingWrites.then(operation);
    pairingWrites = result.then(() => {}, () => {});
    return result;
  };
  globalThis.tempoSmokeStorage = {
    getSettings: async () => ({ offlineMode: false }),
    getPairing: async () => pairing,
    getLastQueuedPlayId: async () => plays.findLast(play => play.status === 'queued')?.id ?? null,
    getQueuedPlayPage: async (afterId, throughId, limit) => plays
      .filter(play => play.status === 'queued' && play.id > afterId && play.id <= throughId).slice(0, limit),
    retryFailedPlays: async () => 0,
    saveSyncBackoff: async () => {},
    recordSync: async (...result) => syncResults.push(result),
    recordConnectionSuccess: async (ip, port) => successes.push({ ip, port }),
    recordConnectionFailure: async () => {},
    recordConnectionFailures: async () => {},
    getConnectionHistory: async () => history,
    savePairing: value => serialize(async () => { pairing = { ...value, generation: value.generation ?? crypto.randomUUID() }; }),
    withCurrentPairing: (expected, operation) => serialize(async () => {
      if (!pairing || !expected.generation || pairing.authToken !== expected.authToken || pairing.generation !== expected.generation) return null;
      return operation(pairing, { save: async value => { pairing = value; }, remove: async () => { pairing = null; } });
    }),
    updatePairingIfCurrent: (expected, changes) => globalThis.tempoSmokeStorage.withCurrentPairing(expected, async (current, actions) => {
      const updated = { ...current, ...changes };
      if (Object.keys(changes).length) await actions.save(updated);
      return updated;
    }),
    recordAuthFailure: async () => ({ consecutiveAuthFailures: 3 }),
    recordHealthPing: async () => ({ consecutiveFailures: 0 }),
    clearConnectionHistory: async () => {},
    getSyncCheckpoint: async () => null,
    clearSyncCheckpoint: async () => {},
    saveSyncCheckpoint: async () => {},
    markPlaysSynced: async ids => plays.filter(play => ids.includes(play.id)).forEach(play => { play.status = 'synced'; }),
    markPlaysFailed: async ids => plays.filter(play => ids.includes(play.id)).forEach(play => { play.status = 'failed'; }),
    cleanupOldRecords: async () => {},
    enforceMaxRecords: async () => {},
  };
  const mac = (key, message) => createHmac('sha256', key).update(message).digest('hex');
  let respond;
  const refreshRequests = [];
  globalThis.fetch = async (_url, { headers }) => Response.json({
    ok: true, device_name: 'Impostor', proof: headers['X-Tempo-Probe-Proof'],
  });
  check('reflected probe cannot authenticate a phone',
    !(await mod.probePhone('fixture.local', 8765, pairing.authToken, new AbortController().signal)).device);
  globalThis.fetch = async (url, options) => {
    const token = pairing.authToken;
    const headers = options.headers;
    if (headers.Authorization || JSON.stringify(options).includes(token) || options.redirect !== 'error') {
      throw new Error('Unsafe phone request');
    }
    const res = await respond(url, options);
    if (!res.ok) return res;
    if (url.endsWith('/api/pair/probe')) {
      const nonce = headers['X-Tempo-Probe-Nonce'];
      const message = 'tempo-discovery-request-v1\n' + nonce;
      let key = token;
      if (mac(token, message) !== headers['X-Tempo-Probe-Proof']) {
        key = mac(token, 'tempo-token-rotation-v1');
        refreshRequests.push(url);
      }
      if (mac(key, message) !== headers['X-Tempo-Probe-Proof']) throw new Error('Bad proof');
      return Response.json({ ok: true, device_name: 'Phone', proof: mac(key, 'tempo-discovery-response-v1\n' + nonce) });
    }
    const nonce = headers['X-Tempo-Nonce'];
    const signed = [options.body, headers['X-Tempo-Timestamp'], nonce].join('\n');
    if (headers['X-Tempo-Signature'] !== mac(token, signed)) throw new Error('Bad signature');
    const data = { ...await res.json(), request_nonce: nonce };
    return new Response(await mod.encryptBody(JSON.stringify(data), token));
  };

  respond = async url => {
    requests.push(url);
    const endpoint = new URL(url);
    if (endpoint.hostname !== pairing.phoneIp || Number(endpoint.port) !== livePort) {
      return new Response(null, { status: 503 });
    }
    if (endpoint.pathname === '/api/pair/probe' && revokeAfterProbe) grant = false;
    return Response.json({ ok: true });
  };

  const sync = async options => {
    try { return await mod.syncToPhone(options); }
    catch (error) { return error.kind; }
  };
  check('missing grant is reported separately', await sync() === 'permission_required');
  check('no phone traffic or retry alarm while blocked', requests.length === 0 && alarms.every(([action]) => action === 'clear'));
  check('queued IDs and statuses survive', plays.map(play => `${play.id}:${play.status}`).join() === '11:queued,12:queued');
  check('next automatic sync avoids redundant failure work', await sync() === 0 && syncResults.length === 1);

  grant = true;
  revokeAfterProbe = true;
  check('revoking after discovery prevents transmission', await sync() === 'permission_required');
  check('nothing is posted after revocation', !requests.some(url => url.endsWith('/api/plays')));
  check('both records survive mid-sync revocation', plays.every(play => play.status === 'queued'));

  console.log('\n[5] Permission restoration and history recovery');
  revokeAfterProbe = false;
  grant = true;
  livePort = 9876;
  check('grant lets ordinary sync drain both records', await sync() === 2 && plays.every(play => play.status === 'synced'));
  check('same host at a different port is probed', requests.includes('http://tempo-paired.local:9877/api/pair/probe'));
  check('successful port reaches delivery URL', requests.includes('http://tempo-paired.local:9876/api/plays'));
  check('successful endpoint is persisted and recorded',
    pairing.phonePort === 9876 && successes.some(endpoint => endpoint.ip === pairing.phoneIp && endpoint.port === 9876));

  console.log('\n[6] Large queue paging, rejection, token rotation and restart');
  let checkpoint = null;
  let maxPage = 0;
  let rejected = false;
  let currentToken = pairing.authToken;
  const delivered = new Set();
  const count = 10_000;
  plays.splice(0, plays.length, ...Array.from({ length: count }, (_, i) => ({
    id: i + 1,
    sessionId: 'session-' + (i + 1),
    status: 'queued',
  })));
  Object.assign(globalThis.tempoSmokeStorage, {
    retryFailedPlays: async () => {
      const failed = plays.filter(play => play.status === 'failed');
      failed.forEach(play => { play.status = 'queued'; });
      return failed.length;
    },
    getQueuedPlayPage: async (afterId, throughId, limit) => {
      const page = [];
      for (const play of plays) {
        if (play.status === 'queued' && play.id > afterId && play.id <= throughId) page.push(play);
        if (page.length === limit) break;
      }
      maxPage = Math.max(maxPage, page.length);
      return page;
    },
    getSyncCheckpoint: async () => checkpoint,
    clearSyncCheckpoint: async () => { checkpoint = null; },
    saveSyncCheckpoint: async value => { checkpoint = value; },
  });
  respond = async (url, options) => {
    if (!url.endsWith('/api/plays')) return Response.json({ ok: true });
    const payload = JSON.parse(await mod.decryptBody(options.body, currentToken));
    const ids = payload.plays.map(play => play.session_id);
    if (!rejected && ids[0] === 'session-51') {
      rejected = true;
      return new Response('Rejected fixture', { status: 422 });
    }
    if (ids.some(id => delivered.has(id))) throw new Error('Previously acknowledged play was resent');
    ids.forEach(id => delivered.add(id));
    if (ids[0] === 'session-1') {
      currentToken = 'rotated-fixture';
      return Response.json({ ok: true, next_token: currentToken });
    }
    if (ids[0] === 'session-51') {
      plays.push({ id: count + 1, sessionId: 'new-arrival', status: 'queued' });
    }
    return Response.json({ ok: true });
  };
  check('explicit rejection surfaces after first acknowledgement', await sync() === 'rejected');
  check('only the rejected page is failed', plays.filter(play => play.status === 'failed').length === 50 &&
    plays.find(play => play.id === 101).status === 'queued');
  check('first page is committed and counted even when a later page fails',
    plays.slice(0, 50).every(play => play.status === 'synced') &&
    syncResults.at(-1)[0] === 50 && syncResults.at(-1)[1] === 'failed');
  check('rotated token persists before the next page', pairing.authToken === 'rotated-fixture');

  const restart = await import(pathToFileURL(out).href + '?restart');
  const log = console.log;
  let syncedAfterRestart;
  try {
    console.log = () => {};
    syncedAfterRestart = await restart.syncToPhone();
  } finally {
    console.log = log;
  }
  check('restart resumes through the existing backlog without resending acknowledged rows',
    syncedAfterRestart === count - 50 && delivered.size === count);
  check('every transport page stayed within the batch limit', maxPage === 50);
  check('new arrivals remain queued for the next pass', plays.at(-1).status === 'queued');
  check('a new pass picks up newly queued plays', await restart.syncToPhone() === 1 && plays.at(-1).status === 'synced');


  console.log('\n[7] Interruption after phone acceptance but before local acknowledgement');
  plays.push({ id: count + 2, sessionId: 'interrupted', status: 'queued' });
  const realMarkSynced = globalThis.tempoSmokeStorage.markPlaysSynced;
  globalThis.tempoSmokeStorage.markPlaysSynced = async () => { throw new Error('Terminated before acknowledgement'); };
  let accepted = 0;
  const phoneSessions = new Set();
  respond = async (url, options) => {
    if (url.endsWith('/api/plays')) {
      const payload = JSON.parse(await mod.decryptBody(options.body, currentToken));
      accepted++;
      payload.plays.forEach(play => phoneSessions.add(play.session_id));
    }
    return Response.json({ ok: true });
  };
  check('uncommitted acknowledgement leaves the page queued and checkpointed',
    await sync() === undefined && checkpoint?.batchIds[0] === count + 2 && plays.at(-1).status === 'queued');
  globalThis.tempoSmokeStorage.markPlaysSynced = realMarkSynced;
  check('restart replays the same session ID and clears the checkpoint after committing',
    await restart.syncToPhone() === 1 && accepted === 2 && phoneSessions.size === 1 &&
    checkpoint === null && plays.at(-1).status === 'synced');

  console.log('\n[8] Re-pair while an old sync response is in flight');
  plays.push({ id: count + 3, sessionId: 're-paired', status: 'queued' });
  let releaseResponse;
  let requestStarted;
  const started = new Promise(resolve => { requestStarted = resolve; });
  const responseGate = new Promise(resolve => { releaseResponse = resolve; });
  respond = async url => {
    if (url.endsWith('/api/plays')) {
      requestStarted();
      await responseGate;
      return Response.json({ ok: true, next_token: 'obsolete-token' });
    }
    return Response.json({ ok: true });
  };
  const oldSync = sync();
  await started;
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'replacement.local', phonePort: 8765, authToken: 'replacement-token', pairedAt: 'replacement' });
  releaseResponse();
  check('stale response aborts without replacing the new pairing', await oldSync === 'unknown' &&
    pairing.phoneIp === 'replacement.local' && pairing.authToken === 'replacement-token');
  check('old acknowledgement does not remove the queued play', plays.at(-1).status === 'queued');
  respond = async () => Response.json({ ok: true });
  check('replacement pairing can sync the queued play', await sync() === 1 && plays.at(-1).status === 'synced' &&
    pairing.authToken === 'replacement-token');

  console.log('\n[9] Pairing writes serialize with acknowledgement');
  plays.push({ id: count + 4, sessionId: 'ack-race', status: 'queued' });
  let startAck, releaseAck;
  const ackStarted = new Promise(resolve => { startAck = resolve; });
  const ackGate = new Promise(resolve => { releaseAck = resolve; });
  globalThis.tempoSmokeStorage.markPlaysSynced = async ids => { startAck(); await ackGate; await realMarkSynced(ids); };
  const ackSync = sync();
  await ackStarted;
  let replacementDone = false;
  const replacement = globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'third.local', phonePort: 8765, authToken: 'third', pairedAt: 'third' }).then(() => { replacementDone = true; });
  await Promise.resolve();
  check('re-pair cannot complete between identity check and acknowledgement', !replacementDone && pairing.authToken === 'replacement-token');
  releaseAck();
  check('acknowledgement commits before the waiting re-pair', await ackSync === 1);
  await replacement;
  check('waiting re-pair wins afterwards', pairing.authToken === 'third');
  globalThis.tempoSmokeStorage.markPlaysSynced = realMarkSynced;

  console.log('\n[10] Stale rejection and heartbeat cannot affect a replacement');
  plays.push({ id: count + 5, sessionId: 'reject-race', status: 'queued' });
  let startReject, releaseReject;
  const rejectStarted = new Promise(resolve => { startReject = resolve; });
  const rejectGate = new Promise(resolve => { releaseReject = resolve; });
  respond = async url => {
    if (url.endsWith('/api/plays')) { startReject(); await rejectGate; return new Response('rejected', { status: 422 }); }
    return Response.json({ ok: true });
  };
  const rejectedSync = sync();
  await rejectStarted;
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'fourth.local', phonePort: 8765, authToken: 'fourth', pairedAt: 'fourth' });
  releaseReject();
  check('old 422 leaves the batch queued', await rejectedSync === 'rejected' && plays.at(-1).status === 'queued');
  let startPing, releasePing;
  const pingStarted = new Promise(resolve => { startPing = resolve; });
  const pingGate = new Promise(resolve => { releasePing = resolve; });
  respond = async () => { startPing(); await pingGate; return new Response(null, { status: 401 }); };
  let invalidationNotified = false;
  const heartbeat = mod.executeHeartbeat(false, () => { invalidationNotified = true; });
  await pingStarted;
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'fifth.local', phonePort: 8765, authToken: 'fifth', pairedAt: 'fifth' });
  releasePing();
  check('old heartbeat cannot invalidate the new pairing', !(await heartbeat).invalidated && !invalidationNotified && pairing.authToken === 'fifth');

  console.log('\n[11] Stale socket frames retain the authenticated pairing identity');
  const oldSocketPairing = { ...pairing };
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'sixth.local', phonePort: 8765, authToken: 'sixth', pairedAt: 'sixth' });
  let disconnected = false;
  for (const msg of [
    { type: 'ip_changed', newIp: 'stale.local' },
    { type: 'token_refresh', next_token: 'stale-token' },
    { type: 'pairing_invalidated' },
  ]) {
    check(`stale socket ${msg.type} is ignored`, !await mod.handleSocketPairingMessage(msg, oldSocketPairing, () => { disconnected = true; }) &&
      pairing.phoneIp === 'sixth.local' && pairing.authToken === 'sixth' && !disconnected);
  }

  console.log('\n[12] Rotated tokens on an existing authenticated socket');
  class FakeWebSocket {
    static OPEN = 1;
    static CONNECTING = 0;
    constructor() { this.readyState = 1; this.closes = []; globalThis.testSocket = this; }
    send() {}
    close(code, reason) { this.closes.push({ code, reason }); this.readyState = 3; }
  }
  globalThis.WebSocket = FakeWebSocket;
  const received = [];
  const socket = new mod.PhoneSocket(() => globalThis.tempoSmokeStorage.getPairing(), (msg, source) => received.push({ msg, source }), () => {}, async () => true);
  await socket.connect();
  const frame = async (token, payload) => {
    const { sig, ts } = await mod.signWsMessage(token, payload);
    await globalThis.testSocket.onmessage({ data: JSON.stringify({ payload, sig, ts }) });
  };
  const ws = globalThis.testSocket;
  const sendFrame = value => ws.onmessage({ data: JSON.stringify(value) });
  const earlyPayload = { type: 'sync_now' };
  const earlyFrame = { payload: earlyPayload, ...await mod.signWsMessage(pairing.authToken, earlyPayload) };
  await sendFrame({ type: 'auth_error' });
  await sendFrame({ type: 'auth_ok' });
  const forgedPayload = { type: 'auth_ok' };
  await sendFrame({ payload: forgedPayload, ...await mod.signWsMessage('wrong-token', forgedPayload) });
  await sendFrame(earlyFrame);
  check('unsigned auth_error cannot close socket before authentication', ws.closes.length === 0 && ws.readyState === FakeWebSocket.OPEN);
  check('unsigned or forged acknowledgement and early signed message cannot authenticate or dispatch', socket.state === 'connecting' && received.length === 0);
  await frame(pairing.authToken, { type: 'auth_ok' });
  check('signed acknowledgement authenticates', socket.state === 'connected');
  await sendFrame({ type: 'auth_error' });
  await sendFrame(earlyFrame);
  check('unsigned auth_error cannot close authenticated socket', ws.closes.length === 0 && socket.state === 'connected');
  check('exact pre-handshake signed frame cannot be replayed after authentication', received.length === 0);
  const concurrentPayload = { type: 'ip_changed', newIp: 'concurrent.local' };
  const concurrentFrame = { payload: concurrentPayload, ...await mod.signWsMessage(pairing.authToken, concurrentPayload) };
  await Promise.all([sendFrame(concurrentFrame), sendFrame(concurrentFrame)]);
  check('concurrent copies of a valid signed frame dispatch once', received.length === 1 && received[0].msg.newIp === 'concurrent.local');
  received.length = 0;
  const socketPairing = pairing;
  await globalThis.tempoSmokeStorage.updatePairingIfCurrent(pairing, { authToken: 'rotated-socket-token' });
  await frame(pairing.authToken, { type: 'ip_changed', newIp: 'new-socket.local' });
  check('frame signed with rotated token reaches handler with current identity', received.length === 1 && received[0].source.authToken === 'rotated-socket-token');
  await frame(socketPairing.authToken, { type: 'pairing_invalidated' });
  check('old token cannot authenticate a socket frame after rotation', received.length === 1);
  socket.disconnect();

  console.log('\n[13] Delayed handshake from a replaced socket');
  let delayRead = false, startRead, releaseRead;
  const readStarted = new Promise(resolve => { startRead = resolve; });
  const readGate = new Promise(resolve => { releaseRead = resolve; });
  const raceSocket = new mod.PhoneSocket(async () => {
    if (delayRead) { delayRead = false; const captured = pairing; startRead(); await readGate; return captured; }
    return pairing;
  }, () => {}, () => {}, async () => true);
  await raceSocket.connect();
  const oldSocket = globalThis.testSocket;
  const { sig: oldSig, ts: oldTs } = await mod.signWsMessage(pairing.authToken, { type: 'auth_ok' });
  delayRead = true;
  const oldHandshake = oldSocket.onmessage({ data: JSON.stringify({ payload: { type: 'auth_ok' }, sig: oldSig, ts: oldTs }) });
  await readStarted;
  await raceSocket.reconnect();
  const newSocket = globalThis.testSocket;
  releaseRead();
  await oldHandshake;
  check('old auth_ok cannot authenticate the replacement socket', raceSocket.state === 'connecting' && oldSocket !== newSocket);
  const freshAuth = await mod.signWsMessage(pairing.authToken, { type: 'auth_ok' });
  await newSocket.onmessage({ data: JSON.stringify({ payload: { type: 'auth_ok' }, ...freshAuth }) });
  check('replacement socket authenticates only with its own handshake', raceSocket.state === 'connected');
  raceSocket.disconnect();

  console.log('\n[14] Stale rate limit and popup recovery');
  let startRate, releaseRate;
  const rateStarted = new Promise(resolve => { startRate = resolve; });
  const rateGate = new Promise(resolve => { releaseRate = resolve; });
  respond = async url => {
    if (url.endsWith('/api/plays')) { startRate(); await rateGate; return new Response('rate_limited', { status: 429, headers: { 'Retry-After': '3600' } }); }
    return Response.json({ ok: true });
  };
  const oldRate = sync();
  await rateStarted;
  const recoveredFrom = pairing;
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'seventh.local', phonePort: 8765, authToken: 'seventh', pairedAt: recoveredFrom.pairedAt });
  releaseRate();
  check('old 429 does not impose cooldown on replacement', await oldRate === 'rate_limited' && mod.getSyncStatus(1).rateLimitedUntil === null);
  check('old popup recovery cannot overwrite replacement even with same pairedAt', await mod.updateRecoveredAddress(recoveredFrom.generation, recoveredFrom.authToken, 'stale.local') === null && pairing.phoneIp === 'seventh.local');
  const beforeRotation = pairing;
  await globalThis.tempoSmokeStorage.updatePairingIfCurrent(pairing, { authToken: 'seventh-rotated' });
  check('popup recovery cannot overwrite a rotated token', await mod.updateRecoveredAddress(beforeRotation.generation, beforeRotation.authToken, 'stale.local') === null && pairing.authToken === 'seventh-rotated');
  check('current popup recovery updates only address', (await mod.updateRecoveredAddress(pairing.generation, pairing.authToken, 'current.local'))?.authToken === 'seventh-rotated' && pairing.phoneIp === 'current.local');
  respond = async () => Response.json({ ok: true });
  check('replacement can immediately sync after stale 429', await sync() === 1);
  plays.push({ id: count + 6, sessionId: 'rate-current', status: 'queued' });
  respond = async url => url.endsWith('/api/plays')
    ? new Response('rate_limited', { status: 429, headers: { 'Retry-After': '3600' } })
    : Response.json({ ok: true });
  check('current pairing still receives a cooldown', await sync() === 'rate_limited' && mod.getSyncStatus(1).rateLimitedUntil > Date.now());
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'eighth.local', phonePort: 8765, authToken: 'eighth', pairedAt: pairing.pairedAt });
  respond = async () => Response.json({ ok: true });
  check('completed old cooldown does not carry over to a later re-pair', await sync() === 1);

  console.log('\n[15] Stale 401 does not refresh the replacement pairing');
  plays.push({ id: count + 7, sessionId: 'auth-race', status: 'queued' });
  let startAuth, releaseAuth;
  const authStarted = new Promise(resolve => { startAuth = resolve; });
  const authGate = new Promise(resolve => { releaseAuth = resolve; });
  refreshRequests.length = 0;
  respond = async url => {
    if (url.endsWith('/api/plays')) { startAuth(); await authGate; return new Response('unauthorized', { status: 401 }); }
    return Response.json({ ok: true });
  };
  const staleAuth = sync();
  await authStarted;
  await globalThis.tempoSmokeStorage.savePairing({ phoneIp: 'ninth.local', phonePort: 8765, authToken: 'ninth', pairedAt: 'ninth' });
  releaseAuth();
  check('old 401 cannot refresh replacement credentials', await staleAuth === 'auth' && refreshRequests.length === 0 && pairing.authToken === 'ninth' && plays.at(-1).status === 'queued');
  respond = async url => {
    if (url.endsWith('/api/plays')) return new Response('unauthorized', { status: 401 });
    return Response.json({ ok: true });
  };
  check('current 401 still refreshes its own credentials', await sync() === 'auth' && refreshRequests.length === 1 && pairing.authToken === mac('ninth', 'tempo-token-rotation-v1'));


  const verifiedFetch = globalThis.fetch;
  const beforeForgery = pairing.authToken;
  respond = async () => Response.json({ ok: true });
  let attempts = 0;
  globalThis.fetch = async (url, options) => {
    if (!url.endsWith('/api/plays')) return verifiedFetch(url, options);
    const forged = { ok: true, next_token: 'unverified', request_nonce: 'different-request' };
    if (++attempts === 1) return Response.json({ ...forged, request_nonce: options.headers['X-Tempo-Nonce'] });
    return new Response(await mod.encryptBody(JSON.stringify(forged), beforeForgery));
  };
  await sync();
  check('plaintext and mismatched encrypted replies leave the batch and token intact',
    attempts > 1 && pairing.authToken === beforeForgery && plays.at(-1).status === 'queued');
  globalThis.fetch = verifiedFetch;
}

console.log('\n[16] Real storage serializes pairing changes with guarded work');
{
  const storageOut = join(dir, 'storage.mjs');
  await esbuild.build({ entryPoints: ['./src/background/storage.ts'], bundle: true, format: 'esm', platform: 'node', outfile: storageOut, logLevel: 'silent' });
  const actual = await import(pathToFileURL(storageOut).href);
  const local = {};
  const session = {};
  const area = data => ({
    get: (key, callback) => { const result = { [key]: data[key] }; if (callback) callback(result); else return Promise.resolve(result); },
    set: (values, callback) => { Object.assign(data, values); if (callback) callback(); else return Promise.resolve(); },
    remove: (key, callback) => { delete data[key]; if (callback) callback(); else return Promise.resolve(); },
  });
  globalThis.chrome.storage = { local: area(local), session: area(session), onChanged: { addListener() {} } };
  const a = { phoneIp: 'a', phonePort: 8765, authToken: 'a', pairedAt: 'a', generation: 'a', deviceName: 'A' };
  const b = { ...a, phoneIp: 'b', authToken: 'b', pairedAt: 'b', generation: 'b' };
  local.pairing = { authToken: 'exposed', generation: 'old' };
  session.authToken = 'exposed';
  const prior = await import(pathToFileURL(storageOut).href + '?legacy');
  check('legacy bearer pairing is retired', await prior.getPairing() === null && !local.pairing && !session.authToken);
  local.pairing = { phoneIp: 'legacy', phonePort: 8765, authToken: 'legacy', pairedAt: null };
  const localSet = globalThis.chrome.storage.local.set;
  local.pairing.proofVersion = 1;
  globalThis.chrome.storage.local.set = async () => { throw new Error('migration write failed'); };
  let timer;
  const failure = await Promise.race([
    actual.getPairing().then(() => 'resolved', error => error.message),
    new Promise(resolve => { timer = setTimeout(() => resolve('timed out'), 1000); }),
  ]);
  clearTimeout(timer);
  check('migration write failure rejects rather than hanging pairing storage', failure === 'migration write failed');
  globalThis.chrome.storage.local.set = localSet;
  const legacy = await actual.getPairing();
  check('legacy pairing receives a persisted generation', !!legacy.generation && local.pairing.generation === legacy.generation);
  await actual.savePairing(a);
  let start, release;
  const started = new Promise(resolve => { start = resolve; });
  const gate = new Promise(resolve => { release = resolve; });
  const guarded = actual.withCurrentPairing(a, async () => { start(); await gate; return true; });
  await started;
  let saved = false;
  const save = actual.savePairing(b).then(() => { saved = true; });
  await Promise.resolve();
  check('real storage waits for guarded mutation before re-pairing', !saved);
  release();
  await guarded;
  await save;
  check('real storage rejects updates and removals from the old identity',
    await actual.updatePairingIfCurrent(a, { authToken: 'stale' }) === null &&
    await actual.withCurrentPairing(a, async (_current, actions) => { await actions.remove(); return true; }) === null &&
    (await actual.getPairing()).authToken === 'b');
}

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail > 0 ? 1 : 0);
