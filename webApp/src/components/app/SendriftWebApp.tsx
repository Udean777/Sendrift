import { useCallback, useEffect, useRef, useState } from 'react';
import { historyStore } from '../../lib/storage/historyDb';
import {
  type TransferHistoryRecord,
  type TransferItem,
  type TransferState,
  type WebPeerDevice,
  detectBrowserOs,
  generateRoomCode,
} from '../../lib/transfer/models';
import { PeerTransferEngine } from '../../lib/webrtc/peerTransferEngine';
import {
  type RoomMode,
  type SignalingConnectionStatus,
  SignalingClient,
} from '../../lib/webrtc/signalingClient';
import { ApprovalModal } from './ApprovalModal';
import { DevicesPanel } from './DevicesPanel';
import { HistoryPanel } from './HistoryPanel';
import { SendriftModal, SendriftToastViewport, type ToastItem, type ToastTone } from './SendriftOverlays';
import { TransferPanel, TransferStrip } from './TransferPanel';
import { Icon, SendriftLogo } from './WorkspaceUI';

type AppTab = 'devices' | 'transfer' | 'history';

const tabs = [
  { id: 'devices', label: 'Nearby', desktopLabel: 'Nearby & Send', icon: 'radar', activeIcon: 'radar-fill' },
  { id: 'transfer', label: 'Transfers', desktopLabel: 'Transfers', icon: 'sync_alt', activeIcon: 'sync_alt-fill' },
  { id: 'history', label: 'History', desktopLabel: 'History', icon: 'history', activeIcon: 'history-fill' },
] as const;

const DEVICE_NAME_STORAGE_KEY = 'sendrift-web-device-name';

export interface SendriftWebAppProps {
  signalingUrl: string;
}

export function SendriftWebApp({ signalingUrl }: SendriftWebAppProps) {
  const [tab, setTab] = useState<AppTab>('devices');
  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [discoveryPaused, setDiscoveryPaused] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [darkTheme, setDarkTheme] = useState(false);
  const [deviceOs, setDeviceOs] = useState('WEB');
  const [deviceName, setDeviceName] = useState('Web Browser');
  const [editingName, setEditingName] = useState('Web Browser');
  const [roomMode, setRoomMode] = useState<RoomMode>('lan');
  const [activeRoomCode, setActiveRoomCode] = useState<string | null>(null);
  const [roomCodeInput, setRoomCodeInput] = useState('');
  const [connectionStatus, setConnectionStatus] =
    useState<SignalingConnectionStatus>('connecting');
  const [peers, setPeers] = useState<WebPeerDevice[]>([]);
  const [transferState, setTransferState] = useState<TransferState>({ kind: 'Idle' });
  const [historyRecords, setHistoryRecords] = useState<TransferHistoryRecord[]>([]);
  const [historyLoading, setHistoryLoading] = useState(true);
  const [toast, setToast] = useState<ToastItem | null>(null);
  const [toastClosing, setToastClosing] = useState(false);
  const [inviteCopied, setInviteCopied] = useState(false);

  const peersRef = useRef<WebPeerDevice[]>([]);
  const identityRef = useRef({ name: 'Web Browser', os: 'WEB' });
  const signalingRef = useRef<SignalingClient | null>(null);
  const engineRef = useRef<PeerTransferEngine | null>(null);
  const toastTimerRef = useRef<number | null>(null);
  const toastCloseTimerRef = useRef<number | null>(null);
  const toastIdRef = useRef(0);
  const showSidebarBtnRef = useRef<HTMLButtonElement>(null);
  const hideSidebarBtnRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    peersRef.current = peers;
  }, [peers]);

  useEffect(() => {
    identityRef.current = { name: deviceName, os: deviceOs };
  }, [deviceName, deviceOs]);

  const dismissToast = useCallback(() => {
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
      toastTimerRef.current = null;
    }
    if (toastCloseTimerRef.current !== null) {
      window.clearTimeout(toastCloseTimerRef.current);
    }
    setToastClosing(true);
    toastCloseTimerRef.current = window.setTimeout(() => {
      setToast(null);
      setToastClosing(false);
      toastCloseTimerRef.current = null;
    }, 150);
  }, []);

  const scheduleToastDismiss = useCallback(() => {
    if (toastTimerRef.current !== null) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => {
      dismissToast();
    }, 4000);
  }, [dismissToast]);

  const showToast = useCallback((message: string, tone: ToastTone = 'info') => {
    if (toastTimerRef.current !== null) window.clearTimeout(toastTimerRef.current);
    if (toastCloseTimerRef.current !== null) window.clearTimeout(toastCloseTimerRef.current);
    setToastClosing(false);
    toastIdRef.current += 1;
    setToast({ id: toastIdRef.current, text: message, tone });
    scheduleToastDismiss();
  }, [scheduleToastDismiss]);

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
      // Ignore storage error
    }
    setDeviceOs(resolvedOs);
    setDeviceName(resolvedName);
    setEditingName(resolvedName);
    identityRef.current = { name: resolvedName, os: resolvedOs };

    const params = new URLSearchParams(window.location.search);
    const initialRoomRaw = params.get('room')?.trim().toUpperCase() ?? '';
    const initialRoom = /^[A-Z0-9]{6}$/.test(initialRoomRaw) ? initialRoomRaw : null;
    if (initialRoom) {
      setRoomMode('code');
      setActiveRoomCode(initialRoom);
      setRoomCodeInput(initialRoom);
    }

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
        const started = nextState.kind === 'Transferring' && previousTransferKind !== nextState.kind;
        if ((started || nextState.kind === 'Completed') && window.innerWidth < 768) {
          setTab('transfer');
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
      },
      onPeersChange: setPeers,
      onSignal: (fromPeerId, payload) => {
        void engine.handleSignal(fromPeerId, payload, (id) =>
          peersRef.current.find((p) => p.peerId === id),
        );
      },
      onRelayControl: (fromPeerId, payload) => {
        engine.handleRelayControl(fromPeerId, payload, (id) =>
          peersRef.current.find((p) => p.peerId === id),
        );
      },
      onRelayBinary: (fromPeerId, payloadBuffer) => {
        engine.handleRelayBinary(fromPeerId, payloadBuffer);
      },
      onError: showToast,
    });
    signalingRef.current = client;
    client.connect();

    return () => {
      client.disconnect();
      engine.destroy();
    };
  }, [signalingUrl, refreshHistory, showToast]);

  const handleSaveDeviceName = () => {
    const cleaned = editingName.trim() || `Web (${deviceOs})`;
    setDeviceName(cleaned);
    setEditingName(cleaned);
    try {
      localStorage.setItem(DEVICE_NAME_STORAGE_KEY, cleaned);
    } catch {
      // Ignore storage error
    }
    signalingRef.current?.rename(cleaned);
    showToast(`Device name updated to "${cleaned}".`, 'success');
  };

  const handleSwitchToAutoLan = () => {
    setRoomMode('lan');
    setActiveRoomCode(null);
    setRoomCodeInput('');
    signalingRef.current?.switchRoom(null);
    const url = new URL(window.location.href);
    url.searchParams.delete('room');
    window.history.replaceState({}, '', url.toString());
  };

  const handleJoinRoom = (codeInput: string) => {
    const normalized = codeInput.trim().toUpperCase();
    if (!/^[A-Z0-9]{6}$/.test(normalized)) {
      showToast('Room code must be 6 letters or numbers.', 'error');
      return;
    }
    setRoomMode('code');
    setActiveRoomCode(normalized);
    setRoomCodeInput(normalized);
    signalingRef.current?.switchRoom(normalized);
    const url = new URL(window.location.href);
    url.searchParams.set('room', normalized);
    window.history.replaceState({}, '', url.toString());
  };

  const handleGenerateRoom = () => {
    handleJoinRoom(generateRoomCode());
  };

  const handleCopyInviteLink = async () => {
    if (!activeRoomCode) return;
    const url = new URL(window.location.href);
    url.searchParams.set('room', activeRoomCode);
    try {
      await navigator.clipboard.writeText(url.toString());
      setInviteCopied(true);
      window.setTimeout(() => setInviteCopied(false), 2000);
    } catch {
      showToast('Unable to copy link automatically.');
    }
  };

  const toggleTheme = () => {
    const next = !darkTheme;
    document.documentElement.classList.toggle('dark', next);
    setDarkTheme(next);
    try {
      localStorage.setItem('sendrift-theme', next ? 'dark' : 'light');
    } catch {
      // Keep the current theme for this session.
    }
  };

  const connected = connectionStatus === 'connected';
  const busy = ['ConfirmingSend', 'WaitingForPeerApproval', 'AwaitingApproval', 'Transferring'].includes(transferState.kind);
  const discoveryLabel = discoveryPaused ? 'Paused'
    : connected ? `Connected · ${peers.length} nearby`
    : connectionStatus === 'reconnecting' ? 'Reconnecting'
    : connectionStatus === 'disconnected' ? 'Disconnected' : 'Connecting';
  const sidebarStatusLabel = discoveryPaused ? 'Paused'
    : connected ? 'Connected'
    : connectionStatus === 'reconnecting' ? 'Reconnecting'
    : connectionStatus === 'disconnected' ? 'Disconnected' : 'Connecting';
  const networkLabel = activeRoomCode ? `Room ${activeRoomCode}` : 'Local network';
  const recent = historyRecords.find((record) => record.status === 'COMPLETED');
  const workspaceApproval = transferState.kind === 'ConfirmingSend'
    || transferState.kind === 'WaitingForPeerApproval' || transferState.kind === 'AwaitingApproval';
  const activeTransferCount = transferState.kind === 'Transferring' || workspaceApproval ? 1 : 0;
  const liveTransferMetrics = transferState.kind === 'Transferring'
    ? (() => {
        const total = transferState.session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
        const done = transferState.session.items.reduce((sum, item) => sum + item.bytesTransferred, 0);
        const percent = total > 0 ? Math.round(Math.min(1, done / total) * 100) : 0;
        return { isIncoming: transferState.session.isIncoming, label: `${percent}%` };
      })()
    : workspaceApproval
      ? { isIncoming: transferState.session.isIncoming, label: 'Review' }
      : null;
  const showTransferSatellite = liveTransferMetrics !== null && tab !== 'transfer';

  const handleRefreshDiscovery = () => {
    setDiscoveryPaused(false);
    signalingRef.current?.switchRoom(activeRoomCode);
  };

  const message = (
    <SendriftToastViewport
      toast={toast}
      closing={toastClosing}
      onDismiss={dismissToast}
      onPauseAutoDismiss={() => {
        if (toastTimerRef.current !== null) {
          window.clearTimeout(toastTimerRef.current);
          toastTimerRef.current = null;
        }
      }}
      onResumeAutoDismiss={() => {
        if (toast && !toastClosing) scheduleToastDismiss();
      }}
    />
  );

  const handleToggleSidebar = (open: boolean) => {
    setSidebarOpen(open);
    window.requestAnimationFrame(() => {
      if (open) {
        hideSidebarBtnRef.current?.focus();
      } else {
        showSidebarBtnRef.current?.focus();
      }
    });
  };

  return (
    <div className="sr-workspace" data-view={tab} data-sidebar-open={sidebarOpen}>
      <h1 className="sr-only">Sendrift</h1>
      {/* Tablet & Desktop Hideable Left Navigation Sidebar */}
      <aside
        id="workspace-sidebar"
        className="sr-sidebar"
        aria-label="Workspace navigation"
        data-collapsed={!sidebarOpen}
        aria-hidden={!sidebarOpen}
        inert={!sidebarOpen}
      >
        <div className="sr-sidebar-top">
          <div className="sr-sidebar-brand-row">
            <div className="sr-column sr-identity">
              <button
                type="button"
                className="sr-identity-link sr-label sr-muted sr-truncate"
                onClick={() => setSettingsOpen(true)}
                aria-label={`Device and connection settings for ${deviceName}`}
                title={`${deviceName} · ${networkLabel}`}
              >
                {deviceName}
              </button>
              <span className="sr-inline">
                <SendriftLogo size={26} />
                <span className="sr-sidebar-brand" aria-hidden="true">Sendrift</span>
              </span>
            </div>
            <button
              ref={hideSidebarBtnRef}
              type="button"
              className="sr-icon-button sr-sidebar-close"
              aria-label="Hide sidebar"
              onClick={() => handleToggleSidebar(false)}
            >
              <Icon name="left_panel_close" />
            </button>
          </div>

          <nav className="sr-sidebar-nav" aria-label="Primary navigation">
            {tabs.map((item) => (
              <button
                key={item.id}
                type="button"
                aria-current={tab === item.id ? 'page' : undefined}
                onClick={() => setTab(item.id)}
              >
                <span className="sr-inline">
                  <Icon name={tab === item.id ? item.activeIcon : item.icon} size={18} />
                  <span>{item.desktopLabel}</span>
                </span>
                {item.id === 'transfer' && activeTransferCount > 0 && (
                  <span className="sr-nav-count sr-numbers" aria-label={`${activeTransferCount} active transfer`}>
                    {activeTransferCount}
                  </span>
                )}
              </button>
            ))}
          </nav>
        </div>

        <div className="sr-sidebar-discovery">
          <div className="sr-between">
            <span className={`sr-badge ${connected && !discoveryPaused ? 'sr-good' : 'sr-warning'}`}>
              <span className="sr-status-dot" aria-hidden="true" />
              {sidebarStatusLabel}
            </span>
            <span className="sr-label sr-muted sr-numbers">
              {peers.length} {peers.length === 1 ? 'peer' : 'peers'}
            </span>
          </div>
          <div className="sr-sidebar-discovery-actions">
            <button
              type="button"
              className="sr-pill-button"
              onClick={() => setDiscoveryPaused(!discoveryPaused)}
            >
              {discoveryPaused ? 'Resume' : 'Pause'}
            </button>
            <button
              type="button"
              className="sr-pill-button"
              disabled={busy}
              onClick={handleRefreshDiscovery}
            >
              Refresh
            </button>
          </div>
        </div>
      </aside>

      {/* Main Workspace Column */}
      <div className="sr-workspace-column">
        {/* Tablet & Desktop Top Bar */}
        <div className="sr-topbar">
          <div className="sr-inline sr-gap-md">
            {!sidebarOpen && (
              <>
                <button
                  ref={showSidebarBtnRef}
                  type="button"
                  className="sr-icon-button"
                  aria-label="Show sidebar"
                  aria-expanded={false}
                  aria-controls="workspace-sidebar"
                  onClick={() => handleToggleSidebar(true)}
                >
                  <Icon name="dock_to_left" size={18} />
                </button>
                <span className="sr-inline">
                  <SendriftLogo size={26} />
                  <span className="sr-topbar-brand" aria-hidden="true">Sendrift</span>
                </span>
              </>
            )}
          </div>

          <div className="sr-inline">
            <button
              type="button"
              className="sr-topbar-meta sr-label sr-muted"
              onClick={() => setSettingsOpen(true)}
              aria-label={`Device and connection settings for ${deviceName}`}
            >
              <Icon name="settings" size={16} />
              <span>{networkLabel} · WebRTC P2P</span>
            </button>
            <button
              type="button"
              className="sr-icon-button"
              aria-label={darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
              onClick={toggleTheme}
            >
              <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} />
            </button>
          </div>
        </div>

        {/* Mobile Header */}
        <header className="sr-workspace-header">
          <div className="sr-mobile-header-top">
            <span className="sr-inline sr-mobile-brand">
              <SendriftLogo size={30} />
              <span className="sr-brand" aria-hidden="true">Sendrift</span>
            </span>
            <div className="sr-inline sr-mobile-header-actions">
              {tab === 'devices' && (
                <button type="button" className="sr-icon-button" aria-label="Refresh nearby devices"
                  disabled={busy} onClick={handleRefreshDiscovery}>
                  <Icon name="refresh" size={18} />
                </button>
              )}
              <button type="button" className="sr-icon-button" aria-label={`Device and connection settings for ${deviceName}`}
                onClick={() => setSettingsOpen(true)}>
                <Icon name="settings" size={18} />
              </button>
              <button type="button" className="sr-icon-button"
                aria-label={darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
                onClick={toggleTheme}>
                <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} size={18} />
              </button>
            </div>
          </div>
          <div className="sr-mobile-header-meta">
            <button type="button" className="sr-identity-link sr-label sr-muted sr-truncate"
              onClick={() => setSettingsOpen(true)} aria-label={`Device and connection settings for ${deviceName}`}
              title={`${deviceName} · ${networkLabel}`}>
              {deviceName} · {networkLabel}
            </button>
            {tab === 'history' ? (
              <span className="sr-badge sr-good"><Icon name="cloud_done" size={14} />Local · History</span>
            ) : tab === 'devices' ? (
              <button type="button" className={`sr-badge sr-discovery ${connected && !discoveryPaused ? 'sr-good' : 'sr-warning'}`}
                aria-label={`${discoveryPaused ? 'Resume' : 'Pause'} discovery. ${discoveryLabel}`}
                onClick={() => setDiscoveryPaused(!discoveryPaused)}>
                <Icon name={discoveryPaused ? 'play_arrow' : 'pause'} size={14} />{discoveryLabel}
              </button>
            ) : (
              <span className={`sr-badge ${connected && !discoveryPaused ? 'sr-good' : 'sr-warning'}`}>
                <Icon name="wifi" size={14} />{discoveryLabel}
              </span>
            )}
          </div>
        </header>

        <div className="sr-main" id="workspace-content">
          {tab === 'devices' && (
            <div key="devices" className="sr-nearby-layout sr-panel-enter">
              <div className="sr-split-left">
                <DevicesPanel peers={peers} paused={discoveryPaused} connectionStatus={connectionStatus} roomCode={activeRoomCode}
                  busy={busy} onOpenSettings={() => setSettingsOpen(true)}
                  onSendItems={(peer, items: TransferItem[]) => engineRef.current?.prepareSend(peer, items)} />
                <div className="sr-mobile-only">
                  <TransferStrip state={transferState} onOpen={() => setTab('transfer')} />
                </div>
              </div>
              <aside className="sr-split-right" aria-label="Active and recent transfers">
                <TransferPanel
                  inline
                  state={transferState}
                  recent={recent}
                  recentRecords={historyRecords}
                  onCancel={() => void engineRef.current?.cancelActive()}
                  onReset={() => engineRef.current?.resetToIdle()}
                  onNavigateDevices={() => setTab('devices')}
                  onNavigateHistory={() => setTab('history')}
                />
              </aside>
            </div>
          )}
          {tab === 'transfer' && (
            <div key="transfer" className="sr-panel-container sr-panel-enter">
              <TransferPanel state={transferState} recent={recent} recentRecords={historyRecords}
                onCancel={() => void engineRef.current?.cancelActive()}
                onReset={() => engineRef.current?.resetToIdle()}
                onNavigateDevices={() => setTab('devices')}
                onNavigateHistory={() => setTab('history')} />
            </div>
          )}
          {tab === 'history' && (
            <div key="history" className="sr-panel-container sr-panel-enter">
              <HistoryPanel records={historyRecords} loading={historyLoading}
                onDeleteRecord={(id) => void historyStore.deleteRecord(id).then(refreshHistory)}
                onClearAll={() => void historyStore.clearAll().then(() => {
                  void refreshHistory();
                  showToast('Transfer history cleared.', 'success');
                })} />
            </div>
          )}
        </div>

        {/* Mobile Floating Split Capsule + Transfer Satellite Dock */}
        <div className="sr-dock-wrap">
          <div className="sr-dock-row">
            <nav className={`sr-workspace-nav ${showTransferSatellite ? 'sr-nav-compact' : ''}`} aria-label="Mobile navigation">
              {tabs.map((item) => {
                const active = tab === item.id;
                return (
                  <button key={item.id} type="button" aria-current={active ? 'page' : undefined}
                    aria-label={item.id === 'transfer' && activeTransferCount > 0 ? `${item.label}, ${activeTransferCount} active` : item.label}
                    onClick={() => setTab(item.id)}>
                    <Icon name={active ? item.activeIcon : item.icon} size={18} />
                    <span className="sr-nav-lbl">{item.label}</span>
                    {item.id === 'transfer' && activeTransferCount > 0 && !showTransferSatellite && (
                      <span className="sr-nav-count sr-numbers" aria-label={`${activeTransferCount} active`}>
                        {activeTransferCount}
                      </span>
                    )}
                  </button>
                );
              })}
            </nav>

            {showTransferSatellite && liveTransferMetrics && (
              <button
                type="button"
                className="sr-dock-satellite"
                aria-label={`Open active transfer (${liveTransferMetrics.label})`}
                onClick={() => setTab('transfer')}
              >
                <Icon name={liveTransferMetrics.isIncoming ? 'download' : 'upload'} size={16} />
                <span className="sr-dock-satellite-pct sr-numbers">{liveTransferMetrics.label}</span>
              </button>
            )}
          </div>
        </div>
      </div>

      {message}

      <SendriftModal
        open={settingsOpen && !workspaceApproval}
        titleId="workspace-settings"
        variant="sheet"
        closeOnBackdrop
        onClose={() => setSettingsOpen(false)}
      >
        <div className="sr-form">
          <div className="sr-between">
            <h2 id="workspace-settings" className="sr-headline">Device and connection</h2>
            <button type="button" className="sr-icon-button" aria-label="Close settings" onClick={() => setSettingsOpen(false)}><Icon name="close" /></button>
          </div>
          <form className="sr-section" onSubmit={(event) => { event.preventDefault(); handleSaveDeviceName(); }}>
            <label className="sr-text-label" htmlFor="workspace-device-name">Device name</label>
            <div className="sr-settings-row">
              <input id="workspace-device-name" value={editingName} maxLength={48}
                onChange={(event) => setEditingName(event.target.value)} />
              <button className="sr-button" type="submit">Save name</button>
            </div>
          </form>
          <div className="sr-section">
            <h3 className="sr-text-label">Connection · {networkLabel}</h3>
            <div className="sr-settings-row">
              <button type="button" className={`sr-button ${roomMode === 'lan' ? 'sr-primary' : ''}`}
                disabled={busy} onClick={handleSwitchToAutoLan}>Local network</button>
              <button type="button" className="sr-button" disabled={busy} onClick={handleGenerateRoom}>New room code</button>
            </div>
            <form className="sr-section" onSubmit={(event) => { event.preventDefault(); handleJoinRoom(roomCodeInput); }}>
              <label className="sr-text-label" htmlFor="workspace-room-code">Room code</label>
              <div className="sr-settings-row">
                <input id="workspace-room-code" value={roomCodeInput} maxLength={6} placeholder="6-character code"
                  onChange={(event) => setRoomCodeInput(event.target.value.toUpperCase())} />
                <button className="sr-button" type="submit" disabled={busy}>Join</button>
              </div>
            </form>
            {activeRoomCode && <button type="button" className="sr-button" onClick={() => void handleCopyInviteLink()}>
              <Icon name="link" />{inviteCopied ? 'Invite link copied' : 'Copy invite link'}
            </button>}
          </div>
          <div className="sr-between">
            <button type="button" className="sr-button" onClick={toggleTheme}>
              <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} />{darkTheme ? 'Light theme' : 'Dark theme'}
            </button>
            <a href="/" className="sr-text-button">Sendrift website <Icon name="arrow_outward" /></a>
          </div>
        </div>
      </SendriftModal>

      <ApprovalModal state={transferState} deviceName={deviceName} deviceOs={deviceOs}
        onConfirmSend={() => { setSettingsOpen(false); void engineRef.current?.confirmSend(); }}
        onCancelConfirmingSend={() => engineRef.current?.cancelConfirmingSend()}
        onAcceptIncoming={() => { setSettingsOpen(false); void engineRef.current?.acceptIncoming(); }}
        onDeclineIncoming={() => void engineRef.current?.declineIncoming()}
        onCancelActive={() => void engineRef.current?.cancelActive()}
      />
    </div>
  );
}
