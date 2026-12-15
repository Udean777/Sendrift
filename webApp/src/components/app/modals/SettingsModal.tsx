import type { ReactNode } from 'react';
import { useState } from 'react';
import type { RoomMode } from '../../../lib/webrtc/signalingClient';
import { QrScannerModal } from './QrScannerModal';
import { SendriftModal } from '../shell/SendriftOverlays';
import { Icon } from '../common/WorkspaceUI';

export interface SettingsModalProps {
  installAction?: ReactNode;
  open: boolean;
  editingName: string;
  networkLabel: string;
  roomMode: RoomMode;
  roomCodeInput: string;
  canCopyInvite: boolean;
  inviteQr: string | null;
  privateRelayEnabled: boolean;
  onCopyInviteCode: () => void;
  inviteCopied: boolean;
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
  editingName,
  networkLabel,
  roomMode,
  roomCodeInput,
  canCopyInvite,
  inviteQr,
  privateRelayEnabled,
  onCopyInviteCode,
  inviteCopied,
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
  const [scannerOpen, setScannerOpen] = useState(false);
  const [scannerStream, setScannerStream] = useState<MediaStream | null>(null);
  const [scannerError, setScannerError] = useState<string | null>(null);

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
      closeOnBackdrop
      onClose={onClose}
    >
      <div className="sr-form">
        <div className="sr-between">
          <h2 id="workspace-settings" className="sr-headline">Device and connection</h2>
          <button type="button" className="sr-icon-button" aria-label="Close settings" onClick={onClose}>
            <Icon name="close" />
          </button>
        </div>
        {installAction}
        <form
          className="sr-section"
          onSubmit={(event) => {
            event.preventDefault();
            onSaveDeviceName();
          }}
        >
          <label className="sr-text-label" htmlFor="workspace-device-name">Device name</label>
          <div className="sr-settings-row">
            <input
              id="workspace-device-name"
              value={editingName}
              maxLength={48}
              onChange={(event) => onChangeEditingName(event.target.value)}
            />
            <button className="sr-button" type="submit">Save name</button>
          </div>
        </form>
        <div className="sr-section">
          <h3 className="sr-text-label">Connection · {networkLabel}</h3>
          <div className="sr-settings-row">
            <button
              type="button"
              className={`sr-button ${roomMode === 'lan' ? 'sr-primary' : ''}`}
              disabled={busy}
              onClick={onSwitchToAutoLan}
            >
              Local network
            </button>
            <button type="button" className="sr-button" disabled={busy} onClick={onGenerateRoom}>
              {privateRelayEnabled ? 'Create private invitation' : 'Create room code'}
            </button>
          </div>
          <form
            className="sr-section"
            onSubmit={(event) => {
              event.preventDefault();
              onJoinRoom(roomCodeInput);
            }}
          >
            <label className="sr-text-label" htmlFor="workspace-room-code">Invitation link or code</label>
            <div className="sr-settings-row">
              <input
                id="workspace-room-code"
                value={roomCodeInput}
                maxLength={512}
                placeholder="Paste an invitation"
                onChange={(event) => onChangeRoomCodeInput(event.target.value)}
              />
              <button className="sr-button" type="submit" disabled={busy}>Join room</button>
              <button
                className="sr-button"
                type="button"
                disabled={busy}
                onClick={handleOpenScanner}
              >
                Scan QR
              </button>
            </div>
          </form>
          {inviteQr && (
            <div className="sr-section">
              <img src={inviteQr} alt="Room invitation QR code" width={240} height={240} />
              <button type="button" className="sr-button" onClick={onCopyInviteCode}>Copy invitation code</button>
            </div>
          )}
          {canCopyInvite && (
            <button type="button" className="sr-button" onClick={onCopyInviteLink}>
              <Icon name="link" />{inviteCopied ? 'Invite link copied' : 'Copy invite link'}
            </button>
          )}
        </div>
        <div className="sr-between">
          <button type="button" className="sr-button" onClick={onToggleTheme}>
            <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} />{darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
          </button>
          <a href="/" className="sr-text-button">Sendrift website <Icon name="arrow_outward" /></a>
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
