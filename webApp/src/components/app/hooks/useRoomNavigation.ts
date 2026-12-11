import { useCallback, useEffect, useState } from 'react';
import { generateRoomCode, normalizeRoomCode } from '../../../lib/transfer/models';
import type { RoomMode } from '../../../lib/webrtc/signalingClient';
import type { ToastTone } from '../SendriftOverlays';

export interface RoomNavigationOptions {
  onSwitchRoom: (roomCode: string | null) => void;
  onToast: (message: string, tone?: ToastTone) => void;
}

export interface RoomNavigationState {
  roomMode: RoomMode;
  setRoomMode: (mode: RoomMode) => void;
  activeRoomCode: string | null;
  roomCodeInput: string;
  setRoomCodeInput: (value: string) => void;
  inviteCopied: boolean;
  switchToAutoLan: () => void;
  joinRoom: (codeInput: string) => void;
  generateRoom: () => void;
  copyInviteLink: () => Promise<void>;
}

export function readInitialRoomFromUrl(): string | null {
  if (typeof window === 'undefined') return null;
  const params = new URLSearchParams(window.location.search);
  return normalizeRoomCode(params.get('room'));
}

export function useRoomNavigation({
  onSwitchRoom,
  onToast,
}: RoomNavigationOptions): RoomNavigationState {
  const [roomMode, setRoomMode] = useState<RoomMode>('lan');
  const [activeRoomCode, setActiveRoomCode] = useState<string | null>(null);
  const [roomCodeInput, setRoomCodeInput] = useState('');
  const [inviteCopied, setInviteCopied] = useState(false);

  useEffect(() => {
    const initialRoom = readInitialRoomFromUrl();
    if (initialRoom) {
      setRoomMode('code');
      setActiveRoomCode(initialRoom);
      setRoomCodeInput(initialRoom);
    }
  }, []);

  const switchToAutoLan = useCallback(() => {
    setRoomMode('lan');
    setActiveRoomCode(null);
    setRoomCodeInput('');
    onSwitchRoom(null);
    const url = new URL(window.location.href);
    url.searchParams.delete('room');
    window.history.replaceState({}, '', url.toString());
  }, [onSwitchRoom]);

  const joinRoom = useCallback(
    (codeInput: string) => {
      const normalized = normalizeRoomCode(codeInput);
      if (!normalized) {
        onToast('Room code must be 6 letters or numbers.', 'error');
        return;
      }
      setRoomMode('code');
      setActiveRoomCode(normalized);
      setRoomCodeInput(normalized);
      onSwitchRoom(normalized);
      const url = new URL(window.location.href);
      url.searchParams.set('room', normalized);
      window.history.replaceState({}, '', url.toString());
    },
    [onSwitchRoom, onToast],
  );

  const generateRoom = useCallback(() => {
    joinRoom(generateRoomCode());
  }, [joinRoom]);

  const copyInviteLink = useCallback(async () => {
    if (!activeRoomCode) return;
    const url = new URL(window.location.href);
    url.searchParams.set('room', activeRoomCode);
    try {
      await navigator.clipboard.writeText(url.toString());
      setInviteCopied(true);
      window.setTimeout(() => setInviteCopied(false), 2000);
    } catch {
      onToast('Unable to copy link automatically.');
    }
  }, [activeRoomCode, onToast]);

  return {
    roomMode,
    setRoomMode,
    activeRoomCode,
    roomCodeInput,
    setRoomCodeInput,
    inviteCopied,
    switchToAutoLan,
    joinRoom,
    generateRoom,
    copyInviteLink,
  };
}
