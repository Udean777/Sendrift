export type IpFamily = 'ipv4' | 'ipv6' | 'unknown';

export function discoveryNetwork(rawIp: string | null): {
  family: IpFamily;
  key: string | null;
} {
  const ip = rawIp?.trim() ?? '';
  if (ip.includes(':') && /^[0-9a-f:.]+$/i.test(ip)) {
    // The URL parser validates IPv6 and canonicalizes embedded IPv4 to hex.
    let address: string;
    try {
      address = new URL(`http://[${ip}]/`).hostname.slice(1, -1);
    } catch {
      return { family: 'unknown', key: null };
    }

    const [head, tail] = address.split('::');
    const groups = head ? head.split(':') : [];
    if (tail !== undefined) {
      const suffix = tail ? tail.split(':') : [];
      groups.push(...Array<string>(8 - groups.length - suffix.length).fill('0'), ...suffix);
    }

    if (groups.slice(0, 5).every((group) => group === '0') && groups[5] === 'ffff') {
      const high = Number.parseInt(groups[6], 16);
      const low = Number.parseInt(groups[7], 16);
      return { family: 'ipv4', key: [high >> 8, high & 255, low >> 8, low & 255].join('.') };
    }
    return { family: 'ipv6', key: `${groups.slice(0, 4).join(':')}::/64` };
  }

  const octets = ip.split('.');
  if (octets.length === 4 && octets.every((octet) => /^(0|[1-9][0-9]{0,2})$/.test(octet) && Number(octet) <= 255)) {
    return { family: 'ipv4', key: ip };
  }
  return { family: 'unknown', key: null };
}
