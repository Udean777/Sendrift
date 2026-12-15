import { useCallback, useEffect, useRef, useState } from 'react';
import { historyStore } from '../../../lib/storage/historyDb';
import {
  MAX_RELAY_TRANSFER_BYTES,
  type TransferHistoryRecord,
  type TransferItem,
  type TransferState,
  type WebPeerDevice,
  detectBrowserOs,
} from '../../../lib/transfer/models';
import { zipTransferItems } from '../../../lib/transfer/zipBundle';
import { PeerTransferEngine } from '../../../lib/webrtc/peerTransferEngine';
import {
  RELAY_LIMIT_ERROR,
  type RoomMode,
  type SignalingConnectionStatus,
  SignalingClient,
} from '../../../lib/webrtc/signalingClient';
import type { ToastAction, ToastTone } from '../shell/SendriftOverlays';
import { readInitialRoomFromUrl } from './useRoomNavigation';

const TRANSFER_LIMITS_ACTION: ToastAction = {
  label: 'Learn more',
  href: '/how-it-works#transfer-limits',
};

const DEVICE_NAME_STORAGE_KEY = 'sendrift-web-device-name';

export interface UseSendriftWorkspaceOptions {
  signalingUrl: string;
  showToast: (message: string, tone?: ToastTone, action?: ToastAction) => void;
  onAutoOpenTransferTab: () => void;
}

export function useSendriftWorkspace({
  signalingUrl,
  showToast,
  onAutoOpenTransferTab,
}: UseSendriftWorkspaceOptions) {
  const [darkTheme, setDarkTheme] = useState(false);
  const [deviceOs, setDeviceOs] = useState('WEB');
  const [deviceName, setDeviceName] = useState('Web Browser');
  const [editingName, setEditingName] = useState('Web Browser');
  const [connectionStatus, setConnectionStatus] =
    useState<SignalingConnectionStatus>('connecting');
  const [roomMode, setRoomMode] = useState<RoomMode>('lan');
  const [privateRelayEnabled, setPrivateRelayEnabled] = useState(false);
  const [peers, setPeers] = useState<WebPeerDevice[]>([]);
  const [transferState, setTransferState] = useState<TransferState>({ kind: 'Idle' });
  const [historyRecords, setHistoryRecords] = useState<TransferHistoryRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);

  const peersRef = useRef<WebPeerDevice[]>([]);
  const identityRef = useRef({ name: 'Web Browser', os: 'WEB' });
  const signalingRef = useRef<SignalingClient | null>(null);
  const engineRef = useRef<PeerTransferEngine | null>(null);
  const onAutoOpenTransferTabRef = useRef(onAutoOpenTransferTab);

  useEffect(() => {
    peersRef.current = peers;
  }, [peers]);

  useEffect(() => {
    identityRef.current = { name: deviceName, os: deviceOs };
  }, [deviceName, deviceOs]);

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
    if (window.location.search.includes('shared=1') && 'caches' in window) {
      void (async () => {
        try {
          const cache = await caches.open('sendrift-share-v1');
          const metaResp = await cache.match('/_shared/meta');
          if (metaResp) {
            const { count } = (await metaResp.json()) as { count?: number };
            if (typeof count === 'number' && count > 0) {
              showToast(`Ready to send ${count} shared ${count === 1 ? 'file' : 'files'}. Pick a device.`, 'info');
            }
          }
          await caches.delete('sendrift-share-v1');
        } catch {
          // Ignore unavailable share cache
        } finally {
          const url = new URL(window.location.href);
          url.searchParams.delete('shared');
          window.history.replaceState({}, '', url.toString());
        }
      })();
    }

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
        setRoomMode(info.roomMode);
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

    // Release discovery when leaving the document, including back/forward cache entry.
    const onPageHide = () => client.disconnect();
    const onPageShow = (event: PageTransitionEvent) => {
      if (event.persisted) client.connect();
    };
    window.addEventListener('pagehide', onPageHide);
    window.addEventListener('pageshow', onPageShow);

    return () => {
      window.removeEventListener('pagehide', onPageHide);
      window.removeEventListener('pageshow', onPageShow);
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

  const prepareSend = useCallback((peer: WebPeerDevice, items: TransferItem[]) => {
    engineRef.current?.prepareSend(peer, items);
  }, []);

  const removeStagedItem = useCallback((itemId: string) => {
    const current = engineRef.current?.getState();
    if (current?.kind !== 'ConfirmingSend') return;
    const next = current.session.items.filter((item) => item.id !== itemId);
    if (next.length > 0) {
      engineRef.current?.updateConfirmingItems(next);
    }
  }, []);

  const compressStagedItems = useCallback(async () => {
    const current = engineRef.current?.getState();
    if (current?.kind !== 'ConfirmingSend') return;
    try {
      const zipped = await zipTransferItems(current.session.items);
      const nonFiles = current.session.items.filter((item) => !item.file);
      engineRef.current?.updateConfirmingItems([zipped, ...nonFiles]);
    } catch {
      showToast('Couldn’t compress those files.', 'error');
    }
  }, [showToast]);

  const confirmSend = useCallback(() => {
    const current = engineRef.current?.getState();
    if (current?.kind === 'ConfirmingSend' && current.session.peer.transport === 'relay') {
      const totalBytes = current.session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
      if (totalBytes > MAX_RELAY_TRANSFER_BYTES) {
        showToast(RELAY_LIMIT_ERROR, 'error', TRANSFER_LIMITS_ACTION);
        return;
      }
    }
    void engineRef.current?.confirmSend();
  }, [showToast]);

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
    roomMode,
    privateRelayEnabled,
    peers,
    transferState,
    historyRecords,
    historyLoading,
    switchRoom,
    prepareSend,
    removeStagedItem,
    compressStagedItems,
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
