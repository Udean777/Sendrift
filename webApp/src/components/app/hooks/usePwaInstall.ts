import { useEffect, useState, useSyncExternalStore } from 'react';
import {
  getInstallStrategy,
  subscribeToInstallStrategy,
} from '../../../lib/pwa/installPrompt';
import {
  registerSendriftServiceWorker,
  watchServiceWorkerUpdates,
} from '../../../lib/pwa/serviceWorker';

export function usePwaInstall() {
  const strategy = useSyncExternalStore(subscribeToInstallStrategy, getInstallStrategy, () => null);
  const [waitingWorker, setWaitingWorker] = useState<ServiceWorker | null>(null);

  useEffect(() => {
    let disposed = false;
    let unsubscribe: (() => void) | undefined;
    void registerSendriftServiceWorker().then((registration) => {
      if (!disposed && registration) {
        unsubscribe = watchServiceWorkerUpdates(registration, setWaitingWorker);
      }
    });
    return () => {
      disposed = true;
      unsubscribe?.();
    };
  }, []);

  return { strategy, waitingWorker };
}
