import { expect, it } from 'vitest';
import { PrivateRelayCipher, parsePrivateInvite } from '../src/lib/webrtc/privateRelay';

const pairId = '00000000-0000-0000-0000-000000000001';
const key = 'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA';
const hostId = 'h' + '01'.repeat(16);
const guestId = 'g' + '02'.repeat(16);

it('agrees with Kotlin on the v2 frame and rejects a duplicate sequence', async () => {
  const host = new PrivateRelayCipher({ pairId, key, token: '', host: true }, hostId);
  const guest = new PrivateRelayCipher({ pairId, key, token: '', host: false }, guestId);
  const payload = new TextEncoder().encode('Sendrift v2');
  const packet = await host.seal(guestId, payload);

  expect(Array.from(packet, (byte) => byte.toString(16).padStart(2, '0')).join(''))
    .toBe('02000000004cca9509899fc461fcfe5a1fb1bbfee4b6c4c3962363362958ff98');
  expect(await guest.open(hostId, packet)).toEqual(payload);
  await expect(guest.open(hostId, packet)).rejects.toThrow('Unexpected private relay sequence.');
});

it('preserves the case of invite credentials and rejects short tokens', () => {
  const token = 'a' + key.slice(1);
  expect(parsePrivateInvite(`https://sendrift.pages.dev/app/#invite=SD2.${pairId}.${token}.${key}`))
    .toEqual({ pairId, key, token, host: false });
  expect(parsePrivateInvite(`SD2.${pairId}.ABC123.${key}`)).toBeNull();
});
