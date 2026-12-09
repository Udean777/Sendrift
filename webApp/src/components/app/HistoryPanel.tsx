import { useState } from 'react';
import { type TransferHistoryRecord, type TransferRecordStatus, formatBytes } from '../../lib/transfer/models';
import { Icon } from './WorkspaceUI';

interface HistoryPanelProps {
  records: TransferHistoryRecord[];
  onDeleteRecord: (id: string) => void;
  onClearAll: () => void;
}

const statuses = [
  { value: 'COMPLETED', label: 'Completed', tone: 'sr-good' },
  { value: 'DECLINED', label: 'Declined', tone: 'sr-warning' },
  { value: 'FAILED', label: 'Failed', tone: 'sr-danger' },
  { value: 'CANCELLED', label: 'Cancelled', tone: 'sr-badge-neutral' },
] as const;

function recordDate(value: number) {
  const date = new Date(value);
  const today = new Date();
  const yesterday = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 1);
  if (date.toDateString() === today.toDateString()) {
    return `Today, ${new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' }).format(date)}`;
  }
  if (date.toDateString() === yesterday.toDateString()) return 'Yesterday';
  return new Intl.DateTimeFormat(undefined, {
    month: 'short', day: 'numeric', ...(date.getFullYear() !== today.getFullYear() && { year: 'numeric' }),
  }).format(date);
}

export function HistoryPanel({ records, onDeleteRecord, onClearAll }: HistoryPanelProps) {
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<TransferRecordStatus | 'ALL'>('ALL');
  const [direction, setDirection] = useState<'ALL' | 'SENT' | 'RECEIVED'>('ALL');
  const search = query.trim().toLowerCase();
  const filtered = records.filter((record) =>
    (filter === 'ALL' || filter === record.status)
    && (direction === 'ALL' || direction === record.direction)
    && `${record.summary} ${record.peerName} ${record.peerOs}`.toLowerCase().includes(search));

  return (
    <section className="sr-history" aria-label="Transfer history">
      <div className="sr-history-toolbar">
        <div className="sr-search">
          <label htmlFor="sr-history-search" className="sr-only">Search transfer history</label>
          <Icon name="search" />
          <input
            id="sr-history-search"
            type="search"
            value={query}
            placeholder="Search files, links, or devices"
            onChange={(event) => setQuery(event.target.value)}
          />
        </div>
        <div className="sr-history-toolbar-controls">
          <div className="sr-filter-list" role="group" aria-label="Filter by outcome">
            <button type="button" className="sr-chip" aria-pressed={filter === 'ALL'} onClick={() => setFilter('ALL')}>All</button>
            {statuses.filter(({ value }) => value !== 'CANCELLED' || records.some((record) => record.status === value)).map(({ value, label }) => (
              <button type="button" key={value} className="sr-chip" aria-pressed={filter === value} onClick={() => setFilter(value)}>{label}</button>
            ))}
          </div>
          {records.length > 0 && (
            <div className="sr-inline sr-history-actions">
              <label htmlFor="sr-history-direction" className="sr-only">Filter by direction</label>
              <select
                id="sr-history-direction"
                className="sr-history-select"
                value={direction}
                onChange={(event) => {
                  const value = event.target.value;
                  setDirection(value === 'SENT' || value === 'RECEIVED' ? value : 'ALL');
                }}
              >
                <option value="ALL">All directions</option>
                <option value="SENT">Sent</option>
                <option value="RECEIVED">Received</option>
              </select>
              <button type="button" className="sr-pill-action sr-pill-danger" onClick={onClearAll}>
                Clear all
              </button>
            </div>
          )}
        </div>
      </div>

      <div className="sr-between sr-history-summary">
        <span className="sr-label">
          {filtered.length} {filtered.length === 1 ? 'transfer' : 'transfers'}
          {filtered.length !== records.length ? ` of ${records.length}` : ''}
        </span>
        <span className="sr-label sr-muted">Stored locally in this browser</span>
      </div>

      {filtered.length ? (
        <ul className="sr-history-list" aria-label="Past transfers">
          {filtered.map((record) => {
            const status = statuses.find(({ value }) => value === record.status);
            const incoming = record.direction === 'RECEIVED';
            const icon = record.status === 'FAILED' ? 'error' : incoming ? 'download' : 'upload';
            const tone = record.status === 'FAILED' ? 'sr-danger' : incoming && record.status === 'COMPLETED' ? 'sr-accent-fill' : 'sr-badge-neutral';
            return (
              <li key={record.id} className="sr-card sr-history-record">
                <div className="sr-history-heading">
                  <div className="sr-inline sr-gap-md">
                    <span className={`sr-avatar ${tone}`}><Icon name={icon} /></span>
                    <div className="sr-column">
                      <h3 className="sr-heading-label sr-truncate" title={record.summary}>{record.summary}</h3>
                      <p className="sr-label sr-muted sr-truncate">{incoming ? 'From' : 'To'} {record.peerName} · {record.peerOs}</p>
                    </div>
                  </div>
                  <span className={`sr-badge ${status?.tone ?? 'sr-badge-neutral'}`}>{status?.label ?? record.status}</span>
                </div>
                <div className="sr-between sr-history-meta sr-metric sr-muted">
                  <span>{formatBytes(record.totalBytes)} · {record.itemCount} {record.itemCount === 1 ? 'item' : 'items'}</span>
                  <div className="sr-inline">
                    <time dateTime={new Date(record.timestampMs).toISOString()}>{recordDate(record.timestampMs)}</time>
                    <button
                      type="button"
                      className="sr-history-delete"
                      aria-label={`Delete ${record.summary}`}
                      onClick={() => onDeleteRecord(record.id)}
                    >
                      <Icon name="close" size={14} />
                    </button>
                  </div>
                </div>
              </li>
            );
          })}
        </ul>
      ) : (
        <div className="sr-card sr-empty">
          <p className="sr-heading-label">{records.length ? 'No matching transfers' : 'No transfers yet'}</p>
          <p className="sr-small sr-muted">{records.length ? 'Try a different search or filter.' : 'Transfer outcomes appear here automatically.'}</p>
        </div>
      )}
    </section>
  );
}
