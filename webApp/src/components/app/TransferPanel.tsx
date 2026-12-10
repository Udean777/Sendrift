import { useState } from 'react';
import {
  type TransferHistoryRecord,
  type TransferSession,
  type TransferState,
  computeItemProgress,
  formatBytes,
} from '../../lib/transfer/models';
import { deviceIcon, Icon, transportLabel } from './WorkspaceUI';

interface TransferPanelProps {
  state: TransferState;
  recent: TransferHistoryRecord | undefined;
  recentRecords?: TransferHistoryRecord[];
  inline?: boolean;
  onCancel: () => void;
  onReset: () => void;
  onNavigateDevices: () => void;
  onNavigateHistory?: () => void;
}

function transferTotals(session: TransferSession, completed = false) {
  const total = session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
  const transferred = completed ? total : session.items.reduce((sum, item) => sum + item.bytesTransferred, 0);
  const percent = completed ? 100 : total > 0 ? Math.round(Math.min(1, transferred / total) * 100) : 0;
  return { percent, amount: `${formatBytes(transferred)} / ${formatBytes(total)}` };
}

function ProgressTrack({ percent }: { percent: number }) {
  return (
    <div className="sr-progress" role="progressbar" aria-label="Overall transfer progress"
      aria-valuemin={0} aria-valuemax={100} aria-valuenow={percent}>
      <div style={{ transform: `scaleX(${percent / 100})` }} />
    </div>
  );
}

export function TransferStrip({ state, onOpen }: { state: TransferState; onOpen: () => void }) {
  const active = state.kind === 'Transferring';
  const totals = active ? transferTotals(state.session) : null;
  return (
    <button type="button" className="sr-transfer-strip" onClick={onOpen}>
      <span className="sr-between">
        <span className="sr-inline">
          <Icon name={active && state.session.isIncoming ? 'download' : 'upload'} size={20} />
          <span className="sr-column">
            <span className="sr-heading-label sr-truncate">{active
              ? `${state.session.isIncoming ? 'Receiving from' : 'Sending to'} ${state.session.peer.name}`
              : 'No active transfer'}</span>
            <span className="sr-metric">{active
              ? `${totals?.amount} · ${formatBytes(state.throughputBytesPerSecond)}/s` : 'View transfers'}</span>
          </span>
        </span>
        {totals && <span className="sr-headline sr-numbers">{totals.percent}%</span>}
        {!totals && <Icon name="arrow_outward" />}
      </span>
      {totals && <span className="sr-progress" aria-hidden="true"><span style={{ transform: `scaleX(${totals.percent / 100})` }} /></span>}
    </button>
  );
}

function compactRecordTime(timestampMs: number) {
  const date = new Date(timestampMs);
  const today = new Date();
  if (date.toDateString() === today.toDateString()) {
    return new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' }).format(date);
  }
  return new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' }).format(date);
}

export function TransferPanel({
  state, recent, recentRecords = [], inline = false, onCancel, onReset, onNavigateDevices, onNavigateHistory,
}: TransferPanelProps) {
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const copyText = async (id: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedId(id);
      window.setTimeout(() => setCopiedId((current) => current === id ? null : current), 2000);
    } catch {
      // Text remains selectable when clipboard access is unavailable.
    }
  };

  const completed = state.kind === 'Completed';
  const transferring = state.kind === 'Transferring';
  const session = completed || transferring ? state.session : null;
  const totals = session ? transferTotals(session, completed) : null;
  const visibleRecent = recentRecords
    .filter((item) => !completed || item.sessionId !== state.session.sessionId)
    .slice(0, 5);

  return (
    <div className={`sr-stack ${inline ? 'sr-transfer-inline' : 'sr-transfer-page'}`}>
      <section className="sr-section" aria-labelledby={inline ? 'inline-transfer-heading' : 'active-transfer-heading'}>
        <div className="sr-between">
          <h2 id={inline ? 'inline-transfer-heading' : 'active-transfer-heading'} className={inline ? 'sr-section-heading' : 'sr-title'}>
            {completed ? 'Transfer complete' : inline ? 'Active transfers' : 'Active transfer'}
          </h2>
          {session && <span className="sr-badge sr-good sr-panel-enter">{transportLabel(session.peer)}{session.peer.transport !== 'relay' && ' · P2P'}</span>}
        </div>
        {session && totals ? (
          <article className="sr-card sr-transfer-card">
            <header className="sr-history-heading">
              <div className="sr-inline sr-gap-md">
                <span className="sr-avatar sr-active-avatar sr-accent-fill"><Icon name={deviceIcon(session.peer.os)} size={20} /></span>
                <div className="sr-column">
                  <h3 className="sr-title">{completed
                    ? session.isIncoming ? 'Received from' : 'Sent to'
                    : session.isIncoming ? 'Receiving from' : 'Sending to'} {session.peer.name}</h3>
                  <p className="sr-label sr-muted">{session.items.length} {session.items.length === 1 ? 'item' : 'items'} · {session.peer.os}</p>
                </div>
              </div>
              <span className="sr-headline sr-accent sr-numbers">{totals.percent}%</span>
            </header>
            <div className="sr-section">
              <ProgressTrack percent={totals.percent} />
              <dl className="sr-metrics">
                <div><dt>Transferred</dt><dd>{totals.amount}</dd></div>
                <div>
                  <dt>{transferring ? 'Speed' : 'Duration'}</dt>
                  <dd>{transferring ? `${formatBytes(state.throughputBytesPerSecond)}/s`
                    : completed ? `${(state.durationMs / 1000).toFixed(1)}s` : ''}</dd>
                </div>
              </dl>
            </div>
            <div className="sr-section sr-transfer-items">
              <h3 className="sr-label sr-muted">Files in this transfer</h3>
              <ul className="sr-section">
                {session.items.map((item) => {
                  const progress = computeItemProgress(item);
                  const done = completed || progress >= 1;
                  const moving = !done && progress > 0;
                  const text = completed ? item.textContent : undefined;
                  return (
                    <li key={item.id} className="sr-transfer-item" data-moving={moving}>
                      <div className="sr-between">
                        <div className="sr-inline">
                          <span className={done ? 'sr-sage' : moving ? 'sr-accent' : 'sr-muted'}>
                            <Icon name={done ? 'check_circle' : moving ? 'downloading' : 'schedule'} />
                          </span>
                          <div className="sr-column">
                            <span className="sr-text-label sr-truncate" title={item.fileName}>{item.fileName}</span>
                            <span className="sr-metric sr-muted">{moving && `${formatBytes(item.bytesTransferred)} / `}{formatBytes(item.sizeBytes)}</span>
                          </div>
                        </div>
                        {moving ? <span className="sr-metric sr-accent">{Math.round(progress * 100)}%</span> :
                          <span className={`sr-badge ${done ? 'sr-good' : 'sr-badge-neutral'}`}>{done ? 'Done' : 'Queued'}</span>}
                      </div>
                      {completed && item.blobUrl && <a className="sr-button" href={item.blobUrl} download={item.fileName}>Save file</a>}
                      {text && (
                        <div className="sr-section sr-received-text">
                          <pre>{text}</pre>
                          <div className="sr-inline">
                            <button type="button" className="sr-button" onClick={() => void copyText(item.id, text)}>
                              {copiedId === item.id ? 'Copied' : 'Copy text'}
                            </button>
                            {item.kind === 'LINK' && /^https?:\/\//i.test(text) &&
                              <a className="sr-button sr-primary" href={text} target="_blank" rel="noopener noreferrer">Open link</a>}
                          </div>
                        </div>
                      )}
                    </li>
                  );
                })}
              </ul>
            </div>
            <footer className="sr-transfer-actions">
              {transferring ? (
                <>
                  <button type="button" className="sr-button" disabled title="This transfer cannot be paused">
                    <Icon name="pause" />Pause
                  </button>
                  <button type="button" className="sr-button sr-danger" onClick={onCancel}><Icon name="close" />Cancel</button>
                </>
              ) : <button type="button" className="sr-button sr-primary" onClick={onReset}>Done</button>}
            </footer>
          </article>
        ) : (
          <div className="sr-card sr-empty">
            {state.kind === 'Error' ? (
              <div role="alert" className="sr-section" style={{ justifyItems: 'center' }}>
                <p className="sr-heading-label sr-accent sr-inline">
                  <Icon name="error" size={16} />
                  Transfer interrupted
                </p>
                <p className="sr-small sr-muted">{state.message}</p>
                <button type="button" className="sr-button" onClick={onReset}>Back to ready</button>
              </div>
            ) : <>
              <p className="sr-heading-label">No active transfer</p>
              <p className="sr-small sr-muted">
                {inline
                  ? 'Pick a nearby device and drop files or choose an option from the send tray.'
                  : 'Pick a nearby device to send files, notes or links.'}
              </p>
              {!inline && <button type="button" className="sr-button" onClick={onNavigateDevices}>Browse devices</button>}
            </>}
          </div>
        )}
      </section>
      {inline ? (
        <section className="sr-section sr-recent-panel" aria-labelledby="inline-recent-heading">
          <div className="sr-between">
            <h2 id="inline-recent-heading" className="sr-section-heading">Recent transfers</h2>
            {onNavigateHistory && (
              <button type="button" className="sr-text-button" onClick={onNavigateHistory}>
                View all{recentRecords.length > 0 ? ` (${recentRecords.length})` : ''}
              </button>
            )}
          </div>
          {visibleRecent.length > 0 ? (
            <ul className="sr-card sr-recent-list" aria-label="Recent transfers">
              {visibleRecent.map((record) => {
                const incoming = record.direction === 'RECEIVED';
                const statusTone = record.status === 'COMPLETED'
                  ? 'sr-good'
                  : record.status === 'FAILED'
                    ? 'sr-danger'
                    : record.status === 'DECLINED'
                      ? 'sr-warning'
                      : 'sr-badge-neutral';
                const statusLabel = record.status === 'COMPLETED'
                  ? 'Completed'
                  : record.status === 'FAILED'
                    ? 'Failed'
                    : record.status === 'DECLINED'
                      ? 'Declined'
                      : 'Cancelled';
                const icon = record.status === 'FAILED' ? 'error' : incoming ? 'download' : 'upload';
                const avatarTone = record.status === 'FAILED'
                  ? 'sr-danger'
                  : incoming && record.status === 'COMPLETED'
                    ? 'sr-accent-fill'
                    : 'sr-badge-neutral';
                return (
                  <li key={record.id} className="sr-recent-row">
                    <span className={`sr-avatar sr-recent-avatar ${avatarTone}`}><Icon name={icon} size={15} /></span>
                    <div className="sr-column sr-recent-info">
                      <span className="sr-text-label sr-truncate" title={record.summary}>{record.summary}</span>
                      <span className="sr-label sr-muted sr-truncate">
                        {incoming ? 'From' : 'To'} {record.peerName} · {formatBytes(record.totalBytes)}
                      </span>
                    </div>
                    <div className="sr-column sr-recent-end">
                      <span className={`sr-badge ${statusTone}`}>{statusLabel}</span>
                      <time className="sr-metric sr-muted" dateTime={new Date(record.timestampMs).toISOString()}>
                        {compactRecordTime(record.timestampMs)}
                      </time>
                    </div>
                  </li>
                );
              })}
            </ul>
          ) : (
            <div className="sr-card sr-empty sr-empty-compact">
              <p className="sr-heading-label">No transfers yet</p>
              <p className="sr-small sr-muted">Completed transfers stay stored locally in this browser.</p>
            </div>
          )}
        </section>
      ) : (
        <section className="sr-section sr-recent-panel" aria-labelledby="recent-transfer-heading">
          <div className="sr-between">
            <h2 id="recent-transfer-heading" className="sr-title">Recent activity</h2>
            {onNavigateHistory && recentRecords.length > 0 && (
              <button type="button" className="sr-text-button" onClick={onNavigateHistory}>
                Open history ({recentRecords.length})
              </button>
            )}
          </div>
          {visibleRecent.length > 0 ? (
            <ul className="sr-card sr-recent-list" aria-label="Recent transfers">
              {visibleRecent.map((record) => {
                const incoming = record.direction === 'RECEIVED';
                const statusTone = record.status === 'COMPLETED'
                  ? 'sr-good'
                  : record.status === 'FAILED'
                    ? 'sr-danger'
                    : record.status === 'DECLINED'
                      ? 'sr-warning'
                      : 'sr-badge-neutral';
                const statusLabel = record.status === 'COMPLETED'
                  ? 'Completed'
                  : record.status === 'FAILED'
                    ? 'Failed'
                    : record.status === 'DECLINED'
                      ? 'Declined'
                      : 'Cancelled';
                const icon = record.status === 'FAILED' ? 'error' : incoming ? 'download' : 'upload';
                const avatarTone = record.status === 'FAILED'
                  ? 'sr-danger'
                  : incoming && record.status === 'COMPLETED'
                    ? 'sr-accent-fill'
                    : 'sr-badge-neutral';
                return (
                  <li key={record.id} className="sr-recent-row">
                    <span className={`sr-avatar sr-recent-avatar ${avatarTone}`}><Icon name={icon} size={15} /></span>
                    <div className="sr-column sr-recent-info">
                      <span className="sr-text-label sr-truncate" title={record.summary}>{record.summary}</span>
                      <span className="sr-label sr-muted sr-truncate">
                        {incoming ? 'From' : 'To'} {record.peerName} · {formatBytes(record.totalBytes)}
                      </span>
                    </div>
                    <div className="sr-column sr-recent-end">
                      <span className={`sr-badge ${statusTone}`}>{statusLabel}</span>
                      <time className="sr-metric sr-muted" dateTime={new Date(record.timestampMs).toISOString()}>
                        {compactRecordTime(record.timestampMs)}
                      </time>
                    </div>
                  </li>
                );
              })}
            </ul>
          ) : recent && (!completed || recent.sessionId !== state.session.sessionId) ? (
            <div className="sr-card sr-recent sr-between">
              <div className="sr-inline sr-gap-md">
                <span className="sr-sage"><Icon name="task_alt" /></span>
                <div className="sr-column">
                  <span className="sr-text-label sr-truncate">{recent.direction === 'RECEIVED' ? 'From' : 'To'} {recent.peerName}</span>
                  <span className="sr-metric sr-muted">{recent.itemCount} {recent.itemCount === 1 ? 'item' : 'items'} · {formatBytes(recent.totalBytes)}</span>
                </div>
              </div>
              <span className="sr-badge sr-good">Completed</span>
            </div>
          ) : (
            <div className="sr-card sr-empty sr-empty-compact">
              <p className="sr-heading-label">No recent transfers</p>
              <p className="sr-small sr-muted">Transfers completed on this device appear here immediately.</p>
            </div>
          )}
        </section>
      )}
    </div>
  );
}
