import { DurableObject } from 'cloudflare:workers';
import type { IpFamily } from './discoveryIp';
import type { Env } from './index';

export type ConnectionOutcome = 'connected' | 'rejected' | 'failed';

export class DiscoveryMetrics extends DurableObject<Env> {
  private readonly sql = this.ctx.storage.sql;

  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS connections (
        family TEXT NOT NULL,
        outcome TEXT NOT NULL,
        total INTEGER NOT NULL,
        PRIMARY KEY (family, outcome)
      )
    `);
  }

  record(family: IpFamily, outcome: ConnectionOutcome): void {
    this.sql.exec(`
      INSERT INTO connections (family, outcome, total) VALUES (?, ?, 1)
      ON CONFLICT (family, outcome) DO UPDATE SET total = total + 1
    `, family, outcome);
  }

  counts(): { family: string; outcome: string; total: number }[] {
    return this.sql.exec<{ family: string; outcome: string; total: number }>(
      'SELECT family, outcome, total FROM connections ORDER BY family, outcome',
    ).toArray();
  }
}
