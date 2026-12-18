import type { RefObject } from 'react';
import type { AppTab } from './WorkspaceSidebar';
import { Icon, SendriftLogo } from '../common/WorkspaceUI';

export interface WorkspaceHeaderProps {
  installLabel?: string;
  onInstall?: () => void;
  tab: AppTab;
  sidebarOpen: boolean;
  deviceName: string;
  networkLabel: string;
  darkTheme: boolean;
  connected: boolean;
  discoveryPaused: boolean;
  discoveryLabel: string;
  busy: boolean;
  showSidebarBtnRef: RefObject<HTMLButtonElement | null>;
  onShowSidebar: () => void;
  onOpenSettings: () => void;
  onToggleTheme: () => void;
  onToggleDiscoveryPaused: () => void;
  onRefreshDiscovery: () => void;
}

export function WorkspaceHeader({
  tab,
  sidebarOpen,
  deviceName,
  networkLabel,
  darkTheme,
  connected,
  discoveryPaused,
  discoveryLabel,
  busy,
  showSidebarBtnRef,
  onShowSidebar,
  onOpenSettings,
  onInstall,
  installLabel,
  onToggleTheme,
  onToggleDiscoveryPaused,
  onRefreshDiscovery,
}: WorkspaceHeaderProps) {
  return (
    <>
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
                onClick={onShowSidebar}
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
          {onInstall && <button type="button" className="sr-button" onClick={onInstall}>{installLabel}</button>}
          <button
            type="button"
            className="sr-topbar-meta sr-label sr-muted"
            onClick={onOpenSettings}
            aria-label={`Device and connection settings for ${deviceName}`}
          >
            <Icon name="settings" size={16} />
            <span>{networkLabel} · WebRTC P2P</span>
          </button>
          <button
            type="button"
            className="sr-icon-button"
            aria-label={darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
            onClick={onToggleTheme}
          >
            <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} />
          </button>
        </div>
      </div>

      <header className="sr-workspace-header">
        <div className="sr-mobile-header-top">
          <span className="sr-inline sr-mobile-brand">
            <SendriftLogo size={26} />
            <span className="sr-brand" aria-hidden="true">Sendrift</span>
          </span>
          <div className="sr-inline sr-mobile-header-actions">
            {onInstall && (
              <button
                type="button"
                className="sr-icon-button"
                aria-label={installLabel ?? 'Install app'}
                title={installLabel ?? 'Install app'}
                onClick={onInstall}
              >
                <Icon name="download" size={18} />
              </button>
            )}
            {tab === 'devices' && (
              <button
                type="button"
                className="sr-icon-button"
                aria-label="Refresh nearby devices"
                disabled={busy}
                onClick={onRefreshDiscovery}
              >
                <Icon name="refresh" size={18} />
              </button>
            )}
            <button
              type="button"
              className="sr-icon-button"
              aria-label={`Device and connection settings for ${deviceName}`}
              onClick={onOpenSettings}
            >
              <Icon name="settings" size={18} />
            </button>
            <button
              type="button"
              className="sr-icon-button"
              aria-label={darkTheme ? 'Switch to light theme' : 'Switch to dark theme'}
              onClick={onToggleTheme}
            >
              <Icon name={darkTheme ? 'light_mode' : 'dark_mode'} size={18} />
            </button>
          </div>
        </div>
        <div className="sr-mobile-header-meta">
          <button
            type="button"
            className="sr-identity-link sr-label sr-muted sr-truncate"
            onClick={onOpenSettings}
            aria-label={`Device and connection settings for ${deviceName}`}
            title={`${deviceName} · ${networkLabel}`}
          >
            {deviceName} · {networkLabel}
          </button>
          {tab === 'history' ? (
            <span className="sr-badge sr-good"><Icon name="cloud_done" size={14} />Local · History</span>
          ) : tab === 'devices' ? (
            <button
              type="button"
              className={`sr-badge sr-discovery ${connected && !discoveryPaused ? 'sr-good' : 'sr-warning'}`}
              aria-label={`${discoveryPaused ? 'Resume' : 'Pause'} discovery. ${discoveryLabel}`}
              onClick={onToggleDiscoveryPaused}
            >
              <Icon name={discoveryPaused ? 'play_arrow' : 'pause'} size={14} />{discoveryLabel}
            </button>
          ) : (
            <span className={`sr-badge ${connected && !discoveryPaused ? 'sr-good' : 'sr-warning'}`}>
              <Icon name="wifi" size={14} />{discoveryLabel}
            </span>
          )}
        </div>
      </header>
    </>
  );
}
