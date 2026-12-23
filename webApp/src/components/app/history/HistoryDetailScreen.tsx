import { useEffect, useState } from 'react';
import { historyStore } from '../../../lib/storage/historyDb';
import {
  type TransferHistoryItemSnapshot,
  type TransferHistoryRecord,
  formatBytes,
  isSafeHttpLink,
} from '../../../lib/transfer/models';
import { Icon, itemAppearance } from '../common/WorkspaceUI';

const IMAGE_EXTENSIONS = /\.(png|jpe?g|avif|webp|gif|svg|bmp|ico|tiff?|heic|heif|jxl)$/i;

function isImageItem(item: TransferHistoryItemSnapshot): boolean {
  return item.mimeType.toLowerCase().startsWith('image/') || IMAGE_EXTENSIONS.test(item.fileName);
}

export function HistoryDetailScreen({
  record,
  onBack,
  onDelete,
}: {
  record: TransferHistoryRecord;
  onBack: () => void;
  onDelete: (id: string) => void;
}) {
  const items = record.items ?? [];
  const [selectedItemId, setSelectedItemId] = useState<string | null>(items[0]?.id ?? null);
  const [blobUrl, setBlobUrl] = useState<string | null>(null);
  const [textPreview, setTextPreview] = useState<string | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);

  useEffect(() => {
    setSelectedItemId(items[0]?.id ?? null);
  }, [record.id]);

  const selectedItem = items.find((item) => item.id === selectedItemId) ?? items[0] ?? null;

  useEffect(() => {
    let cancelled = false;
    let createdUrl: string | null = null;
    setBlobUrl(null);
    setTextPreview(selectedItem?.textContent ?? null);

    if (!selectedItem) return;

    void (async () => {
      const blob = await historyStore.getItemBlob?.(record.id, selectedItem.id);
      if (cancelled || !blob) return;
      createdUrl = URL.createObjectURL(blob);
      setBlobUrl(createdUrl);
    })();

    return () => {
      cancelled = true;
      if (createdUrl) URL.revokeObjectURL(createdUrl);
    };
  }, [record.id, selectedItem?.id]);

  const incoming = record.direction === 'RECEIVED';
  const durationSec = record.durationMs > 0 ? `${(record.durationMs / 1000).toFixed(1)}s` : '—';
  const avgSpeed =
    record.durationMs > 0 && record.totalBytes > 0
      ? `${formatBytes(record.totalBytes / (record.durationMs / 1000))}/s`
      : '—';
  const formattedDate = new Intl.DateTimeFormat(undefined, {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(record.timestampMs));

  const copyText = (id: string, text: string) => {
    void navigator.clipboard?.writeText(text).then(() => {
      setCopiedId(id);
      window.setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 2000);
    });
  };

  const renderPreview = (item: TransferHistoryItemSnapshot) => {
    const activeUrl = blobUrl;
    const isImage = isImageItem(item);
    const isSafeLink = item.kind === 'LINK' && textPreview && isSafeHttpLink(textPreview);

    return (
      <div className="sr-card sr-detail-card">
        <div className="sr-between">
          <div className="sr-column">
            <h3 className="sr-heading-label sr-truncate" title={item.relativePath ?? item.fileName}>
              {item.relativePath ?? item.fileName}
            </h3>
            <span className="sr-label sr-muted">
              {item.mimeType} · {formatBytes(item.sizeBytes)} ({item.sizeBytes.toLocaleString()} bytes)
            </span>
          </div>
          {activeUrl && (
            <a href={activeUrl} download={item.fileName} className="sr-button sr-primary">
              <Icon name="download" size={16} />
              Download
            </a>
          )}
        </div>

        {isImage && (activeUrl || item.previewDataUrl) && (
          <img
            src={activeUrl ?? item.previewDataUrl}
            alt={item.fileName}
            style={{
              width: '100%',
              maxHeight: 460,
              borderRadius: 12,
              objectFit: 'contain',
              background: 'var(--sr-surface-variant)',
            }}
          />
        )}

        {textPreview && (
          <div className="sr-section">
            {isSafeLink ? (
              <a href={textPreview} target="_blank" rel="noopener noreferrer" className="sr-text-button">
                {textPreview}
                <Icon name="arrow_outward" size={14} />
              </a>
            ) : (
              <pre className="sr-small sr-detail-pre">
                {textPreview}
              </pre>
            )}
            <button type="button" className="sr-button" onClick={() => copyText(item.id, textPreview)}>
              {copiedId === item.id ? 'Copied' : 'Copy content'}
            </button>
          </div>
        )}

        {isImage && !activeUrl && !item.previewDataUrl && (
          <p className="sr-small sr-muted">
            Preview is unavailable for this image (files over 25 MB are not cached in browser storage).
          </p>
        )}

        {!isImage && !textPreview && (
          <p className="sr-small sr-muted">
            Preview is only available for image files.
          </p>
        )}
      </div>
    );
  };

  const statusBadgeClass =
    record.status === 'COMPLETED'
      ? 'sr-good'
      : record.status === 'FAILED'
        ? 'sr-danger'
        : 'sr-badge-neutral';
  const statusLabel =
    record.status === 'COMPLETED'
      ? 'Completed'
      : record.status === 'FAILED'
        ? 'Failed'
        : 'Cancelled';

  return (
    <section className="sr-history sr-detail-screen" aria-label="Transfer detail">
      <div className="sr-between">
        <button type="button" className="sr-button" onClick={onBack}>
          <Icon name="arrow_back" size={16} />
          Back to history
        </button>
        <button
          type="button"
          className="sr-pill-action sr-pill-danger"
          onClick={() => {
            onDelete(record.id);
            onBack();
          }}
        >
          Delete transfer
        </button>
      </div>

      <div className="sr-card sr-detail-card">
        <div className="sr-between">
          <div className="sr-column">
            <h2 className="sr-headline">
              {record.folderName ? `Folder: ${record.folderName}` : record.summary}
            </h2>
            <p className="sr-small sr-muted">
              {incoming ? 'Received from' : 'Sent to'} {record.peerName} ({record.peerOs})
            </p>
          </div>
          <span className={`sr-badge ${statusBadgeClass}`}>{statusLabel}</span>
        </div>

        <div className="sr-detail-meta-grid">
          <div className="sr-detail-meta-tile">
            <span className="sr-label sr-muted">Total size</span>
            <span className="sr-text-label">{formatBytes(record.totalBytes)}</span>
          </div>
          <div className="sr-detail-meta-tile">
            <span className="sr-label sr-muted">Items</span>
            <span className="sr-text-label">{record.itemCount}</span>
          </div>
          <div className="sr-detail-meta-tile">
            <span className="sr-label sr-muted">Duration</span>
            <span className="sr-text-label">{durationSec}</span>
          </div>
          <div className="sr-detail-meta-tile">
            <span className="sr-label sr-muted">Average speed</span>
            <span className="sr-text-label">{avgSpeed}</span>
          </div>
          <div className="sr-detail-meta-tile">
            <span className="sr-label sr-muted">Date</span>
            <span className="sr-text-label">{formattedDate}</span>
          </div>
        </div>
      </div>

      {items.length > 1 && (
        <div className="sr-card sr-detail-card">
          <h3 className="sr-section-heading">
            {record.folderName ? `Files in ${record.folderName}` : 'Items in this transfer'} ({items.length})
          </h3>
          <ul className="sr-detail-file-list" aria-label="Files in transfer">
            {items.map((item) => {
              const { icon, tone } = itemAppearance({
                id: item.id,
                fileName: item.fileName,
                mimeType: item.mimeType,
                sizeBytes: item.sizeBytes,
                bytesTransferred: item.sizeBytes,
                kind: item.kind,
              });
              const selected = selectedItem?.id === item.id;
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    className="sr-between sr-detail-file-row"
                    aria-current={selected ? 'true' : undefined}
                    onClick={() => setSelectedItemId(item.id)}
                  >
                    <span className="sr-inline sr-payload-item">
                      <span className={`sr-item-icon sr-${tone || 'neutral'}`}>
                        <Icon name={icon} size={16} />
                      </span>
                      <span className="sr-text-label sr-truncate" title={item.relativePath ?? item.fileName}>
                        {item.relativePath ?? item.fileName}
                      </span>
                    </span>
                    <span className="sr-metric sr-muted">{formatBytes(item.sizeBytes)}</span>
                  </button>
                </li>
              );
            })}
          </ul>
        </div>
      )}

      {selectedItem && renderPreview(selectedItem)}
    </section>
  );
}
