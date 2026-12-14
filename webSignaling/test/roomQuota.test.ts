import { expect, it } from 'vitest';
import {
  allowRoomMessage,
  allowSocketMessage,
  emptyUsage,
  TOTAL_BYTE_ROOM_LIMIT,
  TOTAL_FRAME_ROOM_LIMIT,
} from '../src/roomQuota';

it('caps presence traffic per socket and resets at the next window', () => {
  const socket = emptyUsage();
  for (let i = 0; i < 30; i++) expect(allowSocketMessage(socket, 100, null)).toBe(true);
  expect(allowSocketMessage(socket, 100, null)).toBe(false);
  expect(allowSocketMessage(socket, 10_000, null)).toBe(true);
});

it('limits burst transfer byte volume and frame count per 1-second window', () => {
  const socket = emptyUsage();
  const room = emptyUsage();
  expect(allowSocketMessage(socket, 1_000, 16 * 1024 ** 2)).toBe(true);
  expect(allowSocketMessage(socket, 1_000, 1)).toBe(false);
  expect(allowRoomMessage(room, 1_000, 32 * 1024 ** 2)).toBe(true);
  expect(allowRoomMessage(room, 1_000, 1)).toBe(false);

  const frameSocket = emptyUsage();
  for (let i = 0; i < 384; i++) expect(allowSocketMessage(frameSocket, 2_000, 1)).toBe(true);
  expect(allowSocketMessage(frameSocket, 2_000, 1)).toBe(false);
  expect(allowSocketMessage(frameSocket, 3_000, 1)).toBe(true);
});

it('limits sustained 60-second transfer volume and cumulative room cap', () => {
  const room = emptyUsage();
  // 2 seconds * 32 MiB/s = 64 MiB (hits cumulative 64 MiB room cap)
  expect(allowRoomMessage(room, 60_000, 32 * 1024 ** 2)).toBe(true);
  expect(allowRoomMessage(room, 61_000, 32 * 1024 ** 2)).toBe(true);
  expect(room.totalBytes).toBe(TOTAL_BYTE_ROOM_LIMIT);
  // Even in a brand-new minute, cumulative cap stays enforced
  expect(allowRoomMessage(room, 180_000, 1)).toBe(false);

  const frameRoom = emptyUsage(0, TOTAL_FRAME_ROOM_LIMIT);
  expect(allowRoomMessage(frameRoom, 240_000, 1)).toBe(false);
});
