import { useCallback, useRef, useState } from 'react';
import {
  getLiveTransferMetrics,
  isTransferApprovalPending,
  isTransferBusy,
} from '../../lib/transfer/models';
import type { RoomMode } from '../../lib/webrtc/signalingClient';
import { ApprovalModal } from './ApprovalModal';
import { DevicesPanel } from './DevicesPanel';
import { HistoryPanel } from './HistoryPanel';
import { SendriftToastViewport } from './SendriftOverlays';
import { SettingsModal } from './SettingsModal';
import { TransferPanel, TransferStrip } from './TransferPanel';
import { WorkspaceErrorBoundary } from './WorkspaceErrorBoundary';
import { WorkspaceHeader } from './WorkspaceHeader';
import { type AppTab, WORKSPACE_TABS, WorkspaceSidebar } from './WorkspaceSidebar';
import { Icon } from './WorkspaceUI';
import { useRoomNavigation } from './hooks/useRoomNavigation';
import { useSendriftWorkspace } from './hooks/useSendriftWorkspace';
import { useToastQueue } from './hooks/useToastQueue';

export interface SendriftWebAppProps {
  signalingUrl: string;
}

export function SendriftWebApp(props: SendriftWebAppProps) {
  return (
    <WorkspaceErrorBoundary>
      <SendriftWorkspace {...props} />
    </WorkspaceErrorBoundary>
  );
}

function SendriftWorkspace({ signalingUrl }: SendriftWebAppProps) {
  const [tab, setTab] = useState<AppTab>('devices');
  const [sidebarOpen, setSidebarOpen] = useState(true);
  const [discoveryPaused, setDiscoveryPaused] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);

  const showSidebarBtnRef = useRef<HTMLButtonElement>(null);
  const hideSidebarBtnRef = useRef<HTMLButtonElement>(null);
  const setRoomModeRef = useRef<(mode: RoomMode) => void>(() => undefined);

  const toastQueue = useToastQueue();
  const handleAutoOpenTransferTab = useCallback(() => setTab('transfer'), []);
  const handleWelcomeRoomMode = useCallback((mode: RoomMode) => {
    setRoomModeRef.current(mode);
  }, []);

  const workspace = useSendriftWorkspace({
    signalingUrl,
    showToast: toastQueue.showToast,
    onWelcomeRoomMode: handleWelcomeRoomMode,
    onAutoOpenTransferTab: handleAutoOpenTransferTab,
  });

  const room = useRoomNavigation({
    signalingUrl,
    privateRelayEnabled: workspace.privateRelayEnabled,
    onSwitchRoom: workspace.switchRoom,
    onToast: toastQueue.showToast,
  });
  setRoomModeRef.current = room.setRoomMode;

  const connected = workspace.connectionStatus === 'connected';
  const busy = isTransferBusy(workspace.transferState);
  const workspaceApproval = isTransferApprovalPending(workspace.transferState);
  const activeTransferCount =
    workspace.transferState.kind === 'Transferring' || workspaceApproval ? 1 : 0;
  const liveTransferMetrics = getLiveTransferMetrics(workspace.transferState);
  const showTransferSatellite = liveTransferMetrics !== null && tab !== 'transfer';

  const discoveryLabel = discoveryPaused
    ? 'Paused'
    : connected
      ? `Connected · ${workspace.peers.length} nearby`
      : workspace.connectionStatus === 'reconnecting'
        ? 'Reconnecting'
        : workspace.connectionStatus === 'disconnected'
          ? 'Disconnected'
          : 'Connecting';
  const sidebarStatusLabel = discoveryPaused
    ? 'Paused'
    : connected
      ? 'Connected'
      : workspace.connectionStatus === 'reconnecting'
        ? 'Reconnecting'
        : workspace.connectionStatus === 'disconnected'
          ? 'Disconnected'
          : 'Connecting';
  const networkLabel = room.privateRoom ? 'Private room' : room.activeRoomCode ? `Room ${room.activeRoomCode}` : 'Local network';
  const recent = workspace.historyRecords.find((record) => record.status === 'COMPLETED');

  const handleRefreshDiscovery = () => {
    setDiscoveryPaused(false);
    workspace.switchRoom(room.activeRoomCode);
  };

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
      <WorkspaceSidebar
        open={sidebarOpen}
        tab={tab}
        deviceName={workspace.deviceName}
        networkLabel={networkLabel}
        connected={connected}
        discoveryPaused={discoveryPaused}
        sidebarStatusLabel={sidebarStatusLabel}
        peerCount={workspace.peers.length}
        activeTransferCount={activeTransferCount}
        busy={busy}
        hideSidebarBtnRef={hideSidebarBtnRef}
        onSelectTab={setTab}
        onToggleSidebar={handleToggleSidebar}
        onOpenSettings={() => setSettingsOpen(true)}
        onToggleDiscoveryPaused={() => setDiscoveryPaused((paused) => !paused)}
        onRefreshDiscovery={handleRefreshDiscovery}
      />

      <div className="sr-workspace-column">
        <WorkspaceHeader
          tab={tab}
          sidebarOpen={sidebarOpen}
          deviceName={workspace.deviceName}
          networkLabel={networkLabel}
          darkTheme={workspace.darkTheme}
          connected={connected}
          discoveryPaused={discoveryPaused}
          discoveryLabel={discoveryLabel}
          busy={busy}
          showSidebarBtnRef={showSidebarBtnRef}
          onShowSidebar={() => handleToggleSidebar(true)}
          onOpenSettings={() => setSettingsOpen(true)}
          onToggleTheme={workspace.toggleTheme}
          onToggleDiscoveryPaused={() => setDiscoveryPaused((paused) => !paused)}
          onRefreshDiscovery={handleRefreshDiscovery}
        />

        <div className="sr-main" id="workspace-content">
          {tab === 'devices' && (
            <div key="devices" className="sr-nearby-layout sr-panel-enter">
              <div className="sr-split-left">
                <DevicesPanel
                  peers={workspace.peers}
                  paused={discoveryPaused}
                  connectionStatus={workspace.connectionStatus}
                  roomCode={room.privateRoom ? 'Private' : room.activeRoomCode}
                  busy={busy}
                  onOpenSettings={() => setSettingsOpen(true)}
                  onSendItems={workspace.prepareSend}
                />
                <div className="sr-mobile-only">
                  <TransferStrip state={workspace.transferState} onOpen={() => setTab('transfer')} />
                </div>
              </div>
              <aside className="sr-split-right" aria-label="Active and recent transfers">
                <TransferPanel
                  inline
                  state={workspace.transferState}
                  recent={recent}
                  recentRecords={workspace.historyRecords}
                  onCancel={workspace.cancelActive}
                  onReset={workspace.resetToIdle}
                  onNavigateDevices={() => setTab('devices')}
                  onNavigateHistory={() => setTab('history')}
                />
              </aside>
            </div>
          )}
          {tab === 'transfer' && (
            <div key="transfer" className="sr-panel-container sr-panel-enter">
              <TransferPanel
                state={workspace.transferState}
                recent={recent}
                recentRecords={workspace.historyRecords}
                onCancel={workspace.cancelActive}
                onReset={workspace.resetToIdle}
                onNavigateDevices={() => setTab('devices')}
                onNavigateHistory={() => setTab('history')}
              />
            </div>
          )}
          {tab === 'history' && (
            <div key="history" className="sr-panel-container sr-panel-enter">
              <HistoryPanel
                records={workspace.historyRecords}
                loading={workspace.historyLoading}
                onDeleteRecord={workspace.deleteHistoryRecord}
                onClearAll={workspace.clearHistory}
              />
            </div>
          )}
        </div>

        <div className="sr-dock-wrap">
          <div className="sr-dock-row">
            <nav
              className={`sr-workspace-nav ${showTransferSatellite ? 'sr-nav-compact' : ''}`}
              aria-label="Mobile navigation"
            >
              {WORKSPACE_TABS.map((item) => {
                const active = tab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    aria-current={active ? 'page' : undefined}
                    aria-label={
                      item.id === 'transfer' && activeTransferCount > 0
                        ? `${item.label}, ${activeTransferCount} active`
                        : item.label
                    }
                    onClick={() => setTab(item.id)}
                  >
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

      <SendriftToastViewport
        toast={toastQueue.toast}
        closing={toastQueue.toastClosing}
        onDismiss={toastQueue.dismissToast}
        onPauseAutoDismiss={toastQueue.pauseAutoDismiss}
        onResumeAutoDismiss={toastQueue.resumeAutoDismiss}
      />

      <SettingsModal
        open={settingsOpen && !workspaceApproval}
        editingName={workspace.editingName}
        networkLabel={networkLabel}
        roomMode={room.roomMode}
        roomCodeInput={room.roomCodeInput}
        canCopyInvite={Boolean(room.inviteQr || (room.activeRoomCode && !room.privateRoom))}
        inviteQr={room.inviteQr}
        privateRelayEnabled={workspace.privateRelayEnabled}
        onCopyInviteCode={room.copyInviteCode}
        inviteCopied={room.inviteCopied}
        darkTheme={workspace.darkTheme}
        busy={busy}
        onClose={() => setSettingsOpen(false)}
        onChangeEditingName={workspace.setEditingName}
        onSaveDeviceName={workspace.saveDeviceName}
        onSwitchToAutoLan={room.switchToAutoLan}
        onGenerateRoom={room.generateRoom}
        onChangeRoomCodeInput={room.setRoomCodeInput}
        onJoinRoom={room.joinRoom}
        onCopyInviteLink={() => void room.copyInviteLink()}
        onToggleTheme={workspace.toggleTheme}
      />

      <ApprovalModal
        state={workspace.transferState}
        deviceName={workspace.deviceName}
        deviceOs={workspace.deviceOs}
        onConfirmSend={() => {
          setSettingsOpen(false);
          workspace.confirmSend();
        }}
        onCancelConfirmingSend={workspace.cancelConfirmingSend}
        onAcceptIncoming={() => {
          setSettingsOpen(false);
          workspace.acceptIncoming();
        }}
        onDeclineIncoming={workspace.declineIncoming}
        onCancelActive={workspace.cancelActive}
      />
    </div>
  );
}
