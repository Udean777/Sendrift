import { useEffect, useRef, useState, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { Icon, type IconName } from '../common/WorkspaceUI';

export type ToastTone = 'info' | 'success' | 'warning' | 'error';

export interface ToastAction {
  label: string;
  href: string;
}

export interface ToastItem {
  id: number;
  text: string;
  tone: ToastTone;
  action?: ToastAction;
}

const FOCUSABLE_SELECTOR = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled]):not([type="hidden"])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(', ');

function getFocusableElements(container: HTMLElement | null): HTMLElement[] {
  if (!container) return [];
  return Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR)).filter(
    (el) => el.offsetParent !== null || el === document.activeElement,
  );
}

function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

export function SendriftModal({
  open = true,
  titleId,
  className = '',
  variant = 'dialog',
  closeOnBackdrop = false,
  onClose,
  children,
}: {
  open?: boolean;
  titleId: string;
  className?: string;
  variant?: 'dialog' | 'sheet' | 'fullscreen-mobile';
  closeOnBackdrop?: boolean;
  onClose: () => void;
  children: ReactNode;
}) {
  const [rendered, setRendered] = useState(open);
  const [closing, setClosing] = useState(false);
  const [portalTarget, setPortalTarget] = useState<HTMLElement | null>(null);
  const surfaceRef = useRef<HTMLDivElement>(null);
  const previousFocusRef = useRef<HTMLElement | null>(null);
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    setPortalTarget(document.body);
  }, []);

  useEffect(() => {
    if (open) {
      setRendered(true);
      setClosing(false);
      return;
    }
    if (!rendered) return;
    if (prefersReducedMotion()) {
      setRendered(false);
      setClosing(false);
      return;
    }
    setClosing(true);
    const timer = window.setTimeout(() => {
      setRendered(false);
      setClosing(false);
    }, 160);
    return () => window.clearTimeout(timer);
  }, [open, rendered]);

  useEffect(() => {
    if (!rendered || closing) return;
    previousFocusRef.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;

    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';

    const focusInitial = () => {
      const surface = surfaceRef.current;
      if (!surface) return;
      const autoFocused = surface.querySelector<HTMLElement>(
        '[autofocus], [data-autofocus], input:not([type="hidden"]):not([disabled]), textarea:not([disabled]), select:not([disabled])',
      );
      if (autoFocused) {
        autoFocused.focus();
        return;
      }
      const focusables = getFocusableElements(surface);
      if (focusables.length > 0) {
        focusables[0].focus();
      } else {
        surface.focus();
      }
    };
    const frame = window.requestAnimationFrame(focusInitial);

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        event.stopPropagation();
        onCloseRef.current();
        return;
      }
      if (event.key !== 'Tab') return;
      const focusables = getFocusableElements(surfaceRef.current);
      if (focusables.length === 0) {
        event.preventDefault();
        return;
      }
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (event.shiftKey) {
        if (document.activeElement === first || !surfaceRef.current?.contains(document.activeElement)) {
          event.preventDefault();
          last.focus();
        }
      } else if (document.activeElement === last || !surfaceRef.current?.contains(document.activeElement)) {
        event.preventDefault();
        first.focus();
      }
    };

    document.addEventListener('keydown', handleKeyDown, true);
    return () => {
      window.cancelAnimationFrame(frame);
      document.removeEventListener('keydown', handleKeyDown, true);
      document.body.style.overflow = prevOverflow;
      const target = previousFocusRef.current;
      if (target && target.isConnected) {
        window.requestAnimationFrame(() => target.focus());
      }
    };
  }, [rendered, closing]);

  if (!rendered || !portalTarget) return null;

  return createPortal(
    <div
      className={`sr-modal-root sr-modal-variant-${variant}`}
      data-closing={closing ? 'true' : undefined}
    >
      <div
        className="sr-modal-backdrop"
        aria-hidden="true"
        onClick={() => {
          if (closeOnBackdrop) onClose();
        }}
      />
      <div
        ref={surfaceRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        className={`sr-modal-surface sr-dialog ${className}`}
        data-closing={closing ? 'true' : undefined}
      >
        {variant === 'sheet' && <div className="sr-sheet-handle" aria-hidden="true" />}
        {children}
      </div>
    </div>,
    portalTarget,
  );
}

const toastToneIcon: Record<ToastTone, IconName> = {
  info: 'radar',
  success: 'task_alt',
  warning: 'error',
  error: 'error',
};

export function SendriftToastViewport({
  toast,
  closing,
  onDismiss,
  onPauseAutoDismiss,
  onResumeAutoDismiss,
}: {
  toast: ToastItem | null;
  closing: boolean;
  onDismiss: () => void;
  onPauseAutoDismiss?: () => void;
  onResumeAutoDismiss?: () => void;
}) {
  return (
    <div
      className="sr-toast-region"
      role={toast?.tone === 'error' ? 'alert' : 'status'}
      aria-live={toast?.tone === 'error' ? 'assertive' : 'polite'}
      aria-atomic="true"
    >
      {toast && (
        <div
          key={toast.id}
          className={`sr-toast sr-toast-${toast.tone}`}
          data-closing={closing ? 'true' : undefined}
          onMouseEnter={onPauseAutoDismiss}
          onMouseLeave={onResumeAutoDismiss}
          onFocus={onPauseAutoDismiss}
          onBlur={onResumeAutoDismiss}
        >
          <span className="sr-toast-icon">
            <Icon name={toastToneIcon[toast.tone]} size={16} />
          </span>
          <span className="sr-toast-text">
            {toast.text}
            {toast.action && (
              <>
                {' '}
                <a className="sr-toast-action" href={toast.action.href}>
                  {toast.action.label}
                </a>
              </>
            )}
          </span>
          <button type="button" className="sr-icon-button sr-toast-close" aria-label="Dismiss message" onClick={onDismiss}>
            <Icon name="close" size={14} />
          </button>
        </div>
      )}
    </div>
  );
}

export function SendriftConfirmModal({
  open,
  title,
  description,
  confirmLabel,
  cancelLabel = 'Cancel',
  destructive = false,
  onConfirm,
  onCancel,
}: {
  open: boolean;
  title: string;
  description: string;
  confirmLabel: string;
  cancelLabel?: string;
  destructive?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}) {
  return (
    <SendriftModal open={open} titleId="sr-confirm-modal-title" closeOnBackdrop onClose={onCancel}>
      <div className="sr-form">
        <div className="sr-between">
          <h2 id="sr-confirm-modal-title" className="sr-headline">{title}</h2>
          <button type="button" className="sr-icon-button" aria-label="Close dialog" onClick={onCancel}>
            <Icon name="close" />
          </button>
        </div>
        <p className="sr-small sr-muted">{description}</p>
        <div className="sr-confirm-actions">
          <button type="button" className="sr-button" onClick={onCancel}>
            {cancelLabel}
          </button>
          <button
            type="button"
            className={`sr-button ${destructive ? 'sr-danger' : 'sr-primary'}`}
            onClick={onConfirm}
          >
            {confirmLabel}
          </button>
        </div>
      </div>
    </SendriftModal>
  );
}
