import { motion, useReducedMotion } from 'motion/react';
import { memo, useState } from 'react';
import { type TransferHistoryRecord, type TransferRecordStatus, formatBytes } from '../../../lib/transfer/models';
import { HistoryDetailScreen } from './HistoryDetailScreen';
import { SendriftConfirmModal, SendriftModal } from '../shell/SendriftOverlays';
import { Icon } from '../common/WorkspaceUI';

interface HistoryPanelProps {
  records: TransferHistoryRecord[];
  loading?: boolean;
  onDeleteRecord: (id: string) => void;
  onClearAll: () => void;
}

const statuses = [
  { value: 'COMPLETED', label: 'Completed', tone: 'sr-good' },
  { value: 'DECLINED', label: 'Declined', tone: 'sr-warning' },
  { value: 'FAILED', label: 'Failed', tone: 'sr-danger' },
  { value: 'CANCELLED', label: 'Cancelled', tone: 'sr-badge-neutral' },
] as const;

const timeFormat = new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit' });
const dayFormat = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' });
const yearFormat = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric' });

function recordDate(value: number, today: Date, yesterday: Date) {
  const date = new Date(value);
  if (date.toDateString() === today.toDateString()) return `Today, ${timeFormat.format(date)}`;
  if (date.toDateString() === yesterday.toDateString()) return 'Yesterday';
  return (date.getFullYear() === today.getFullYear() ? dayFormat : yearFormat).format(date);
}

export const HistoryPanel = memo(function HistoryPanel({ records, loading = false, onDeleteRecord, onClearAll }: HistoryPanelProps) {
  const [query, setQuery] = useState('');
  const reduced = useReducedMotion();
  const [filter, setFilter] = useState<TransferRecordStatus | 'ALL'>('ALL');
  const [direction, setDirection] = useState<'ALL' | 'SENT' | 'RECEIVED'>('ALL');
  const [filterSheetOpen, setFilterSheetOpen] = useState(false);
  const [confirmClearOpen, setConfirmClearOpen] = useState(false);
  const [selectedRecord, setSelectedRecord] = useState<TransferHistoryRecord | null>(null);
  const search = query.trim().toLowerCase();
  const activeFilterCount = (filter !== 'ALL' ? 1 : 0) + (direction !== 'ALL' ? 1 : 0);
  const visibleStatuses = statuses.filter(
    ({ value }) => value !== 'CANCELLED' || records.some((record) => record.status === value) || filter === value,
  );

  if (selectedRecord) {
    return (
      <HistoryDetailScreen
        record={selectedRecord}
        onBack={() => setSelectedRecord(null)}
        onDelete={onDeleteRecord}
      />
    );
  }

  const today = new Date();
  const yesterday = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 1);
  const filtered = records.filter((record) =>
    (filter === 'ALL' || filter === record.status)
    && (direction === 'ALL' || direction === record.direction)
    && (!search || `${record.summary} ${record.peerName} ${record.peerOs}`.toLowerCase().includes(search)));

  const animated = !reduced && filtered.length <= 24;
  const HistoryRow = animated ? motion.li : 'li';
  return (
    <section className="sr-history" aria-label="Transfer history">
      <div className="sr-history-toolbar">
        <div className="sr-history-search-row">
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
          <button
            type="button"
            className={`sr-icon-button sr-history-filter-trigger${activeFilterCount > 0 ? ' sr-history-filter-active' : ''}`}
            aria-label={activeFilterCount > 0 ? `Filter history (${activeFilterCount} active)` : 'Filter history'}
            aria-haspopup="dialog"
            aria-expanded={filterSheetOpen}
            onClick={() => setFilterSheetOpen(true)}
          >
            <Icon name="sliders" size={18} />
            {activeFilterCount > 0 && (
              <span className="sr-history-filter-badge sr-numbers" aria-hidden="true">
                {activeFilterCount}
              </span>
            )}
          </button>
        </div>

        {activeFilterCount > 0 && (
          <div className="sr-history-active-filters" aria-label="Active filters">
            {filter !== 'ALL' && (
              <button
                type="button"
                className="sr-active-filter-chip"
                onClick={() => setFilter('ALL')}
              >
                <span>{statuses.find(({ value }) => value === filter)?.label ?? filter}</span>
                <Icon name="close" size={13} />
              </button>
            )}
            {direction !== 'ALL' && (
              <button
                type="button"
                className="sr-active-filter-chip"
                onClick={() => setDirection('ALL')}
              >
                <span>{direction === 'SENT' ? 'Sent' : 'Received'}</span>
                <Icon name="close" size={13} />
              </button>
            )}
          </div>
        )}

        <div className="sr-history-toolbar-controls">
          <div className="sr-filter-list" role="group" aria-label="Filter by outcome">
            <button type="button" className="sr-chip" aria-pressed={filter === 'ALL'} onClick={() => setFilter('ALL')}>All</button>
            {visibleStatuses.map(({ value, label }) => (
              <button type="button" key={value} className="sr-chip" aria-pressed={filter === value} onClick={() => setFilter(value)}>{label}</button>
            ))}
          </div>
          {records.length > 0 && (
            <div className="sr-inline sr-history-actions">
              <label htmlFor="sr-history-direction" className="sr-only">Filter by direction</label>
              <span className="sr-direction-field">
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
              </span>
              <button type="button" className="sr-pill-action sr-pill-danger" onClick={() => setConfirmClearOpen(true)}>
                Clear all
              </button>
            </div>
          )}
        </div>
      </div>

      <div className="sr-between sr-history-summary">
        <h2 className="sr-section-heading">
          {filtered.length} {filtered.length === 1 ? 'transfer' : 'transfers'}
          {filtered.length !== records.length ? ` of ${records.length}` : ''}
        </h2>
        <div className="sr-inline sr-history-summary-end">
          <span className="sr-label sr-muted">History stays in this browser</span>
          {records.length > 0 && (
            <button
              type="button"
              className="sr-history-mobile-clear"
              onClick={() => setConfirmClearOpen(true)}
            >
              Clear all
            </button>
          )}
        </div>
      </div>

      {loading && records.length === 0 ? (
        <div className="sr-card sr-empty" role="status" aria-live="polite">
          <p className="sr-heading-label">Loading history</p>
          <p className="sr-small sr-muted">Reading locally stored transfer records.</p>
        </div>
      ) : filtered.length ? (
        <ul className="sr-history-list" aria-label="Past transfers">
          {filtered.map((record) => {
            const status = statuses.find(({ value }) => value === record.status);
            const incoming = record.direction === 'RECEIVED';
            const summary = record.summary.toLowerCase();
            const isLink = summary.startsWith('link (') || /^https?:\/\//.test(summary);
            const isImage = /\.(png|jpe?g|gif|webp|avif|heic|bmp)(?:\s|$)/i.test(summary);
            const icon =
              record.status === 'FAILED'
                ? 'error'
                : record.folderName
                  ? 'folder_open'
                  : isLink
                    ? 'link'
                    : isImage
                      ? 'image'
                      : incoming
                        ? 'download'
                        : 'upload';
            const tone = record.status === 'FAILED' ? 'sr-danger' : icon === 'image' ? 'sr-good' : icon === 'download' && record.status === 'COMPLETED' ? 'sr-accent-fill' : 'sr-badge-neutral';
            return (
              <HistoryRow
                key={record.id}
                className="sr-card sr-history-record"
                {...(animated ? {
                  layout: 'position' as const,
                  initial: { opacity: 0.6, y: 10 },
                  animate: { opacity: 1, y: 0 },
                  transition: { duration: 0.22 },
                } : {})}
              >
                <div className="sr-history-heading">
                  <button
                    type="button"
                    className="sr-inline sr-gap-md"
                    style={{ background: 'transparent', border: 0, padding: 0, textAlign: 'left', color: 'inherit', cursor: 'pointer', flex: 1, minWidth: 0 }}
                    onClick={() => setSelectedRecord(record)}
                  >
                    <span className={`sr-avatar ${tone}`}><Icon name={icon} /></span>
                    <div className="sr-column">
                      <h3 className="sr-heading-label sr-truncate" title={record.summary}>
                        {record.folderName ?? record.summary}
                      </h3>
                      <p className="sr-label sr-muted sr-truncate">{incoming ? 'From' : 'To'} {record.peerName} · {record.peerOs}</p>
                    </div>
                  </button>
                  <span className={`sr-badge ${status?.tone ?? 'sr-badge-neutral'}`}>{status?.label ?? record.status}</span>
                </div>
                <div className="sr-between sr-history-meta sr-metric sr-muted">
                  <span>{formatBytes(record.totalBytes)} · {record.itemCount} {record.itemCount === 1 ? 'item' : 'items'}</span>
                  <div className="sr-inline">
                    <time dateTime={new Date(record.timestampMs).toISOString()}>{recordDate(record.timestampMs, today, yesterday)}</time>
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
              </HistoryRow>
            );
          })}
        </ul>
      ) : (
        <div className="sr-card sr-empty">
          <p className="sr-heading-label">{records.length ? 'No matching transfers' : 'No transfers yet'}</p>
          <p className="sr-small sr-muted">{records.length ? 'Try a different search or filter.' : 'Send or receive something to start your history.'}</p>
          {records.length > 0 && (
            <button
              type="button"
              className="sr-button"
              onClick={() => {
                setQuery('');
                setFilter('ALL');
                setDirection('ALL');
              }}
            >
              Clear filters
            </button>
          )}
        </div>
      )}

      <SendriftModal
        open={filterSheetOpen}
        titleId="sr-history-filter-title"
        variant="sheet"
        closeOnBackdrop
        onClose={() => setFilterSheetOpen(false)}
      >
        <div className="sr-modal-shell">
          <header className="sr-modal-header">
            <div className="sr-column sr-modal-heading">
              <h2 id="sr-history-filter-title" className="sr-headline">Filter history</h2>
            </div>
            <div className="sr-inline">
              {activeFilterCount > 0 && (
                <button
                  type="button"
                  className="sr-text-button"
                  onClick={() => {
                    setFilter('ALL');
                    setDirection('ALL');
                  }}
                >
                  Reset
                </button>
              )}
              <button
                type="button"
                className="sr-icon-button sr-modal-close"
                aria-label="Close filter sheet"
                onClick={() => setFilterSheetOpen(false)}
              >
                <Icon name="close" size={18} />
              </button>
            </div>
          </header>
          <div className="sr-modal-body sr-history-filter-sheet-body">
            <div className="sr-section">
              <h3 className="sr-section-heading">Outcome</h3>
              <div className="sr-history-sheet-chips" role="group" aria-label="Filter by outcome">
                <button type="button" className="sr-chip" aria-pressed={filter === 'ALL'} onClick={() => setFilter('ALL')}>All</button>
                {visibleStatuses.map(({ value, label }) => (
                  <button type="button" key={value} className="sr-chip" aria-pressed={filter === value} onClick={() => setFilter(value)}>
                    {label}
                  </button>
                ))}
              </div>
            </div>
            <div className="sr-section">
              <h3 className="sr-section-heading">Direction</h3>
              <div className="sr-history-sheet-chips" role="group" aria-label="Filter by direction">
                {(
                  [
                    { value: 'ALL', label: 'All directions' },
                    { value: 'SENT', label: 'Sent' },
                    { value: 'RECEIVED', label: 'Received' },
                  ] as const
                ).map(({ value, label }) => (
                  <button type="button" key={value} className="sr-chip" aria-pressed={direction === value} onClick={() => setDirection(value)}>
                    {label}
                  </button>
                ))}
              </div>
            </div>
          </div>
          <footer className="sr-modal-footer">
            <button type="button" className="sr-button sr-primary" onClick={() => setFilterSheetOpen(false)}>
              {filtered.length === 0 ? 'Done' : `Show ${filtered.length} ${filtered.length === 1 ? 'transfer' : 'transfers'}`}
            </button>
          </footer>
        </div>
      </SendriftModal>

      <SendriftConfirmModal
        open={confirmClearOpen}
        title="Clear transfer history?"
        description="This permanently clears the transfer list in this browser. Files you saved stay where they are."
        confirmLabel="Clear all"
        destructive
        onCancel={() => setConfirmClearOpen(false)}
        onConfirm={() => {
          setConfirmClearOpen(false);
          onClearAll();
        }}
      />
    </section>
  );
});
