import type { SignalingConnectionStatus } from '../../../lib/webrtc/signalingClient';
import { useRef, useState, type DragEvent } from 'react';
import {
  MAX_INLINE_TEXT_BYTES,
  type TransferItem,
  type WebPeerDevice,
  createFileTransferItem,
  createTextTransferItem,
  generateId,
} from '../../../lib/transfer/models';
import { readDroppedTransferFiles } from '../../../lib/transfer/zipBundle';
import { deviceIcon, Icon, transportLabel } from '../common/WorkspaceUI';
import { SendriftModal } from '../shell/SendriftOverlays';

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
  { id: 'files', icon: 'folder_open', label: 'Files', desktopLabel: 'Files', description: 'Documents and archives' },
  { id: 'photos', icon: 'photo_library', label: 'Photos', desktopLabel: 'Photos & media', description: 'Photos and videos' },
  { id: 'note', icon: 'edit_note', label: 'Quick note', desktopLabel: 'Quick note', description: 'Write a note' },
  { id: 'link', icon: 'link', label: 'Share link', desktopLabel: 'Share link', description: 'Paste a link' },
] as const;

export function DevicesPanel({
  peers, paused, connectionStatus, roomCode, busy, onOpenSettings, onSendItems,
}: DevicesPanelProps) {
  const fileInput = useRef<HTMLInputElement>(null);
  const folderInput = useRef<HTMLInputElement>(null);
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

  const sendFileArray = (peer: WebPeerDevice, files: File[]) => {
    if (!canSend || files.length === 0) return;
    onSendItems(peer, files.map((file) => createFileTransferItem(generateId(), file)));
  };

  const sendFiles = (peer: WebPeerDevice, files: FileList | null) => {
    if (!files?.length) return;
    sendFileArray(peer, Array.from(files));
  };

  const handleDrop = (event: DragEvent<HTMLDivElement>, peer: WebPeerDevice) => {
    event.preventDefault();
    setDragTarget(null);
    if (!canSend) return;
    setSelectedPeerId(peer.peerId);
    void readDroppedTransferFiles(event.dataTransfer).then((files) => {
      sendFileArray(peer, files);
    });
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
      setError('That device is no longer available. Choose another device.');
      return;
    }
    const trimmed = text.trim();
    if (!trimmed) return setError('Write a note or paste a link.');
    if (new TextEncoder().encode(trimmed).byteLength > MAX_INLINE_TEXT_BYTES) {
      return setError('Shorten your text to 256 KB or less.');
    }
    const item = createTextTransferItem(generateId(), trimmed);
    if (composer?.kind === 'link' && item.kind !== 'LINK') {
      return setError('Paste a full link starting with https:// or http://.');
    }
    setComposer(null);
    onSendItems(composerPeer, [item]);
  };

  const submitQuickText = () => {
    if (!selectedPeer || !canSend) {
      setQuickError('Choose a device to send to.');
      return;
    }
    const trimmed = quickText.trim();
    if (!trimmed) {
      setQuickError('Write a note or paste a link.');
      return;
    }
    if (new TextEncoder().encode(trimmed).byteLength > MAX_INLINE_TEXT_BYTES) {
      setQuickError('Shorten your text to 256 KB or less.');
      return;
    }
    setQuickError('');
    setQuickText('');
    onSendItems(selectedPeer, [createTextTransferItem(generateId(), trimmed)]);
  };

  const emptyHeading = paused ? 'Discovery paused'
    : connectionStatus === 'connected' ? 'No devices found yet'
    : connectionStatus === 'reconnecting' ? 'Reconnecting'
    : connectionStatus === 'disconnected' ? 'Connection lost' : 'Connecting';
  const emptyDescription = paused ? 'Resume discovery to find other devices.'
    : connectionStatus === 'reconnecting' ? 'Sendrift will try to reconnect automatically.'
    : connectionStatus === 'disconnected' ? 'Select Refresh to reconnect.'
    : connectionStatus === 'connecting' ? 'Sendrift is connecting so it can find other devices.'
    : roomCode ? `Open the invite link on another device to join room ${roomCode}.`
    : 'Open Sendrift on another device on the same network.';

  return (
    <div className="sr-stack">
      <input ref={fileInput} type="file" multiple hidden onChange={(event) => {
        const peer = peers.find((candidate) => candidate.peerId === pickerPeerId.current);
        if (peer) sendFiles(peer, event.currentTarget.files);
        pickerPeerId.current = null;
      }} />
      <input
        ref={(node) => {
          folderInput.current = node;
          if (node) {
            node.setAttribute('webkitdirectory', '');
            node.setAttribute('directory', '');
          }
        }}
        type="file"
        multiple
        hidden
        onChange={(event) => {
          const peer = peers.find((candidate) => candidate.peerId === pickerPeerId.current);
          if (peer) sendFiles(peer, event.currentTarget.files);
          pickerPeerId.current = null;
        }}
      />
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
            {!paused && <button type="button" className="sr-text-button" onClick={onOpenSettings}>Join with a room code</button>}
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
          <span className="sr-label sr-muted sr-tray-hint">You can also drop files here</span>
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
                <span className="sr-heading-label">Drop files here</span>
                <span className="sr-label sr-muted">
                  {selectedPeer ? `Send to ${selectedPeer.name}` : 'Choose a device first'}
                </span>
              </div>
            </div>
            <div className="sr-inline">
              <button
                type="button"
                className="sr-button sr-drop-browse"
                disabled={!selectedPeer || !canSend}
                onClick={() => handlePick('files')}
              >
                <Icon name="folder_open" size={16} />
                Browse files
              </button>
              <button
                type="button"
                className="sr-button"
                disabled={!selectedPeer || !canSend}
                onClick={() => {
                  if (!selectedPeer || !canSend || !folderInput.current) return;
                  pickerPeerId.current = selectedPeer.peerId;
                  folderInput.current.value = '';
                  folderInput.current.click();
                }}
              >
                Folder
              </button>
            </div>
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
                placeholder={selectedPeer ? `Write a note or paste a link for ${selectedPeer.name}` : 'Choose a device first'}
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
                Review transfer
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
              {composer.kind === 'link' ? 'Link' : 'Note'}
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
