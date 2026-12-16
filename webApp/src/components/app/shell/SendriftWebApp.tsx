import { MotionConfig, motion } from 'motion/react';
import { useCallback, useState } from 'react';
import {
  getLiveTransferMetrics,
  isTransferApprovalPending,
  isTransferBusy,
} from '../../../lib/transfer/models';
import { ApprovalModal } from '../modals/ApprovalModal';
import { DevicesPanel } from '../devices/DevicesPanel';
import { HistoryPanel } from '../history/HistoryPanel';
import { isPrivateRelaySupported } from '../../../lib/webrtc/privateRelay';
import { SendriftModal, SendriftToastViewport } from './SendriftOverlays';
import { SettingsModal, type SettingsTab } from '../modals/SettingsModal';
import { TransferPanel } from '../transfer/TransferPanel';
import { WorkspaceErrorBoundary } from './WorkspaceErrorBoundary';
import { type AppTab, WORKSPACE_TABS } from './WorkspaceSidebar';
import { Icon } from '../common/WorkspaceUI';
import { useRoomNavigation } from '../hooks/useRoomNavigation';
import { useSendriftWorkspace } from '../hooks/useSendriftWorkspace';
import { promptNativeInstall } from '../../../lib/pwa/installPrompt';
import { usePwaInstall } from '../hooks/usePwaInstall';
import { useToastQueue } from '../hooks/useToastQueue';

export interface SendriftWebAppProps {
  signalingUrl: string;
}

export function SendriftWebApp(props: SendriftWebAppProps) {
  return (
    <WorkspaceErrorBoundary>
      <MotionConfig reducedMotion="user">
        <SendriftWorkspace {...props} />
      </MotionConfig>
    </WorkspaceErrorBoundary>
  );
}

function SendriftWorkspace({ signalingUrl }: SendriftWebAppProps) {
  const [tab, setTab] = useState<AppTab>('devices');
  const [draft, setDraft] = useState(0);
  const [discoveryPaused, setDiscoveryPaused] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [settingsTab, setSettingsTab] = useState<SettingsTab>('device');

  const openSettings = useCallback((initialTab: SettingsTab = 'device') => {
    setSettingsTab(initialTab);
    setSettingsOpen(true);
  }, []);

  const toastQueue = useToastQueue();
  const handleAutoOpenTransferTab = useCallback(() => setTab('transfer'), []);

  const workspace = useSendriftWorkspace({
    signalingUrl,
    showToast: toastQueue.showToast,
    onAutoOpenTransferTab: handleAutoOpenTransferTab,
  });

  const room = useRoomNavigation({
    signalingUrl,
    privateRelayEnabled: workspace.privateRelayEnabled,
    welcomeRoomMode: workspace.roomMode,
    onSwitchRoom: workspace.switchRoom,
    onToast: toastQueue.showToast,
  });

  const connected = workspace.connectionStatus === 'connected';
  const busy = isTransferBusy(workspace.transferState);
  const { strategy } = usePwaInstall();
  const [showInstallGuide, setShowInstallGuide] = useState(false);

  const safariGuide = strategy === 'ios-safari' || strategy === 'mac-safari';
  const guideTitle = strategy === 'mac-safari' ? 'Add to Dock' : 'Add to Home Screen';
  const installAvailable = strategy === 'native-prompt' || safariGuide;
  const onInstall = installAvailable
    ? () => {
        if (strategy === 'native-prompt') void promptNativeInstall();
        else setShowInstallGuide(true);
      }
    : undefined;

  const workspaceApproval = isTransferApprovalPending(workspace.transferState);
  const activeTransferCount = workspace.transferState.kind === 'Transferring' || workspaceApproval ? 1 : 0;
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
  const networkLabel = room.privateRoom
    ? 'Private room'
    : room.activeRoomCode
      ? `Room ${room.activeRoomCode}`
      : 'Local network';
  const recent = workspace.historyRecords.find((record) => record.status === 'COMPLETED');

  const handleRefreshDiscovery = () => {
    setDiscoveryPaused(false);
    workspace.switchRoom(room.activeRoomCode);
  };

  return (
    <div className="sr-workspace station" data-view={tab}>
      <div className="sr-workspace-column">
        <header className="station-bar">
          <h1>
            <a href="/">
              <img src="/favicon.svg" alt="" width="36" height="36" />
              Sendrift
            </a>
          </h1>
          <nav aria-label="Workspace">
            {WORKSPACE_TABS.map((item) => (
              <button
                key={item.id}
                aria-current={tab === item.id ? 'page' : undefined}
                onClick={() => setTab(item.id)}
              >
                {tab === item.id && (
                  <motion.span
                    aria-hidden="true"
                    layoutId="workspace-tab"
                    className="mode-marker"
                    transition={{ type: 'spring', stiffness: 410, damping: 34 }}
                  />
                )}
                <Icon name={item.icon} size={18} />
                {item.id === 'devices' ? 'Share' : item.label}
                {item.id === 'transfer' &&
                  (showTransferSatellite ? liveTransferMetrics.label : activeTransferCount ? ' (1)' : '')}
              </button>
            ))}
          </nav>
          <div>
            {onInstall && (
              <button onClick={onInstall} aria-label={safariGuide ? 'How to install' : 'Install app'}>
                <Icon name="download" size={20} />
              </button>
            )}
            <button
              onClick={workspace.toggleTheme}
              aria-label={workspace.darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
            >
              <Icon name={workspace.darkTheme ? 'light_mode' : 'dark_mode'} size={20} />
            </button>
            <button aria-label="Settings" onClick={() => openSettings()}>
              <Icon name="settings" size={21} />
            </button>
          </div>
        </header>
        <div className="sr-main" id="workspace-content">
          <div hidden={tab !== 'devices'}>
            <div className="station-identity">
              <button onClick={() => openSettings()}>{workspace.deviceName}</button>
              <button onClick={() => openSettings('connection')}>{networkLabel}</button>
              <button
                disabled={busy}
                onClick={() => setDiscoveryPaused(!discoveryPaused)}
                aria-label={discoveryPaused ? 'Resume discovery' : 'Pause discovery'}
              >
                <Icon name={discoveryPaused ? 'play_arrow' : 'pause'} />
                {discoveryLabel}
              </button>
              <button aria-label="Refresh discovery" disabled={busy} onClick={handleRefreshDiscovery}>
                <Icon name="refresh" size={18} />
              </button>
            </div>
            <DevicesPanel
              key={draft}
              peers={workspace.peers}
              paused={discoveryPaused}
              connectionStatus={workspace.connectionStatus}
              busy={busy}
              onOpenSettings={() => openSettings('connection')}
              onSendItems={workspace.prepareSend}
            />
          </div>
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
      </div>

      <SendriftToastViewport
        toast={toastQueue.toast}
        closing={toastQueue.toastClosing}
        onDismiss={toastQueue.dismissToast}
        onPauseAutoDismiss={toastQueue.pauseAutoDismiss}
        onResumeAutoDismiss={toastQueue.resumeAutoDismiss}
      />

      <SendriftModal
        open={showInstallGuide && !workspaceApproval}
        titleId="workspace-pwa-install"
        variant="sheet"
        onClose={() => setShowInstallGuide(false)}
        closeOnBackdrop
      >
        <div className="sr-modal-shell">
          <header className="sr-modal-header">
            <div className="sr-column sr-modal-heading">
              <h2 id="workspace-pwa-install" className="sr-headline">
                {guideTitle}
              </h2>
              <span className="sr-small sr-muted">Install Sendrift as a standalone app</span>
            </div>
            <button
              type="button"
              className="sr-icon-button sr-modal-close"
              aria-label="Close installation instructions"
              onClick={() => setShowInstallGuide(false)}
            >
              <Icon name="close" size={18} />
            </button>
          </header>
          <div className="sr-modal-body">
            <SafariInstallInstructions mac={strategy === 'mac-safari'} />
          </div>
          <footer className="sr-modal-footer">
            <button type="button" className="sr-button sr-primary" onClick={() => setShowInstallGuide(false)}>
              Got it
            </button>
          </footer>
        </div>
      </SendriftModal>

      <SettingsModal
        installAction={
          safariGuide ? (
            <details className="sr-section">
              <summary className="cursor-pointer font-semibold">How to install</summary>
              <SafariInstallInstructions mac={strategy === 'mac-safari'} />
            </details>
          ) : (
            onInstall && (
              <button type="button" className="sr-button" onClick={onInstall}>
                Install app
              </button>
            )
          )
        }
        open={settingsOpen && !workspaceApproval}
        initialTab={settingsTab}
        editingName={workspace.editingName}
        networkLabel={networkLabel}
        roomMode={room.roomMode}
        roomCodeInput={room.roomCodeInput}
        canCopyInvite={Boolean(room.inviteQr || (room.activeRoomCode && !room.privateRoom))}
        inviteQr={room.inviteQr}
        privateRelayEnabled={workspace.privateRelayEnabled && isPrivateRelaySupported(signalingUrl)}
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
          setDraft((value) => value + 1);
          setTab('transfer');
          workspace.confirmSend();
        }}
        onCancelConfirmingSend={workspace.cancelConfirmingSend}
        onRemoveStagedItem={workspace.removeStagedItem}
        onCompressStagedItems={workspace.compressStagedItems}
        onAcceptIncoming={() => {
          setSettingsOpen(false);
          setTab('transfer');
          workspace.acceptIncoming();
        }}
        onDeclineIncoming={workspace.declineIncoming}
        onCancelActive={workspace.cancelActive}
      />
    </div>
  );
}

function SafariInstallInstructions({ mac }: { mac: boolean }) {
  if (mac) {
    return (
      <ol className="list-decimal space-y-1 pl-5">
        <li>
          In Safari on macOS Sonoma 14 or later, choose <strong>File → Add to Dock</strong>.
        </li>
        <li>
          Click <strong>Add</strong>, then open Sendrift from the Dock.
        </li>
      </ol>
    );
  }
  return (
    <ol className="list-decimal space-y-1 pl-5">
      <li>
        Open this page in Safari and tap <strong>Share</strong>. On iPhone, you may find it in the page menu.
      </li>
      <li>
        Tap <strong>Add to Home Screen</strong> under <strong>View More</strong> if needed, turn on{' '}
        <strong>Open as Web App</strong> if offered, then tap <strong>Add</strong>.
      </li>
    </ol>
  );
}
