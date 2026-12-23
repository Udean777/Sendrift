import { motion, useReducedMotion } from 'motion/react';
import { DraftFolder } from './DraftFolder';
import { readSharedFiles } from '../../../lib/pwa/sharedFiles';
import type { SignalingConnectionStatus } from '../../../lib/webrtc/signalingClient';
import { memo, useEffect, useRef, useState, type ChangeEvent } from 'react';
import {
  MAX_INLINE_TEXT_BYTES,
  type TransferItem,
  type WebPeerDevice,
  createFileTransferItem,
  createTextTransferItem,
  generateId,
  formatBytes,
} from '../../../lib/transfer/models';
import { readDroppedTransferFiles } from '../../../lib/transfer/zipBundle';
import { deviceIcon, Icon, transportLabel } from '../common/WorkspaceUI';

interface DevicesPanelProps {
  peers: WebPeerDevice[];
  paused: boolean;
  connectionStatus: SignalingConnectionStatus;
  discoveryLabel: string;
  busy: boolean;
  onToggleDiscoveryPaused: () => void;
  onRefreshDiscovery: () => void;
  onOpenSettings: () => void;
  onSendItems: (peer: WebPeerDevice, items: TransferItem[]) => void;
}

export const DevicesPanel = memo(function DevicesPanel({
  peers,
  paused,
  connectionStatus,
  discoveryLabel,
  busy,
  onToggleDiscoveryPaused,
  onRefreshDiscovery,
  onOpenSettings,
  onSendItems,
}: DevicesPanelProps) {
  const reduced = useReducedMotion();
  const [focused, setFocused] = useState(false);
  const files = useRef<HTMLInputElement>(null);
  const photos = useRef<HTMLInputElement>(null);
  const folder = useRef<HTMLInputElement>(null);
  const [items, setItems] = useState<TransferItem[]>([]);
  const [text, setText] = useState('');
  const modes = ['files', 'text', 'receive'] as const;
  const [direction, setDirection] = useState(0);
  const [mode, setMode] = useState<(typeof modes)[number]>('files');
  const [error, setError] = useState('');
  const [reading, setReading] = useState(false);
  const [dragging, setDragging] = useState(false);
  const animateRows = !reduced && items.length <= 24;
  const ready = mode === 'files' ? items.length > 0 && !reading : Boolean(text.trim());
  const online = !paused && connectionStatus === 'connected';

  useEffect(() => {
    const url = new URL(window.location.href);
    const batch = url.searchParams.get('shared');
    if (!batch || !('caches' in window)) return;
    url.searchParams.delete('shared');
    window.history.replaceState(window.history.state, '', url);
    setReading(true);
    void readSharedFiles(batch)
      .then(addFiles)
      .catch(() => {
        setError('Could not open shared files. Choose them again.');
      })
      .finally(() => setReading(false));
  }, []);

  function addFiles(list: File[]) {
    const added = list.map((file) => createFileTransferItem(generateId(), file));
    setItems((previous) => [...previous, ...added]);
    setError(added.length ? '' : 'No readable files found.');
  }
  function pick(event: ChangeEvent<HTMLInputElement>) {
    addFiles(Array.from(event.currentTarget.files ?? []));
    event.currentTarget.value = '';
  }
  function review(peer: WebPeerDevice) {
    if (!ready || busy || !online) return;
    if (mode === 'text') {
      if (new TextEncoder().encode(text.trim()).byteLength > MAX_INLINE_TEXT_BYTES) {
        setError('Shorten your text to 256 KB or less.');
        return;
      }
      onSendItems(peer, [createTextTransferItem(generateId(), text.trim())]);
    } else onSendItems(peer, items);
  }

  return (
    <section className="dispatch">
      <div className="dispatch-modes" role="group" aria-label="Sharing mode">
        {modes.map((value) => (
          <button
            key={value}
            aria-pressed={mode === value}
            onClick={() => {
              setDirection(Math.sign(modes.indexOf(value) - modes.indexOf(mode)));
              setFocused(false);
              setDragging(false);
              setMode(value);
              setError('');
            }}
          >
            {mode === value && (
              <motion.span
                className="mode-marker"
                aria-hidden="true"
                layoutId="dispatch-mode"
                transition={{ type: 'spring', stiffness: 420, damping: 34 }}
              />
            )}
            {value === 'files' ? 'Send files' : value === 'text' ? 'Text or link' : 'Receive'}
          </button>
        ))}
      </div>
      <div className="dispatch-body">
        <div>
          <motion.div
            key={mode}
            initial={reduced || !direction ? false : { opacity: 0.65, x: direction * 22 }}
            animate={{ opacity: 1, x: 0 }}
            transition={{ duration: 0.22 }}
          >
            {mode === 'receive' ? (
              <div className="receive-guide">
                <img src="/courier.svg" width="220" alt="" />
                <h2>
                  {online ? 'Ready to receive' : paused ? 'Discovery paused' : 'Waiting for connection'}
                </h2>
                <p>Choose this device on the sender’s screen. Check the request here before accepting.</p>
              </div>
            ) : mode === 'text' ? (
              <>
                <h2>
                  <label htmlFor="message">What are you sharing?</label>
                </h2>
                <textarea
                  id="message"
                  rows={7}
                  value={text}
                  placeholder="Write a note or paste a URL"
                  onChange={(event) => {
                    setText(event.target.value);
                    setError('');
                  }}
                />
              </>
            ) : (
              <>
                <input hidden type="file" multiple accept="image/*,video/*" ref={photos} onChange={pick} />
                <input hidden type="file" multiple ref={files} onChange={pick} />
                <input
                  hidden
                  type="file"
                  multiple
                  ref={(node) => {
                    folder.current = node;
                    node?.setAttribute('webkitdirectory', '');
                  }}
                  onChange={pick}
                />
                <div
                  className="drop-zone"
                  data-dragging={dragging}
                  onFocus={() => setFocused(true)}
                  onBlur={() => setFocused(false)}
                  onDragOver={(event) => {
                    event.preventDefault();
                    setDragging(true);
                  }}
                  onDragLeave={(event) => {
                    if (!(
                      event.relatedTarget instanceof Node && event.currentTarget.contains(event.relatedTarget)
                    ))
                      setDragging(false);
                  }}
                  onDrop={async (event) => {
                    event.preventDefault();
                    setDragging(false);
                    if (reading) return;
                    setReading(true);
                    try {
                      addFiles(await readDroppedTransferFiles(event.dataTransfer));
                    } catch {
                      setError('Could not read the drop. Try choosing files instead.');
                    } finally {
                      setReading(false);
                    }
                  }}
                >
                  <DraftFolder count={items.length} open={focused || dragging || reading} />
                  <h2 aria-live="polite">
                    {reading
                      ? 'Reading files…'
                      : items.length
                        ? items.length + ' selected'
                        : 'Drop files here'}
                  </h2>
                  <div>
                    <button
                      className="sr-button sr-primary"
                      disabled={reading}
                      onClick={() => files.current?.click()}
                    >
                      Choose files
                    </button>
                    <button className="sr-button" disabled={reading} onClick={() => folder.current?.click()}>
                      Add folder
                    </button>
                    <button className="sr-button" disabled={reading} onClick={() => photos.current?.click()}>
                      Photos
                    </button>
                  </div>
                </div>
                {items.length > 0 && (
                  <motion.ul layoutScroll className="manifest">
                    {items.map((item) => {
                      const content = (
                        <>
                          <span>{item.relativePath || item.fileName}</span>
                          {formatBytes(item.sizeBytes)}
                          <button
                            aria-label={'Remove ' + item.fileName}
                            onClick={() => setItems((old) => old.filter((entry) => entry.id !== item.id))}
                          >
                            ×
                          </button>
                        </>
                      );
                      if (!animateRows) return <li key={item.id}>{content}</li>;
                      return (
                        <motion.li
                          key={item.id}
                          layout="position"
                          initial={{ opacity: 0, y: -8 }}
                          animate={{ opacity: 1, y: 0 }}
                          transition={{ duration: 0.18 }}
                        >
                          {content}
                        </motion.li>
                      );
                    })}
                  </motion.ul>
                )}
              </>
            )}
          </motion.div>
          {error && <p role="alert">{error}</p>}
        </div>
        <aside>
          <h2>{mode === 'receive' ? 'Nearby devices' : 'Choose a recipient'}</h2>
          <div className="recipient-status">
            <button
              type="button"
              className={`sr-badge sr-discovery ${online ? 'sr-good' : 'sr-warning'}`}
              disabled={busy}
              onClick={onToggleDiscoveryPaused}
              aria-label={paused ? 'Resume discovery' : 'Pause discovery'}
            >
              <Icon name={paused ? 'play_arrow' : 'pause'} size={14} />
              <span>{discoveryLabel}</span>
            </button>
            <button
              type="button"
              className="sr-icon-button recipient-refresh"
              aria-label="Refresh discovery"
              disabled={busy}
              onClick={onRefreshDiscovery}
            >
              <Icon name="refresh" size={16} />
            </button>
          </div>
          <p>
            {paused
              ? 'Resume discovery above to find devices.'
              : !online
                ? 'Check your connection or refresh discovery.'
                : !peers.length
                  ? 'Open Sendrift on another device on this network, or invite someone to a room.'
                  : mode === 'receive'
                    ? 'These devices can find you.'
                    : ready
                      ? 'Select a device to review before sending.'
                      : 'Add content first, then select a device.'}
          </p>
          {online && peers.length > 0 && (
            <div className="recipient-list">
              {peers.map((peer) => {
                const state = mode === 'receive' ? 'receive' : busy ? 'busy' : ready ? 'ready' : 'waiting';
                const interactive = state === 'ready';
                return (
                  <motion.button
                    initial={reduced ? false : { opacity: 0, x: 14 }}
                    animate={{ opacity: 1, x: 0 }}
                    whileTap={interactive ? { scale: 0.98 } : undefined}
                    transition={{ type: 'spring', stiffness: 400, damping: 30 }}
                    className="recipient"
                    data-state={state}
                    key={peer.peerId}
                    disabled={!interactive}
                    onClick={() => review(peer)}
                  >
                    <span className="recipient-avatar">
                      <Icon name={deviceIcon(peer.os)} size={20} />
                    </span>
                    <span className="recipient-meta">
                      <span className="recipient-name">{peer.name}</span>
                      <small>
                        {peer.os} · {transportLabel(peer)}
                      </small>
                    </span>
                    {state === 'ready' ? (
                      <span className="recipient-cta">
                        Send
                        <Icon name="arrow_forward" size={14} />
                      </span>
                    ) : state === 'receive' ? (
                      <span className="sr-badge sr-good">
                        <span className="sr-status-dot" aria-hidden="true" />
                        Online
                      </span>
                    ) : (
                      <span className="recipient-hint">{state === 'busy' ? 'Busy' : 'Add items'}</span>
                    )}
                  </motion.button>
                );
              })}
            </div>
          )}
          <button className="sr-button" disabled={busy} onClick={onOpenSettings}>
            Create or join a room
          </button>
        </aside>
      </div>
    </section>
  );
});
