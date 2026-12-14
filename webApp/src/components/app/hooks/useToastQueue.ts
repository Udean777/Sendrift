import { useCallback, useEffect, useRef, useState } from 'react';
import type { ToastAction, ToastItem, ToastTone } from '../shell/SendriftOverlays';

export interface ToastQueueController {
  toast: ToastItem | null;
  toastClosing: boolean;
  showToast: (message: string, tone?: ToastTone, action?: ToastAction) => void;
  dismissToast: () => void;
  pauseAutoDismiss: () => void;
  resumeAutoDismiss: () => void;
}

export function useToastQueue(): ToastQueueController {
  const [toast, setToast] = useState<ToastItem | null>(null);
  const [toastClosing, setToastClosing] = useState(false);
  const timerRef = useRef<number | null>(null);
  const closeTimerRef = useRef<number | null>(null);
  const idRef = useRef(0);

  const dismissToast = useCallback(() => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    if (closeTimerRef.current !== null) {
      window.clearTimeout(closeTimerRef.current);
    }
    setToastClosing(true);
    closeTimerRef.current = window.setTimeout(() => {
      setToast(null);
      setToastClosing(false);
      closeTimerRef.current = null;
    }, 150);
  }, []);

  const scheduleToastDismiss = useCallback(
    (durationMs = 4000) => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
      timerRef.current = window.setTimeout(() => {
        dismissToast();
      }, durationMs);
    },
    [dismissToast],
  );

  const showToast = useCallback(
    (message: string, tone: ToastTone = 'info', action?: ToastAction) => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
      if (closeTimerRef.current !== null) window.clearTimeout(closeTimerRef.current);
      setToastClosing(false);
      idRef.current += 1;
      setToast({ id: idRef.current, text: message, tone, action });
      scheduleToastDismiss(action ? 6500 : 4000);
    },
    [scheduleToastDismiss],
  );

  const pauseAutoDismiss = useCallback(() => {
    if (timerRef.current !== null) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
  }, []);

  const resumeAutoDismiss = useCallback(() => {
    if (toast && !toastClosing) {
      scheduleToastDismiss();
    }
  }, [toast, toastClosing, scheduleToastDismiss]);

  useEffect(() => {
    return () => {
      if (timerRef.current !== null) window.clearTimeout(timerRef.current);
      if (closeTimerRef.current !== null) window.clearTimeout(closeTimerRef.current);
    };
  }, []);

  return {
    toast,
    toastClosing,
    showToast,
    dismissToast,
    pauseAutoDismiss,
    resumeAutoDismiss,
  };
}
