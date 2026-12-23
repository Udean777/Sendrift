import { env } from 'cloudflare:workers';
import { createExecutionContext } from 'cloudflare:test';
import { expect, it } from 'vitest';
import worker, { type Env } from '../src/index';
import type { ServerMessage } from '../src/protocol';

function waitForMessage<T extends ServerMessage['type']>(socket: WebSocket, type: T) {
  return new Promise<Extract<ServerMessage, { type: T }>>((resolve) => {
    function receive(event: MessageEvent) {
      if (typeof event.data !== 'string') return;
      const message = JSON.parse(event.data) as ServerMessage;
      if (message.type !== type) return;
      socket.removeEventListener('message', receive);
      resolve(message as Extract<ServerMessage, { type: T }>);
    }
    socket.addEventListener('message', receive);
  });
}

async function join(clientInstance: string) {
  const url = new URL('https://signaling.example/ws');
  url.searchParams.set('name', 'Web (MACOS)');
  url.searchParams.set('clientInstance', clientInstance);
  const response = await worker.fetch(new Request(url, {
    headers: {
      Origin: 'https://sendrift.pages.dev',
      'CF-Connecting-IP': '192.0.2.10',
      Upgrade: 'websocket',
    },
  }), env as unknown as Env, createExecutionContext());

  expect(response.status).toBe(101);
  const socket = response.webSocket!;
  const welcome = waitForMessage(socket, 'welcome');
  const peers = waitForMessage(socket, 'peers');
  socket.accept();
  return { socket, welcome: await welcome, peers: (await peers).peers };
}

it('replaces a stale connection while retaining a separate client with the same name', async () => {
  const instance = '01'.repeat(16);
  const previous = await join(instance);
  const observer = await join('02'.repeat(16));
  try {
    expect(observer.peers.map((peer) => peer.peerId)).toEqual([previous.welcome.peerId]);
    expect(observer.peers[0]).not.toHaveProperty('clientInstance');
    expect(observer.peers[0]).not.toHaveProperty('roomId');
    expect(observer.peers[0]).not.toHaveProperty('roomMode');
    expect(observer.peers[0]).not.toHaveProperty('lastSeenAtMs');
    const closed = new Promise<number>((resolve) => {
      previous.socket.addEventListener('close', (event) => resolve(event.code), { once: true });
    });
    const left = waitForMessage(observer.socket, 'peer-left');
    const joined = waitForMessage(observer.socket, 'peer-joined');
    const replacement = await join(instance);
    try {
      expect(replacement.peers.map((peer) => peer.peerId)).toEqual([observer.welcome.peerId]);
      expect(await closed).toBe(4001);
      expect((await left).peerId).toBe(previous.welcome.peerId);
      expect((await joined).peer.peerId).toBe(replacement.welcome.peerId);
    } finally {
      replacement.socket.close(1000);
    }
  } finally {
    previous.socket.close(1000);
    observer.socket.close(1000);
  }
});
