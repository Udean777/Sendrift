interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<unknown>;
  readonly userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

export type InstallStrategy = 'installed' | 'native-prompt' | 'ios-safari' | 'mac-safari' | 'manual';

export function resolveInstallStrategy({
  standalone,
  installed,
  hasPrompt,
  userAgent,
  maxTouchPoints,
}: {
  standalone: boolean;
  installed: boolean;
  hasPrompt: boolean;
  userAgent: string;
  maxTouchPoints: number;
}): InstallStrategy {
  if (standalone || installed) return 'installed';
  if (hasPrompt) return 'native-prompt';
  const ios = /iPad|iPhone|iPod/.test(userAgent) || (/Macintosh/.test(userAgent) && maxTouchPoints > 1);
  if (ios) return 'ios-safari';
  const macSafari = /Macintosh/.test(userAgent) && /Version\/[\d.]+.*Safari\//.test(userAgent)
    && !/Chrome|Chromium|Edg|OPR|Firefox/.test(userAgent);
  return macSafari ? 'mac-safari' : 'manual';
}

let deferredPrompt: BeforeInstallPromptEvent | undefined;
let installed = false;
const listeners = new Set<() => void>();
const displayMode = typeof window === 'undefined' ? undefined : window.matchMedia('(display-mode: standalone)');

function notify() {
  for (const listener of listeners) listener();
}

if (displayMode) {
  displayMode.addEventListener('change', notify);
  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault();
    deferredPrompt = event as BeforeInstallPromptEvent;
    installed = false;
    notify();
  });
  window.addEventListener('appinstalled', () => {
    installed = true;
    deferredPrompt = undefined;
    notify();
  });
}

export function getInstallStrategy(): InstallStrategy {
  const iosNavigator: Navigator & { standalone?: boolean } = navigator;
  return resolveInstallStrategy({
    standalone: Boolean(displayMode?.matches || iosNavigator.standalone),
    installed,
    hasPrompt: Boolean(deferredPrompt),
    userAgent: navigator.userAgent,
    maxTouchPoints: navigator.maxTouchPoints,
  });
}

export function subscribeToInstallStrategy(listener: () => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export async function promptNativeInstall(): Promise<'accepted' | 'dismissed' | 'unavailable'> {
  const event = deferredPrompt;
  if (!event) return 'unavailable';
  deferredPrompt = undefined;
  try {
    await event.prompt();
    const { outcome } = await event.userChoice;
    if (outcome === 'accepted') installed = true;
    return outcome;
  } catch {
    return 'unavailable';
  } finally {
    notify();
  }
}
