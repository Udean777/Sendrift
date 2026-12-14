import type { RefObject } from 'react';
import { Icon, SendriftLogo } from '../common/WorkspaceUI';

export type AppTab = 'devices' | 'transfer' | 'history';

export const WORKSPACE_TABS = [
  { id: 'devices', label: 'Nearby', desktopLabel: 'Nearby & Send', icon: 'radar', activeIcon: 'radar-fill' },
  { id: 'transfer', label: 'Transfers', desktopLabel: 'Transfers', icon: 'sync_alt', activeIcon: 'sync_alt-fill' },
  { id: 'history', label: 'History', desktopLabel: 'History', icon: 'history', activeIcon: 'history-fill' },
] as const;

export interface WorkspaceSidebarProps {
  open: boolean;
  tab: AppTab;
  deviceName: string;
  networkLabel: string;
  connected: boolean;
  discoveryPaused: boolean;
  sidebarStatusLabel: string;
  peerCount: number;
  activeTransferCount: number;
  busy: boolean;
  hideSidebarBtnRef: RefObject<HTMLButtonElement | null>;
  onSelectTab: (tab: AppTab) => void;
  onToggleSidebar: (open: boolean) => void;
  onOpenSettings: () => void;
  onToggleDiscoveryPaused: () => void;
  onRefreshDiscovery: () => void;
}

export function WorkspaceSidebar({
  open,
  tab,
  deviceName,
  networkLabel,
  connected,
  discoveryPaused,
  sidebarStatusLabel,
  peerCount,
  activeTransferCount,
  busy,
  hideSidebarBtnRef,
  onSelectTab,
  onToggleSidebar,
  onOpenSettings,
  onToggleDiscoveryPaused,
  onRefreshDiscovery,
}: WorkspaceSidebarProps) {
  return (
    <aside
      id="workspace-sidebar"
      className="sr-sidebar"
      aria-label="Workspace navigation"
      data-collapsed={!open}
      aria-hidden={!open}
      inert={!open}
    >
      <div className="sr-sidebar-top">
        <div className="sr-sidebar-brand-row">
          <div className="sr-column sr-identity">
            <button
              type="button"
              className="sr-identity-link sr-label sr-muted sr-truncate"
              onClick={onOpenSettings}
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
            onClick={() => onToggleSidebar(false)}
          >
            <Icon name="left_panel_close" />
          </button>
        </div>

        <nav className="sr-sidebar-nav" aria-label="Primary navigation">
          {WORKSPACE_TABS.map((item) => (
            <button
              key={item.id}
              type="button"
              aria-current={tab === item.id ? 'page' : undefined}
              onClick={() => onSelectTab(item.id)}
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
            {peerCount} {peerCount === 1 ? 'peer' : 'peers'}
          </span>
        </div>
        <div className="sr-sidebar-discovery-actions">
          <button
            type="button"
            className="sr-pill-button"
            onClick={onToggleDiscoveryPaused}
          >
            {discoveryPaused ? 'Resume' : 'Pause'}
          </button>
          <button
            type="button"
            className="sr-pill-button"
            disabled={busy}
            onClick={onRefreshDiscovery}
          >
            Refresh
          </button>
        </div>
      </div>
    </aside>
  );
}
