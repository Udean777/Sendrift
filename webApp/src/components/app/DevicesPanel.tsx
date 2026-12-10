import type { SignalingConnectionStatus } from '../../lib/webrtc/signalingClient';
import { useRef, useState, type DragEvent } from 'react';
import {
  MAX_INLINE_TEXT_BYTES,
  type TransferItem,
  type WebPeerDevice,
  createFileTransferItem,
  createTextTransferItem,
  generateId,
} from '../../lib/transfer/models';
import { deviceIcon, Icon, transportLabel } from './WorkspaceUI';
import { SendriftModal } from './SendriftOverlays';

interface DevicesPanelProps {
  peers: WebPeerDevice[];
  paused: boolean;
  connectionStatus: SignalingConnectionStatus;
  roomCode: string | null;
  busy: boolean;
  onOpenSettings: () => void;
  onSendItems: (peer: WebPeerDevice, items: TransferItem[]) => void;
}

const sendOptions = [
  { id: 'files', icon: 'folder_open', label: 'Files', desktopLabel: 'Files', description: 'Docs, archives' },
  { id: 'photos', icon: 'photo_library', label: 'Photos', desktopLabel: 'Photos & media', description: 'Camera & video' },
  { id: 'note', icon: 'edit_note', label: 'Quick note', desktopLabel: 'Quick note', description: 'Short message' },
  { id: 'link', icon: 'link', label: 'Share link', desktopLabel: 'Share link', description: 'Paste a URL' },
] as const;

export function DevicesPanel({
  peers, paused, connectionStatus, roomCode, busy, onOpenSettings, onSendItems,
}: DevicesPanelProps) {
  const fileInput = useRef<HTMLInputElement>(null);
  const pickerPeerId = useRef<string | null>(null);
  const [selectedPeerId, setSelectedPeerId] = useState<string | null>(null);
  const [composer, setComposer] = useState<{ kind: 'note' | 'link'; peerId: string } | null>(null);
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const [quickText, setQuickText] = useState('');
  const [quickError, setQuickError] = useState('');
  const [dragTarget, setDragTarget] = useState<string | null>(null);
  const [trayDragging, setTrayDragging] = useState(false);
  const selectedPeer = peers.find((peer) => peer.peerId === selectedPeerId) ?? peers[0];
  const composerPeer = peers.find((peer) => peer.peerId === composer?.peerId);
  const canSend = !paused && !busy && connectionStatus === 'connected';

  const sendFiles = (peer: WebPeerDevice, files: FileList | null) => {
    if (!canSend || !files?.length) return;
    onSendItems(peer, Array.from(files, (file) => createFileTransferItem(generateId(), file)));
  };

  const handleDrop = (event: DragEvent<HTMLDivElement>, peer: WebPeerDevice) => {
    event.preventDefault();
    setDragTarget(null);
    if (!canSend) return;
    setSelectedPeerId(peer.peerId);
    sendFiles(peer, event.dataTransfer.files);
  };

  const handlePick = (option: typeof sendOptions[number]['id']) => {
    if (!selectedPeer || !canSend) return;
    if (option === 'note' || option === 'link') {
      setText('');
      setError('');
      setComposer({ kind: option, peerId: selectedPeer.peerId });
    } else if (fileInput.current) {
      pickerPeerId.current = selectedPeer.peerId;
      fileInput.current.value = '';
      fileInput.current.accept = option === 'photos' ? 'image/*,video/*' : '';
      fileInput.current.click();
    }
  };

  const submitText = () => {
    if (!composerPeer || !canSend) {
      setError('This recipient is no longer available.');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) return setError('Enter a note or link before sending.');
    if (new TextEncoder().encode(trimmed).byteLength > MAX_INLINE_TEXT_BYTES) {
      return setError('Text exceeds the 256 KB limit.');
    }
    const item = createTextTransferItem(generateId(), trimmed);
    if (composer?.kind === 'link' && item.kind !== 'LINK') {
      return setError('Enter a complete URL starting with https:// or http://.');
    }
    setComposer(null);
    onSendItems(composerPeer, [item]);
  };

  const submitQuickText = () => {
    if (!selectedPeer || !canSend) {
      setQuickError('Pick an available nearby device first.');
      return;
    }
    const trimmed = quickText.trim();
    if (!trimmed) {
      setQuickError('Enter a note or link before sending.');
      return;
    }
    if (new TextEncoder().encode(trimmed).byteLength > MAX_INLINE_TEXT_BYTES) {
      setQuickError('Text exceeds the 256 KB limit.');
      return;
    }
    setQuickError('');
    setQuickText('');
    onSendItems(selectedPeer, [createTextTransferItem(generateId(), trimmed)]);
  };

  const emptyHeading = paused ? 'Discovery paused'
    : connectionStatus === 'connected' ? 'Waiting for nearby devices'
    : connectionStatus === 'reconnecting' ? 'Reconnecting to discovery'
    : connectionStatus === 'disconnected' ? 'Discovery disconnected' : 'Connecting to discovery';
  const emptyDescription = paused ? 'Resume discovery to see available devices.'
    : connectionStatus === 'reconnecting' ? 'Discovery could not connect. Retrying automatically.'
    : connectionStatus === 'disconnected' ? 'Refresh discovery to reconnect.'
    : connectionStatus === 'connecting' ? 'Looking for the discovery server.'
    : roomCode ? `Open the invite link on another device to join room ${roomCode}.`
    : 'Open Sendrift on another device on the same network.';

  return (
    <div className="sr-stack">
      <input ref={fileInput} type="file" multiple hidden onChange={(event) => {
        const peer = peers.find((candidate) => candidate.peerId === pickerPeerId.current);
        if (peer) sendFiles(peer, event.currentTarget.files);
        pickerPeerId.current = null;
      }} />
      <section className="sr-section sr-peers-section" aria-labelledby="peers-label">
        <div className="sr-between">
          <h2 id="peers-label" className="sr-section-heading">1. Pick a nearby device</h2>
          {!paused && selectedPeer && <span className="sr-label sr-selected-label sr-truncate">{selectedPeer.name} selected</span>}
        </div>
        {paused || peers.length === 0 ? (
          <div className="sr-card sr-empty" aria-live="polite">
            <span className="sr-avatar sr-badge-neutral">
              <Icon name={paused ? 'pause' : connectionStatus === 'disconnected' ? 'error' : 'radar'} />
            </span>
            <p className="sr-heading-label">{emptyHeading}</p>
            <p className="sr-small sr-muted">{emptyDescription}</p>
            {!paused && <button type="button" className="sr-text-button" onClick={onOpenSettings}>Connect with a room code</button>}
          </div>
        ) : (
          <div className="sr-peer-list" data-count={peers.length}>
            {peers.map((peer) => (
              <div
                key={peer.peerId}
                className="sr-peer-target sr-panel-enter"
                data-dragging={dragTarget === peer.peerId}
                onDragOver={(event) => {
                  if (!canSend || !event.dataTransfer.types.includes('Files')) return;
                  event.preventDefault();
                  event.dataTransfer.dropEffect = 'copy';
                  setDragTarget(peer.peerId);
                }}
                onDragLeave={(event) => {
                  if (!(event.relatedTarget instanceof Node) || !event.currentTarget.contains(event.relatedTarget)) {
                    setDragTarget(null);
                  }
                }}
                onDrop={(event) => handleDrop(event, peer)}
              >
                <button type="button" className="sr-peer" aria-pressed={peer.peerId === selectedPeer?.peerId}
                  onClick={() => setSelectedPeerId(peer.peerId)}>
                  <span className="sr-peer-icon"><Icon name={deviceIcon(peer.os)} size={22} /></span>
                  <span className="sr-column sr-peer-info">
                    <span className="sr-peer-name sr-truncate" title={peer.name}>{peer.name}</span>
                    <span className="sr-label sr-peer-os">
                      {peer.os}
                      {peer.peerId === selectedPeer?.peerId && <span className="sr-peer-selected-tag"> · Selected</span>}
                    </span>
                  </span>
                  <span className="sr-badge sr-peer-badge">{transportLabel(peer)}</span>
                </button>
              </div>
            ))}
          </div>
        )}
      </section>
      <section
        className="sr-card sr-tray"
        aria-labelledby="tray-label"
        data-dragging={trayDragging}
        onDragOver={(event) => {
          if (!selectedPeer || !canSend || !event.dataTransfer.types.includes('Files')) return;
          event.preventDefault();
          event.dataTransfer.dropEffect = 'copy';
          setTrayDragging(true);
        }}
        onDragLeave={(event) => {
          if (!(event.relatedTarget instanceof Node) || !event.currentTarget.contains(event.relatedTarget)) {
            setTrayDragging(false);
          }
        }}
        onDrop={(event) => {
          event.preventDefault();
          setTrayDragging(false);
          if (!selectedPeer || !canSend) return;
          sendFiles(selectedPeer, event.dataTransfer.files);
        }}
      >
        <div className="sr-between">
          <h2 id="tray-label" className="sr-title sr-truncate">
            2. Send to {!paused && selectedPeer ? selectedPeer.name : 'a nearby device'}
          </h2>
          <span className="sr-label sr-muted sr-tray-hint">Or drop files anywhere here</span>
          <span className="sr-accent sr-tray-arrow"><Icon name="arrow_outward" /></span>
        </div>
        <div className="sr-tray-grid">
          {sendOptions.map((option) => (
            <button key={option.id} type="button" className="sr-tile" data-kind={option.id}
              disabled={!selectedPeer || !canSend} onClick={() => handlePick(option.id)}>
              <Icon name={option.icon} size={22} />
              <span className="sr-column">
                <span className="sr-heading-label sr-tile-label-mobile">{option.label}</span>
                <span className="sr-heading-label sr-tile-label-desktop">{option.desktopLabel}</span>
                <span className="sr-label sr-muted sr-tile-desc">{option.description}</span>
              </span>
            </button>
          ))}
        </div>

        <div className="sr-tray-workbench">
          <div className="sr-drop-strip" data-active={trayDragging}>
            <div className="sr-inline sr-gap-md">
              <span className="sr-avatar sr-accent-fill"><Icon name="upload" size={18} /></span>
              <div className="sr-column">
                <span className="sr-heading-label">Drop files anywhere in this card</span>
                <span className="sr-label sr-muted">
                  {selectedPeer ? `Ready to share directly with ${selectedPeer.name}` : 'Waiting for a nearby device'}
                </span>
              </div>
            </div>
            <button
              type="button"
              className="sr-button sr-drop-browse"
              disabled={!selectedPeer || !canSend}
              onClick={() => handlePick('files')}
            >
              <Icon name="folder_open" size={16} />
              Browse files
            </button>
          </div>

          <form
            className="sr-quick-compose"
            onSubmit={(event) => {
              event.preventDefault();
              submitQuickText();
            }}
          >
            <label htmlFor="sr-quick-send-input" className="sr-label sr-quick-compose-label">
              Quick note or link
            </label>
            <div className="sr-quick-compose-row">
              <input
                id="sr-quick-send-input"
                type="text"
                className="sr-quick-compose-input"
                value={quickText}
                disabled={!selectedPeer || !canSend}
                placeholder={selectedPeer ? `Paste a URL or note for ${selectedPeer.name}` : 'Waiting for a nearby device'}
                aria-invalid={quickError ? true : undefined}
                aria-describedby={quickError ? 'sr-quick-send-error' : undefined}
                onChange={(event) => {
                  setQuickText(event.target.value);
                  if (quickError) setQuickError('');
                }}
              />
              <button
                type="submit"
                className="sr-button sr-primary sr-quick-compose-submit"
                disabled={!selectedPeer || !canSend || !quickText.trim()}
              >
                Review &amp; send
              </button>
            </div>
            {quickError && (
              <p id="sr-quick-send-error" role="alert" className="sr-label sr-accent">
                {quickError}
              </p>
            )}
          </form>
        </div>
      </section>
      <SendriftModal
        open={composer !== null}
        titleId="composer-title"
        variant="sheet"
        closeOnBackdrop
        onClose={() => setComposer(null)}
      >
        {composer && (
          <form className="sr-form" onSubmit={(event) => { event.preventDefault(); submitText(); }}>
            <div className="sr-between">
              <h2 id="composer-title" className="sr-headline">{composer.kind === 'link' ? 'Share link' : 'Quick note'}</h2>
              <button type="button" className="sr-icon-button" aria-label="Close composer" onClick={() => setComposer(null)}>
                <Icon name="close" />
              </button>
            </div>
            <p className="sr-small sr-muted">{composerPeer ? `To ${composerPeer.name}` : 'Recipient unavailable'}</p>
            <label htmlFor="sr-composer-input" className="sr-label">
              {composer.kind === 'link' ? 'Link URL' : 'Note text'}
            </label>
            {composer.kind === 'link'
              ? <input id="sr-composer-input" autoFocus type="url" placeholder="https://" value={text} onChange={(event) => setText(event.target.value)} />
              : <textarea id="sr-composer-input" autoFocus rows={4} placeholder="Write a note" value={text} onChange={(event) => setText(event.target.value)} />}
            {error && <p role="alert" className="sr-small sr-accent">{error}</p>}
            <button type="submit" className="sr-button sr-primary" disabled={!composerPeer || !canSend}>Review transfer</button>
          </form>
        )}
      </SendriftModal>
    </div>
  );
}
