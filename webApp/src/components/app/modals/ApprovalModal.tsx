import { useEffect, useState } from 'react';
import { MAX_RELAY_TRANSFER_BYTES, type TransferState, formatBytes } from '../../../lib/transfer/models';
import { deviceIcon, Icon, itemAppearance } from '../common/WorkspaceUI';
import { SendriftModal } from '../shell/SendriftOverlays';

interface ApprovalModalProps {
  state: TransferState;
  deviceName: string;
  deviceOs: string;
  onConfirmSend: () => void;
  onCancelConfirmingSend: () => void;
  onRemoveStagedItem?: (itemId: string) => void;
  onCompressStagedItems?: () => Promise<void> | void;
  onAcceptIncoming: () => void;
  onDeclineIncoming: () => void;
  onCancelActive: () => void;
}

export function ApprovalModal({
  state,
  deviceName,
  deviceOs,
  onConfirmSend,
  onCancelConfirmingSend,
  onRemoveStagedItem,
  onCompressStagedItems,
  onAcceptIncoming,
  onDeclineIncoming,
  onCancelActive,
}: ApprovalModalProps) {
  const [now, setNow] = useState(0);
  const [compressing, setCompressing] = useState(false);
  const expiresAt = 'expiresAtMs' in state ? state.expiresAtMs : null;

  useEffect(() => {
    if (expiresAt === null) return;
    const update = () => setNow(Date.now());
    update();
    const timer = window.setInterval(update, 500);
    return () => window.clearInterval(timer);
  }, [expiresAt]);

  if (state.kind !== 'ConfirmingSend' && state.kind !== 'WaitingForPeerApproval' && state.kind !== 'AwaitingApproval') {
    return null;
  }

  const { items, peer, isIncoming } = state.session;
  const waiting = state.kind === 'WaitingForPeerApproval';
  const code = 'verificationCode' in state ? state.verificationCode : null;
  const seconds = expiresAt === null ? null : Math.max(0, Math.ceil((expiresAt - now) / 1000));
  const from = isIncoming ? peer : { name: deviceName, os: deviceOs };
  const to = isIncoming ? { name: deviceName, os: deviceOs } : peer;
  const cancel = isIncoming ? onDeclineIncoming : waiting ? onCancelActive : onCancelConfirmingSend;
  const totalBytes = items.reduce((sum, item) => sum + item.sizeBytes, 0);
  const dialogTitle = isIncoming ? 'Incoming transfer' : waiting ? 'Waiting for approval' : 'Confirm transfer';
  const dialogSubtitle = isIncoming
    ? `${peer.name} wants to share ${items.length} ${items.length === 1 ? 'item' : 'items'}`
    : waiting
      ? `Waiting for ${peer.name} to accept your request`
      : `Review items before sending to ${peer.name}`;

  return (
    <SendriftModal
      open
      titleId="sr-approval-title"
      variant="fullscreen-mobile"
      className={`sr-confirmation${code ? ' sr-confirmation-wide' : ''}`}
      onClose={cancel}
    >
      <header className="sr-confirmation-header">
        <div className="sr-confirmation-title-group">
          <button
            type="button"
            className="sr-icon-button sr-confirmation-back"
            aria-label="Go back"
            onClick={cancel}
          >
            <Icon name="arrow_back" size={18} />
          </button>
          <div className="sr-column sr-confirmation-heading">
            <h2 id="sr-approval-title" className="sr-headline">{dialogTitle}</h2>
            <span className="sr-small sr-muted sr-confirmation-subtitle">{dialogSubtitle}</span>
          </div>
        </div>
        <div className="sr-inline sr-confirmation-header-actions">
          <span className="sr-badge sr-warning">
            {seconds === null ? 'Review items' : waiting ? 'Waiting for the recipient' : 'Check the code'}
          </span>
          <button
            type="button"
            className="sr-icon-button sr-confirmation-close"
            aria-label="Close dialog"
            onClick={cancel}
          >
            <Icon name="close" size={18} />
          </button>
        </div>
      </header>

      <div className={`sr-confirmation-body${code ? ' sr-confirmation-body-split' : ''}`}>
        <section className="sr-participants sr-confirmation-route" aria-label="Transfer participants">
          <div className="sr-participant sr-sender">
            <span className="sr-avatar sr-avatar-outlined"><Icon name={deviceIcon(from.os)} size={18} /></span>
            <div className="sr-column sr-participant-meta">
              <span className="sr-label sr-muted">{isIncoming ? 'From' : 'From (You)'}</span>
              <span className="sr-text-label sr-truncate" title={from.name}>{from.name}</span>
            </div>
          </div>
          <div className="sr-participants-arrow" aria-hidden="true">
            <span className="sr-participants-arrow-mobile sr-accent"><Icon name="arrow_downward" size={16} /></span>
            <span className="sr-participants-arrow-desktop sr-accent"><Icon name="arrow_forward" size={18} /></span>
            <span className="sr-participants-divider" />
          </div>
          <div className="sr-participant sr-recipient">
            <span className="sr-avatar sr-accent-fill sr-recipient-avatar"><Icon name={deviceIcon(to.os)} size={18} /></span>
            <div className="sr-column sr-participant-meta">
              <span className="sr-label sr-muted">{isIncoming ? 'To (You)' : 'To'}</span>
              <span className="sr-text-label sr-truncate" title={to.name}>{to.name}</span>
            </div>
          </div>
        </section>

        {code && (
          <section className="sr-card sr-code-card sr-confirmation-code" aria-labelledby="code-heading">
            <div>
              <h3 id="code-heading" className="sr-title">4-digit verification code</h3>
              <p className="sr-small sr-muted">
                {isIncoming ? `Make sure the code matches the one on ${peer.name} before you accept.`
                  : `Ask the person using ${peer.name} to check this code before accepting.`}
              </p>
            </div>
            <div className="sr-code-digits" aria-label={`Verification code ${[...code].join(' ')}`}>
              {[...code].map((digit, index) => <span key={index} aria-hidden="true">{digit}</span>)}
            </div>
            <div className="sr-inline sr-code-status">
              <span className="sr-badge sr-good"><Icon name="lock" size={14} />
                {peer.transport === 'relay' ? 'Via relay' : 'Direct connection'}
              </span>
              {now > 0 && seconds !== null && <span className="sr-label sr-muted sr-numbers">{seconds}s left</span>}
            </div>
          </section>
        )}

        <section className="sr-section sr-confirmation-items" aria-labelledby="items-heading">
          <div className="sr-between">
            <h3 id="items-heading" className="sr-title">Items to {isIncoming ? 'receive' : 'send'}</h3>
            <span className="sr-metric sr-muted">
              {items.length} {items.length === 1 ? 'item' : 'items'} · {formatBytes(totalBytes)}
            </span>
          </div>
          <ul className="sr-card sr-payload sr-confirmation-payload">
            {items.map((item) => {
              const { icon, label, tone } = itemAppearance(item);
              const name = item.kind === 'LINK' && item.textContent ? item.textContent.replace(/^https?:\/\//i, '') : item.fileName;
              return (
                <li key={item.id} className="sr-between">
                  <div className="sr-inline sr-payload-item">
                    <span className={`sr-item-icon sr-${tone || 'neutral'}`}><Icon name={icon} size={18} /></span>
                    <div className="sr-column sr-payload-item-meta">
                      <span className="sr-text-label sr-truncate" title={name}>{name}</span>
                      <span className="sr-label sr-muted">{label}</span>
                    </div>
                  </div>
                  <div className="sr-inline">
                    <span className="sr-metric sr-muted">{item.kind === 'LINK' ? 'URL' : formatBytes(item.sizeBytes)}</span>
                    {state.kind === 'ConfirmingSend' && items.length > 1 && onRemoveStagedItem && (
                      <button
                        type="button"
                        className="sr-icon-button"
                        aria-label={`Remove ${name}`}
                        onClick={() => onRemoveStagedItem(item.id)}
                      >
                        <Icon name="close" size={14} />
                      </button>
                    )}
                  </div>
                </li>
              );
            })}
          </ul>
          {state.kind === 'ConfirmingSend' && peer.transport === 'relay' && totalBytes > MAX_RELAY_TRANSFER_BYTES && (
            <p className="sr-small sr-accent" role="alert">
              Total file size is too large for relay transfer. Compress the files or remove items to stay under 63 MB.{' '}
              <a className="sr-toast-action" href="/how-it-works#transfer-limits">Learn more</a>
            </p>
          )}
        </section>
      </div>

      <footer className="sr-confirmation-footer">
        <span className="sr-small sr-muted sr-confirmation-footer-meta">
          {now > 0 && seconds !== null
            ? `Offer expires in ${seconds}s`
            : `${items.length} ${items.length === 1 ? 'item' : 'items'} · ${formatBytes(totalBytes)}`}
        </span>
        <div className="sr-confirmation-footer-actions">
          <button type="button" className={`sr-button ${isIncoming ? 'sr-danger' : ''}`} onClick={cancel}>
            {isIncoming ? 'Decline' : waiting ? 'Cancel request' : 'Cancel'}
          </button>
          {state.kind === 'ConfirmingSend' &&
            onCompressStagedItems &&
            items.some((item) => item.file) &&
            !(items.length === 1 && items[0].fileName.toLowerCase().endsWith('.zip')) && (
              <button
                type="button"
                className="sr-button"
                disabled={compressing}
                onClick={() => {
                  setCompressing(true);
                  void Promise.resolve(onCompressStagedItems()).finally(() => setCompressing(false));
                }}
              >
                {compressing ? 'Compressing…' : 'Compress as ZIP'}
              </button>
            )}
          {!waiting && (
            <button
              type="button"
              className="sr-button sr-primary"
              disabled={
                seconds === 0 ||
                compressing ||
                (state.kind === 'ConfirmingSend' && peer.transport === 'relay' && totalBytes > MAX_RELAY_TRANSFER_BYTES)
              }
              onClick={isIncoming ? onAcceptIncoming : onConfirmSend}
            >
              {isIncoming ? 'Accept transfer' : 'Send request'}
            </button>
          )}
        </div>
      </footer>
    </SendriftModal>
  );
}
