import type { ReactNode } from 'react';
import { useEffect, useState } from 'react';
import type { RoomMode } from '../../../lib/webrtc/signalingClient';
import { QrScannerModal } from './QrScannerModal';
import { SendriftModal } from '../shell/SendriftOverlays';
import { Icon } from '../common/WorkspaceUI';

export type SettingsTab = 'connection' | 'device';
type ConnectionStep = 'overview' | 'join';

export interface SettingsModalProps {
  installAction?: ReactNode;
  open: boolean;
  initialTab?: SettingsTab;
  editingName: string;
  networkLabel: string;
  roomMode: RoomMode;
  roomCodeInput: string;
  inviteCode?: string | null;
  canCopyInvite: boolean;
  inviteQr: string | null;
  privateRelayEnabled: boolean;
  onCopyInviteCode: () => void;
  inviteCopied: boolean;
  codeCopied?: boolean;
  darkTheme: boolean;
  busy: boolean;
  onClose: () => void;
  onChangeEditingName: (value: string) => void;
  onSaveDeviceName: () => void;
  onSwitchToAutoLan: () => void;
  onGenerateRoom: () => void;
  onChangeRoomCodeInput: (value: string) => void;
  onJoinRoom: (code: string) => void;
  onCopyInviteLink: () => void;
  onToggleTheme: () => void;
}

export function SettingsModal({
  open,
  initialTab = 'device',
  editingName,
  networkLabel,
  roomMode,
  roomCodeInput,
  inviteCode = null,
  canCopyInvite,
  inviteQr,
  privateRelayEnabled,
  onCopyInviteCode,
  inviteCopied,
  codeCopied = false,
  darkTheme,
  busy,
  onClose,
  onChangeEditingName,
  onSaveDeviceName,
  onSwitchToAutoLan,
  onGenerateRoom,
  onChangeRoomCodeInput,
  onJoinRoom,
  onCopyInviteLink,
  onToggleTheme,
  installAction,
}: SettingsModalProps) {
  const [activeTab, setActiveTab] = useState<SettingsTab>(initialTab);
  const [connectionStep, setConnectionStep] = useState<ConnectionStep>('overview');
  const [scannerOpen, setScannerOpen] = useState(false);
  const [scannerStream, setScannerStream] = useState<MediaStream | null>(null);
  const [scannerError, setScannerError] = useState<string | null>(null);

  useEffect(() => {
    if (open) {
      setActiveTab(initialTab);
      setConnectionStep('overview');
    }
  }, [open, initialTab]);

  const inCustomRoom = roomMode !== 'lan' || Boolean(inviteQr) || canCopyInvite;

  const handleOpenScanner = () => {
    setScannerError(null);
    if (!window.isSecureContext) {
      setScannerError('Camera access requires HTTPS or localhost. Paste the invitation link or code instead.');
      setScannerOpen(true);
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      setScannerError('Camera access is unavailable in this browser. Paste the invitation link or code instead.');
      setScannerOpen(true);
      return;
    }
    void navigator.mediaDevices
      .getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false })
      .then((stream) => {
        setScannerStream(stream);
        setScannerOpen(true);
      })
      .catch(() => {
        setScannerStream(null);
        setScannerError('Camera permission was denied or unavailable. Allow camera access and try again.');
        setScannerOpen(true);
      });
  };

  return (
    <>
      <SendriftModal
        open={open}
        titleId="workspace-settings"
        variant="sheet"
        className="sr-settings-modal"
        closeOnBackdrop
        onClose={onClose}
      >
        <div className="sr-modal-shell">
          <header className="sr-modal-header">
            <div className="sr-column sr-modal-heading">
              <h2 id="workspace-settings" className="sr-headline">
                {activeTab === 'connection' ? 'Connection' : 'Device settings'}
              </h2>
              <span className="sr-small sr-muted">{networkLabel}</span>
            </div>
            <button type="button" className="sr-icon-button sr-modal-close" aria-label="Close settings" onClick={onClose}>
              <Icon name="close" size={18} />
            </button>
          </header>

          <div className="sr-segmented" role="tablist" aria-label="Settings sections">
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'connection'}
              className="sr-segmented-tab"
              onClick={() => {
                setActiveTab('connection');
                setConnectionStep('overview');
              }}
            >
              <Icon name="radar" size={16} />
              <span>Connection</span>
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'device'}
              className="sr-segmented-tab"
              onClick={() => setActiveTab('device')}
            >
              <Icon name="settings" size={16} />
              <span>Device</span>
            </button>
          </div>

          <div className="sr-modal-body">
            {activeTab === 'connection' ? (
              connectionStep === 'join' ? (
                <div className="sr-step-panel">
                  <div className="sr-between sr-step-header">
                    <button
                      type="button"
                      className="sr-text-button"
                      onClick={() => setConnectionStep('overview')}
                    >
                      <Icon name="arrow_back" size={16} />
                      <span>Back</span>
                    </button>
                    <span className="sr-label sr-muted">Join a room</span>
                  </div>

                  <button
                    type="button"
                    className="sr-button sr-primary"
                    disabled={busy}
                    onClick={handleOpenScanner}
                  >
                    <Icon name="qr_code_scanner" size={18} />
                    <span>Scan QR code</span>
                  </button>

                  <div className="sr-divider-label" aria-hidden="true">
                    <span>or paste invitation</span>
                  </div>

                  <form
                    className="sr-section"
                    onSubmit={(event) => {
                      event.preventDefault();
                      onJoinRoom(roomCodeInput);
                    }}
                  >
                    <label className="sr-label" htmlFor="workspace-room-code">Invitation link or room code</label>
                    <div className="sr-settings-row">
                      <input
                        id="workspace-room-code"
                        value={roomCodeInput}
                        maxLength={512}
                        placeholder="Paste link or code"
                        onChange={(event) => onChangeRoomCodeInput(event.target.value)}
                      />
                      <button
                        className="sr-button"
                        type="submit"
                        disabled={busy || !roomCodeInput.trim()}
                      >
                        Join
                      </button>
                    </div>
                  </form>
                </div>
              ) : (
                <div className="sr-step-panel">
                  <div className="sr-status-banner">
                    <div className="sr-inline">
                      <span className={`sr-badge ${inCustomRoom ? 'sr-warning' : 'sr-good'}`}>
                        <span className="sr-status-dot" aria-hidden="true" />
                        {networkLabel}
                      </span>
                    </div>
                    <p className="sr-small sr-muted">
                      {inCustomRoom
                        ? 'Share this room to connect across different networks.'
                        : 'Nearby devices on the same Wi-Fi appear automatically.'}
                    </p>
                  </div>

                  {inCustomRoom ? (
                    <>
                      {(inviteQr || inviteCode) && (
                        <div className="sr-qr-share-card">
                          {inviteQr && (
                            <div className="sr-qr-frame">
                              <img src={inviteQr} alt="Room invitation QR code" width={192} height={192} />
                            </div>
                          )}
                          {inviteCode && (
                            <div className="sr-invite-code-box">
                              <span className="sr-label sr-muted">Invitation code</span>
                              <code className="sr-invite-code-value">{inviteCode}</code>
                            </div>
                          )}
                          <p className="sr-small sr-muted">
                            {inviteQr ? 'Scan with another device or share the code above to join' : 'Share this code to join'}
                          </p>
                        </div>
                      )}

                      <div className="sr-modal-action-grid">
                        {canCopyInvite && (
                          <button type="button" className="sr-button sr-primary" onClick={onCopyInviteLink}>
                            <Icon name="link" size={16} />
                            <span>{inviteCopied ? 'Link copied' : 'Copy invite link'}</span>
                          </button>
                        )}
                        {inviteCode && (
                          <button type="button" className="sr-button" onClick={onCopyInviteCode}>
                            <Icon name="content_copy" size={16} />
                            <span>{codeCopied ? 'Code copied' : 'Copy code'}</span>
                          </button>
                        )}
                      </div>

                      <div className="sr-modal-secondary-actions">
                        <button
                          type="button"
                          className="sr-action-row"
                          disabled={busy}
                          onClick={onSwitchToAutoLan}
                        >
                          <span className="sr-action-row-icon"><Icon name="wifi" size={18} /></span>
                          <span className="sr-column sr-action-row-meta">
                            <span className="sr-text-label">Switch to Local Wi-Fi</span>
                            <span className="sr-small sr-muted">Leave room and discover nearby devices</span>
                          </span>
                        </button>
                        <button
                          type="button"
                          className="sr-action-row"
                          disabled={busy}
                          onClick={() => setConnectionStep('join')}
                        >
                          <span className="sr-action-row-icon"><Icon name="qr_code_scanner" size={18} /></span>
                          <span className="sr-column sr-action-row-meta">
                            <span className="sr-text-label">Join another room</span>
                            <span className="sr-small sr-muted">Scan a QR code or paste an invite</span>
                          </span>
                        </button>
                      </div>
                    </>
                  ) : (
                    <div className="sr-section">
                      <h3 className="sr-label sr-muted">Connect on a different network</h3>
                      <div className="sr-modal-secondary-actions">
                        <button
                          type="button"
                          className="sr-action-row"
                          disabled={busy}
                          onClick={onGenerateRoom}
                        >
                          <span className="sr-action-row-icon sr-action-row-primary">
                            <Icon name="link" size={18} />
                          </span>
                          <span className="sr-column sr-action-row-meta">
                            <span className="sr-text-label">
                              {privateRelayEnabled ? 'Create private invitation' : 'Create room code'}
                            </span>
                            <span className="sr-small sr-muted">Generate a QR code or link to share</span>
                          </span>
                          <Icon name="chevron_right" size={18} />
                        </button>

                        <button
                          type="button"
                          className="sr-action-row"
                          disabled={busy}
                          onClick={() => setConnectionStep('join')}
                        >
                          <span className="sr-action-row-icon">
                            <Icon name="qr_code_scanner" size={18} />
                          </span>
                          <span className="sr-column sr-action-row-meta">
                            <span className="sr-text-label">Join with QR or code</span>
                            <span className="sr-small sr-muted">Scan a QR code or paste an invite link</span>
                          </span>
                          <Icon name="chevron_right" size={18} />
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              )
            ) : (
              <div className="sr-step-panel">
                <form
                  className="sr-section"
                  onSubmit={(event) => {
                    event.preventDefault();
                    onSaveDeviceName();
                  }}
                >
                  <label className="sr-text-label" htmlFor="workspace-device-name">Device name</label>
                  <p className="sr-small sr-muted">Shown to nearby devices when discovering or sending.</p>
                  <div className="sr-settings-row">
                    <input
                      id="workspace-device-name"
                      value={editingName}
                      maxLength={48}
                      onChange={(event) => onChangeEditingName(event.target.value)}
                    />
                    <button className="sr-button sr-primary" type="submit">Save</button>
                  </div>
                </form>

                <div className="sr-preference-row">
                  <div className="sr-column">
                    <span className="sr-text-label">Appearance</span>
                    <span className="sr-small sr-muted">{darkTheme ? 'Dark theme' : 'Light theme'}</span>
                  </div>
                  <button type="button" className="sr-button" onClick={onToggleTheme}>
                    <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} size={16} />
                    <span>{darkTheme ? 'Light' : 'Dark'}</span>
                  </button>
                </div>

                {installAction && <div className="sr-install-slot">{installAction}</div>}

                <div className="sr-modal-links">
                  <a href="/" className="sr-text-button">
                    <span>Sendrift website</span>
                    <Icon name="arrow_outward" size={16} />
                  </a>
                </div>
              </div>
            )}
          </div>
        </div>
      </SendriftModal>
      {scannerOpen && (
        <QrScannerModal
          open
          initialStream={scannerStream}
          initialError={scannerError}
          onClose={() => {
            setScannerOpen(false);
            setScannerStream(null);
            setScannerError(null);
          }}
          onScan={(raw) => {
            onJoinRoom(raw);
            setScannerOpen(false);
            setScannerStream(null);
            setScannerError(null);
          }}
        />
      )}
    </>
  );
}
