import { expect, it } from 'vitest';
import { allowRoomMessage, allowSocketMessage, emptyUsage } from '../src/roomQuota';

it('caps presence traffic per socket and resets at the next window', () => {
  const socket = emptyUsage();
  for (let i = 0; i < 60; i++) expect(allowSocketMessage(socket, 100, null)).toBe(true);
  expect(allowSocketMessage(socket, 100, null)).toBe(false);
  expect(allowSocketMessage(socket, 10_000, null)).toBe(true);
});

it('limits both the transfer byte volume and the number of frames', () => {
  const socket = emptyUsage();
  const room = emptyUsage();
  expect(allowSocketMessage(socket, 1_000, 16 * 1024 ** 2)).toBe(true);
  expect(allowSocketMessage(socket, 1_000, 1)).toBe(false);
  expect(allowRoomMessage(room, 1_000, 64 * 1024 ** 2)).toBe(true);
  expect(allowRoomMessage(room, 1_000, 1)).toBe(false);
  for (let i = 0; i < 2048; i++) expect(allowSocketMessage(socket, 2_000, 1)).toBe(true);
  expect(allowSocketMessage(socket, 2_000, 1)).toBe(false);
  expect(allowSocketMessage(socket, 3_000, 1)).toBe(true);
});
