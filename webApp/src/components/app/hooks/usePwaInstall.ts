import { useEffect, useSyncExternalStore } from 'react';
import {
  getInstallStrategy,
  subscribeToInstallStrategy,
} from '../../../lib/pwa/installPrompt';
import { registerSendriftServiceWorker } from '../../../lib/pwa/serviceWorker';

export function usePwaInstall() {
  const strategy = useSyncExternalStore(subscribeToInstallStrategy, getInstallStrategy, () => null);

  useEffect(() => {
    void registerSendriftServiceWorker();
  }, []);

  return { strategy };
}
