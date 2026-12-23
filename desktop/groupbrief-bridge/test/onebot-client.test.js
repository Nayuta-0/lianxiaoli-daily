import test from 'node:test';
import assert from 'node:assert/strict';
import net from 'node:net';
import { WebSocketServer, WebSocket } from 'ws';
import { OneBotClient } from '../src/onebot/client.js';

function freePort() {
  return new Promise((resolve, reject) => {
    const server = net.createServer();
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      server.close(() => resolve(port));
    });
  });
}

test('authenticates, correlates echo responses, and emits pushed events', async () => {
  const server = new WebSocketServer({ port: 0, host: '127.0.0.1' });
  await new Promise((resolve) => server.once('listening', resolve));
  let seenUrl = '';
  server.on('connection', (socket, request) => {
    seenUrl = request.url;
    socket.send(JSON.stringify({ post_type: 'meta_event', meta_event_type: 'lifecycle' }));
    socket.on('message', (raw) => {
      const request = JSON.parse(String(raw));
      socket.send(JSON.stringify({
        echo: request.echo,
        status: 'ok',
        retcode: 0,
        data: [{ group_id: 1, group_name: '测试群' }],
      }));
    });
  });

  const client = new OneBotClient({
    url: `ws://127.0.0.1:${server.address().port}`,
    token: 'test-token',
    WebSocketImpl: WebSocket,
  });
  const pushed = new Promise((resolve) => client.onEvent(resolve));
  await client.start();
  const pushedEvent = await pushed;
  const result = await client.call('get_group_list');

  assert.equal(pushedEvent.post_type, 'meta_event');
  assert.equal(result[0].group_name, '测试群');
  assert.match(seenUrl, /access_token=test-token/);
  assert.equal(client.ready, true);

  client.stop();
  await new Promise((resolve) => server.close(resolve));
});

test('rejects failed and timed-out RPC requests', async () => {
  const server = new WebSocketServer({ port: 0, host: '127.0.0.1' });
  await new Promise((resolve) => server.once('listening', resolve));
  server.on('connection', (socket) => {
    socket.on('message', (raw) => {
      const request = JSON.parse(String(raw));
      if (request.action === 'fail') {
        socket.send(JSON.stringify({ echo: request.echo, status: 'failed', retcode: 1400, message: 'bad request' }));
      }
    });
  });
  const client = new OneBotClient({
    url: `ws://127.0.0.1:${server.address().port}`,
    token: 'secret',
    WebSocketImpl: WebSocket,
  });
  await client.start();
  await assert.rejects(client.call('fail'), /bad request/);
  await assert.rejects(client.call('silent', {}, 50), /超时/);
  assert.doesNotMatch(String(await client.call('fail').catch((error) => error.message)), /secret/);
  client.stop();
  await new Promise((resolve) => server.close(resolve));
});

test('start resolves after an initial connection failure and later reconnect', async () => {
  const port = await freePort();
  const client = new OneBotClient({
    url: `ws://127.0.0.1:${port}`,
    token: 'token',
    reconnectMs: 20,
    WebSocketImpl: WebSocket,
  });
  const started = client.start();
  await new Promise((resolve) => setTimeout(resolve, 50));
  const server = new WebSocketServer({ port, host: '127.0.0.1' });
  await started;
  assert.equal(client.ready, true);
  client.stop();
  await new Promise((resolve) => server.close(resolve));
});
