let registration: Promise<ServiceWorkerRegistration | undefined> | undefined;

export function registerSendriftServiceWorker() {
  if (!import.meta.env.PROD || !('serviceWorker' in navigator)) return Promise.resolve(undefined);
  registration ??= navigator.serviceWorker.register('/sw.js', { updateViaCache: 'none' }).catch(() => {
    registration = undefined;
    return undefined;
  });
  return registration;
}

export function watchServiceWorkerUpdates(
  registration: ServiceWorkerRegistration,
  onUpdateAvailable: (worker: ServiceWorker | null) => void,
) {
  let installing: ServiceWorker | null = null;
  const report = () => onUpdateAvailable(registration.active ? registration.waiting : null);
  const watchInstalling = () => {
    installing?.removeEventListener('statechange', report);
    installing = registration.installing;
    installing?.addEventListener('statechange', report);
    report();
  };
  registration.addEventListener('updatefound', watchInstalling);
  navigator.serviceWorker.addEventListener('controllerchange', report);
  watchInstalling();
  return () => {
    registration.removeEventListener('updatefound', watchInstalling);
    navigator.serviceWorker.removeEventListener('controllerchange', report);
    installing?.removeEventListener('statechange', report);
  };
}

export async function applyServiceWorkerUpdate(worker: ServiceWorker): Promise<boolean> {
  if (navigator.serviceWorker.controller === worker) return true;
  if (worker.state !== 'installed' && worker.state !== 'activating') return false;

  return new Promise((resolve) => {
    const finish = (applied: boolean) => {
      window.clearTimeout(timeout);
      navigator.serviceWorker.removeEventListener('controllerchange', onControllerChange);
      resolve(applied);
    };
    const onControllerChange = () => finish(navigator.serviceWorker.controller === worker);
    const timeout = window.setTimeout(() => finish(false), 10_000);
    navigator.serviceWorker.addEventListener('controllerchange', onControllerChange);
    try {
      worker.postMessage({ type: 'SKIP_WAITING' });
    } catch {
      finish(false);
    }
  });
}
