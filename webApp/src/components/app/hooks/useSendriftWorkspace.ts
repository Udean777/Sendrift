import { useCallback, useEffect, useRef, useState } from 'react';
import { historyStore } from '../../../lib/storage/historyDb';
import {
  type TransferHistoryRecord,
  type TransferItem,
  type TransferState,
  type WebPeerDevice,
  detectBrowserOs,
} from '../../../lib/transfer/models';
import { PeerTransferEngine } from '../../../lib/webrtc/peerTransferEngine';
import {
  RELAY_LIMIT_ERROR,
  type RoomMode,
  type SignalingConnectionStatus,
  SignalingClient,
} from '../../../lib/webrtc/signalingClient';
import type { ToastAction, ToastTone } from '../SendriftOverlays';

const MAX_RELAY_TRANSFER_BYTES = 63 * 1024 * 1024;
const TRANSFER_LIMITS_ACTION: ToastAction = {
  label: 'Learn more',
  href: '/how-it-works#transfer-limits',
};
import { readInitialRoomFromUrl } from './useRoomNavigation';

const DEVICE_NAME_STORAGE_KEY = 'sendrift-web-device-name';

export interface UseSendriftWorkspaceOptions {
  signalingUrl: string;
  showToast: (message: string, tone?: ToastTone, action?: ToastAction) => void;
  onWelcomeRoomMode: (mode: RoomMode) => void;
  onAutoOpenTransferTab: () => void;
}

export function useSendriftWorkspace({
  signalingUrl,
  showToast,
  onWelcomeRoomMode,
  onAutoOpenTransferTab,
}: UseSendriftWorkspaceOptions) {
  const [darkTheme, setDarkTheme] = useState(false);
  const [deviceOs, setDeviceOs] = useState('WEB');
  const [deviceName, setDeviceName] = useState('Web Browser');
  const [editingName, setEditingName] = useState('Web Browser');
  const [connectionStatus, setConnectionStatus] =
    useState<SignalingConnectionStatus>('connecting');
  const [privateRelayEnabled, setPrivateRelayEnabled] = useState(false);
  const [peers, setPeers] = useState<WebPeerDevice[]>([]);
  const [transferState, setTransferState] = useState<TransferState>({ kind: 'Idle' });
  const [historyRecords, setHistoryRecords] = useState<TransferHistoryRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);

  const peersRef = useRef<WebPeerDevice[]>([]);
  const identityRef = useRef({ name: 'Web Browser', os: 'WEB' });
  const signalingRef = useRef<SignalingClient | null>(null);
  const engineRef = useRef<PeerTransferEngine | null>(null);
  const onWelcomeRoomModeRef = useRef(onWelcomeRoomMode);
  const onAutoOpenTransferTabRef = useRef(onAutoOpenTransferTab);

  useEffect(() => {
    peersRef.current = peers;
  }, [peers]);

  useEffect(() => {
    identityRef.current = { name: deviceName, os: deviceOs };
  }, [deviceName, deviceOs]);

  useEffect(() => {
    onWelcomeRoomModeRef.current = onWelcomeRoomMode;
  }, [onWelcomeRoomMode]);

  useEffect(() => {
    onAutoOpenTransferTabRef.current = onAutoOpenTransferTab;
  }, [onAutoOpenTransferTab]);

  const refreshHistory = useCallback(async () => {
    try {
      const records = await historyStore.listRecords();
      setHistoryRecords(records);
    } finally {
      setHistoryLoading(false);
    }
  }, []);

  useEffect(() => {
    void refreshHistory();
    setDarkTheme(document.documentElement.classList.contains('dark'));

    const resolvedOs = detectBrowserOs();
    let resolvedName = `Web (${resolvedOs})`;
    try {
      resolvedName = localStorage.getItem(DEVICE_NAME_STORAGE_KEY) || resolvedName;
    } catch {
      // Private browsing or storage quota errors must not block the session.
    }
    setDeviceOs(resolvedOs);
    setDeviceName(resolvedName);
    setEditingName(resolvedName);
    identityRef.current = { name: resolvedName, os: resolvedOs };

    const initialRoom = readInitialRoomFromUrl();

    let previousTransferKind: TransferState['kind'] = 'Idle';
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => identityRef.current,
      sendSignal: (targetPeerId, payload) => {
        signalingRef.current?.sendSignal(targetPeerId, payload);
      },
      sendRelayControl: (targetPeerId, payload) =>
        signalingRef.current?.sendRelayControl(targetPeerId, payload) ?? false,
      sendRelayBinary: (targetPeerId, chunkFrame) =>
        signalingRef.current?.sendRelayBinary(targetPeerId, chunkFrame) ?? false,
      getRelayBufferedAmount: () => signalingRef.current?.getRelayBufferedAmount() ?? 0,
      historyStore,
      onStateChange: (nextState) => {
        setTransferState(nextState);
        const started =
          nextState.kind === 'Transferring' && previousTransferKind !== nextState.kind;
        if ((started || nextState.kind === 'Completed') && window.innerWidth < 768) {
          onAutoOpenTransferTabRef.current();
        }
        previousTransferKind = nextState.kind;
      },
      onToast: showToast,
      onHistoryUpdated: () => {
        void refreshHistory();
      },
    });
    engineRef.current = engine;

    const client = new SignalingClient({
      signalingUrl,
      deviceName: identityRef.current.name,
      deviceOs: identityRef.current.os,
      roomCode: initialRoom,
      onStatusChange: setConnectionStatus,
      onWelcome: (info) => {
        onWelcomeRoomModeRef.current(info.roomMode);
        setPrivateRelayEnabled(info.privateRelayEnabled);
      },
      onPeersChange: (nextPeers) => {
        engine.handlePeerListChanged(nextPeers);
        setPeers(nextPeers);
      },
      onSignal: (fromPeerId, payload) => {
        void engine.handleSignal(fromPeerId, payload, (id) =>
          peersRef.current.find((p) => p.peerId === id),
        ).catch(() => {
          showToast('Couldn’t establish the connection to the other device.', 'error');
        });
      },
      onRelayControl: (fromPeerId, payload) => {
        engine.handleRelayControl(fromPeerId, payload, (id) =>
          peersRef.current.find((p) => p.peerId === id),
        );
      },
      onRelayBinary: (fromPeerId, payloadBuffer) => {
        engine.handleRelayBinary(fromPeerId, payloadBuffer);
      },
      onError: (message, isLimitError) => {
        showToast(message, 'error', isLimitError ? TRANSFER_LIMITS_ACTION : undefined);
      },
    });
    signalingRef.current = client;
    client.connect();

    return () => {
      client.disconnect();
      engine.destroy();
    };
  }, [signalingUrl, refreshHistory, showToast]);

  const switchRoom = useCallback((roomCode: string | null) => {
    signalingRef.current?.switchRoom(roomCode);
  }, []);

  const saveDeviceName = useCallback(() => {
    const cleaned = editingName.trim() || `Web (${deviceOs})`;
    setDeviceName(cleaned);
    setEditingName(cleaned);
    try {
      localStorage.setItem(DEVICE_NAME_STORAGE_KEY, cleaned);
    } catch {
      // Keep the updated name in memory if storage is unavailable.
    }
    signalingRef.current?.rename(cleaned);
    showToast(`Device name updated to "${cleaned}".`, 'success');
  }, [deviceOs, editingName, showToast]);

  const toggleTheme = useCallback(() => {
    setDarkTheme((prev) => {
      const next = !prev;
      document.documentElement.classList.toggle('dark', next);
      try {
        localStorage.setItem('sendrift-theme', next ? 'dark' : 'light');
      } catch {
        // Keep the current theme for this session.
      }
      return next;
    });
  }, []);

  const prepareSend = useCallback(
    (peer: WebPeerDevice, items: TransferItem[]) => {
      if (peer.transport === 'relay') {
        const totalBytes = items.reduce((sum, item) => sum + item.sizeBytes, 0);
        if (totalBytes > MAX_RELAY_TRANSFER_BYTES) {
          showToast(RELAY_LIMIT_ERROR, 'error', TRANSFER_LIMITS_ACTION);
          return;
        }
      }
      engineRef.current?.prepareSend(peer, items);
    },
    [showToast],
  );

  const confirmSend = useCallback(() => {
    void engineRef.current?.confirmSend();
  }, []);

  const cancelConfirmingSend = useCallback(() => {
    engineRef.current?.cancelConfirmingSend();
  }, []);

  const acceptIncoming = useCallback(() => {
    void engineRef.current?.acceptIncoming();
  }, []);

  const declineIncoming = useCallback(() => {
    void engineRef.current?.declineIncoming();
  }, []);

  const cancelActive = useCallback(() => {
    void engineRef.current?.cancelActive();
  }, []);

  const resetToIdle = useCallback(() => {
    engineRef.current?.resetToIdle();
  }, []);

  const deleteHistoryRecord = useCallback(
    (id: string) => {
      void historyStore.deleteRecord(id).then(refreshHistory);
    },
    [refreshHistory],
  );

  const clearHistory = useCallback(() => {
    void historyStore.clearAll().then(() => {
      void refreshHistory();
      showToast('Transfer history cleared.', 'success');
    });
  }, [refreshHistory, showToast]);

  return {
    darkTheme,
    toggleTheme,
    deviceOs,
    deviceName,
    editingName,
    setEditingName,
    saveDeviceName,
    connectionStatus,
    privateRelayEnabled,
    peers,
    transferState,
    historyRecords,
    historyLoading,
    switchRoom,
    prepareSend,
    confirmSend,
    cancelConfirmingSend,
    acceptIncoming,
    declineIncoming,
    cancelActive,
    resetToIdle,
    deleteHistoryRecord,
    clearHistory,
  };
}
