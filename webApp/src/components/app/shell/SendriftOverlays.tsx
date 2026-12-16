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

function isEditableElement(el: Element | null): el is HTMLElement {
  if (!(el instanceof HTMLElement)) return false;
  if (el.isContentEditable) return true;
  const tag = el.tagName;
  if (tag === 'TEXTAREA' || tag === 'SELECT') return true;
  if (tag === 'INPUT') {
    const type = (el as HTMLInputElement).type;
    return type !== 'button' && type !== 'checkbox' && type !== 'radio' && type !== 'submit' && type !== 'reset' && type !== 'file';
  }
  return false;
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
  const rootRef = useRef<HTMLDivElement>(null);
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

  useEffect(() => {
    if (!rendered || closing) return;
    const root = rootRef.current;
    const surface = surfaceRef.current;
    if (!root || !surface) return;

    const vv = window.visualViewport;
    let lastWidth = Math.round(vv?.width ?? window.innerWidth);
    let maxHeight = Math.round(Math.max(window.innerHeight, vv?.height ?? window.innerHeight));
    let scrollTimer: number | null = null;

    const scrollFocusedIntoView = () => {
      if (scrollTimer !== null) window.clearTimeout(scrollTimer);
      scrollTimer = window.setTimeout(() => {
        const active = document.activeElement;
        if (isEditableElement(active) && surface.contains(active)) {
          active.scrollIntoView({
            block: 'nearest',
            behavior: prefersReducedMotion() ? 'auto' : 'smooth',
          });
        }
      }, 80);
    };

    const syncViewport = () => {
      const width = Math.round(vv?.width ?? window.innerWidth);
      const height = Math.round(vv?.height ?? window.innerHeight);
      const offsetTop = Math.max(0, Math.round(vv?.offsetTop ?? 0));

      if (Math.abs(width - lastWidth) > 20) {
        lastWidth = width;
        maxHeight = Math.max(window.innerHeight, height);
      } else {
        maxHeight = Math.max(maxHeight, window.innerHeight, height);
      }

      const insetFromLayout = Math.max(0, Math.round(window.innerHeight - height - offsetTop));
      const insetFromMax = Math.max(0, Math.round(maxHeight - height));
      const activeInModal = isEditableElement(document.activeElement) && surface.contains(document.activeElement);
      const keyboardOpen = insetFromLayout > 100 || (activeInModal && insetFromMax > 100);

      root.style.setProperty('--sr-vv-top', `${offsetTop}px`);
      root.style.setProperty('--sr-vv-height', `${height}px`);
      root.style.setProperty('--sr-keyboard-inset', `${Math.max(insetFromLayout, keyboardOpen ? insetFromMax : 0)}px`);

      if (keyboardOpen) {
        root.setAttribute('data-keyboard-open', 'true');
        if (activeInModal) scrollFocusedIntoView();
      } else {
        root.removeAttribute('data-keyboard-open');
      }
    };

    const handleFocusIn = (event: FocusEvent) => {
      if (isEditableElement(event.target as Element | null)) {
        syncViewport();
        scrollFocusedIntoView();
      }
    };

    const handleFocusOut = () => {
      window.setTimeout(syncViewport, 80);
    };

    syncViewport();
    vv?.addEventListener('resize', syncViewport);
    vv?.addEventListener('scroll', syncViewport);
    window.addEventListener('resize', syncViewport);
    surface.addEventListener('focusin', handleFocusIn);
    surface.addEventListener('focusout', handleFocusOut);

    return () => {
      if (scrollTimer !== null) window.clearTimeout(scrollTimer);
      vv?.removeEventListener('resize', syncViewport);
      vv?.removeEventListener('scroll', syncViewport);
      window.removeEventListener('resize', syncViewport);
      surface.removeEventListener('focusin', handleFocusIn);
      surface.removeEventListener('focusout', handleFocusOut);
      root.style.removeProperty('--sr-vv-top');
      root.style.removeProperty('--sr-vv-height');
      root.style.removeProperty('--sr-keyboard-inset');
      root.removeAttribute('data-keyboard-open');
    };
  }, [rendered, closing]);

  if (!rendered || !portalTarget) return null;

  return createPortal(
    <div
      ref={rootRef}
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
      <div className="sr-modal-shell">
        <header className="sr-modal-header">
          <div className="sr-column sr-modal-heading">
            <h2 id="sr-confirm-modal-title" className="sr-headline">{title}</h2>
          </div>
          <button type="button" className="sr-icon-button sr-modal-close" aria-label="Close dialog" onClick={onCancel}>
            <Icon name="close" size={18} />
          </button>
        </header>
        <div className="sr-modal-body">
          <p className="sr-small sr-muted">{description}</p>
        </div>
        <footer className="sr-modal-footer">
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
        </footer>
      </div>
    </SendriftModal>
  );
}
