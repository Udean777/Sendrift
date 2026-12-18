import { useCallback, useEffect, useRef, useState } from 'react';
import { generateRoomCode, normalizeRoomCode } from '../../../lib/transfer/models';
import { createPrivateInvite, parsePrivateInvite, formatPrivateInvite, isPrivateRelaySupported } from '../../../lib/webrtc/privateRelay';
import QRCode from 'qrcode';
import type { RoomMode } from '../../../lib/webrtc/signalingClient';
import type { ToastTone } from '../shell/SendriftOverlays';

export interface RoomNavigationOptions {
  signalingUrl: string;
  privateRelayEnabled: boolean;
  welcomeRoomMode: RoomMode;
  onSwitchRoom: (roomCode: string | null) => void;
  onToast: (message: string, tone?: ToastTone) => void;
}

export interface RoomNavigationState {
  roomMode: RoomMode;
  setRoomMode: (mode: RoomMode) => void;
  activeRoomCode: string | null;
  inviteCode: string | null;
  roomCodeInput: string;
  setRoomCodeInput: (value: string) => void;
  inviteCopied: boolean;
  codeCopied: boolean;
  privateRoom: boolean;
  inviteQr: string | null;
  copyInviteCode: () => Promise<void>;
  switchToAutoLan: () => void;
  joinRoom: (codeInput: string) => void;
  generateRoom: () => void;
  copyInviteLink: () => Promise<void>;
}

async function copyTextToClipboard(text: string): Promise<boolean> {
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text);
      return true;
    } catch {
      // Fall through to legacy execCommand copy.
    }
  }
  if (typeof document === 'undefined') return false;
  const textarea = document.createElement('textarea');
  textarea.value = text;
  textarea.setAttribute('readonly', '');
  textarea.style.position = 'fixed';
  textarea.style.top = '-9999px';
  textarea.style.opacity = '0';
  document.body.appendChild(textarea);
  textarea.select();
  textarea.setSelectionRange(0, text.length);
  let copied = false;
  try {
    const legacyCopy = (document as unknown as { execCommand?: (command: string) => boolean }).execCommand;
    copied = typeof legacyCopy === 'function' ? legacyCopy.call(document, 'copy') : false;
  } catch {
    copied = false;
  } finally {
    document.body.removeChild(textarea);
  }
  return copied;
}

export function readInitialRoomFromUrl(): string | null {
  if (typeof window === 'undefined') return null;
  const invite = parsePrivateInvite(window.location.hash);
  if (invite && !invite.host) return formatPrivateInvite(invite);
  const params = new URLSearchParams(window.location.search);
  return normalizeRoomCode(params.get('room'));
}

export function useRoomNavigation({
  signalingUrl,
  privateRelayEnabled,
  welcomeRoomMode,
  onSwitchRoom,
  onToast,
}: RoomNavigationOptions): RoomNavigationState {
  const [roomMode, setRoomMode] = useState<RoomMode>('lan');
  const [activeRoomCode, setActiveRoomCode] = useState<string | null>(null);
  const [roomCodeInput, setRoomCodeInput] = useState('');
  const [inviteCopied, setInviteCopied] = useState(false);
  const [codeCopied, setCodeCopied] = useState(false);
  const [guestInvite, setGuestInvite] = useState<string | null>(null);
  const [inviteQr, setInviteQr] = useState<string | null>(null);
  const revision = useRef(0);
  const privateRoom = parsePrivateInvite(activeRoomCode ?? '') !== null;
  const inviteCode = guestInvite ?? (!privateRoom ? activeRoomCode : null);

  useEffect(() => {
    setRoomMode(welcomeRoomMode);
  }, [welcomeRoomMode]);

  useEffect(() => {
    const initialRoom = readInitialRoomFromUrl();
    if (initialRoom) {
      setRoomMode('code');
      setActiveRoomCode(initialRoom);
      if (parsePrivateInvite(initialRoom)) {
        const url = new URL(window.location.href);
        url.hash = '';
        url.searchParams.delete('room');
        window.history.replaceState({}, '', url.toString());
      } else {
        setRoomCodeInput(initialRoom);
      }
    }
  }, []);

  const switchToAutoLan = useCallback(() => {
    revision.current++;
    setRoomMode('lan');
    setGuestInvite(null);
    setInviteQr(null);
    setActiveRoomCode(null);
    setRoomCodeInput('');
    onSwitchRoom(null);
    const url = new URL(window.location.href);
    url.searchParams.delete('room');
    url.hash = '';
    window.history.replaceState({}, '', url.toString());
  }, [onSwitchRoom]);

  const joinRoom = useCallback(
    (codeInput: string) => {
      const invite = parsePrivateInvite(codeInput);
      const normalized = invite && !invite.host ? formatPrivateInvite(invite) : normalizeRoomCode(codeInput);
      if (!normalized) {
        onToast('Enter a private invitation link or a 6-character room code.', 'error');
        return;
      }
      revision.current++;
      setRoomMode('code');
      setGuestInvite(null);
      setInviteQr(null);
      setActiveRoomCode(normalized);
      setRoomCodeInput(invite ? '' : normalized);
      onSwitchRoom(normalized);
      const url = new URL(window.location.href);
      if (invite) url.searchParams.delete('room');
      else url.searchParams.set('room', normalized);
      url.hash = '';
      window.history.replaceState({}, '', url.toString());
      if (!invite) {
        const requested = ++revision.current;
        void QRCode.toDataURL(url.toString(), { width: 240, margin: 2 })
          .then((qr) => {
            if (requested === revision.current) setInviteQr(qr);
          })
          .catch(() => undefined);
      }
    },
    [onSwitchRoom, onToast],
  );

  const generateRoom = useCallback(() => {
    if (!privateRelayEnabled || !isPrivateRelaySupported(signalingUrl)) {
      joinRoom(generateRoomCode());
      return;
    }
    const requested = ++revision.current;
    void (async () => {
      try {
        const invite = await createPrivateInvite(signalingUrl);
        if (requested !== revision.current) return;
        const url = new URL(window.location.href);
        url.searchParams.delete('room');
        url.hash = `invite=${invite.guest}`;
        const qr = await QRCode.toDataURL(url.toString(), { width: 240, margin: 2 });
        if (requested !== revision.current) return;
        setRoomMode('code');
        setRoomCodeInput('');
        setActiveRoomCode(invite.host);
        setGuestInvite(invite.guest);
        setInviteQr(qr);
        onSwitchRoom(invite.host);
        url.hash = '';
        window.history.replaceState({}, '', url.toString());
      } catch (error) {
        if (requested === revision.current) {
          const message = error instanceof Error && error.message ? error.message : 'Couldn’t create a private invitation.';
          onToast(message, 'error');
        }
      }
    })();
  }, [signalingUrl, privateRelayEnabled, joinRoom, onSwitchRoom, onToast]);

  const copyInviteLink = useCallback(async () => {
    if (!activeRoomCode || (privateRoom && !guestInvite)) return;
    const url = new URL(window.location.href);
    if (guestInvite) url.hash = `invite=${guestInvite}`;
    else url.searchParams.set('room', activeRoomCode);
    const copied = await copyTextToClipboard(url.toString());
    if (copied) {
      setInviteCopied(true);
      window.setTimeout(() => setInviteCopied(false), 2000);
    } else {
      onToast('Couldn’t copy the invite link. Share the invitation code instead.', 'error');
    }
  }, [activeRoomCode, privateRoom, guestInvite, onToast]);

  const copyInviteCode = useCallback(async () => {
    if (!inviteCode) return;
    const copied = await copyTextToClipboard(inviteCode);
    if (copied) {
      setCodeCopied(true);
      window.setTimeout(() => setCodeCopied(false), 2000);
      onToast('Invitation code copied.', 'success');
    } else {
      onToast('Couldn’t copy the invitation code.', 'error');
    }
  }, [inviteCode, onToast]);

  return {
    roomMode,
    setRoomMode,
    activeRoomCode,
    inviteCode,
    roomCodeInput,
    setRoomCodeInput,
    inviteCopied,
    codeCopied,
    privateRoom,
    inviteQr,
    copyInviteCode,
    switchToAutoLan,
    joinRoom,
    generateRoom,
    copyInviteLink,
  };
}
