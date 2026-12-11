import { type ReactNode } from 'react';
import {
  ArrowCircleDownIcon,
  ArrowDownIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  ArrowsClockwiseIcon,
  ArrowsLeftRightIcon,
  ArrowUpRightIcon,
  BroadcastIcon,
  CheckCircleIcon,
  ClockCounterClockwiseIcon,
  ClockIcon,
  CloudCheckIcon,
  DesktopIcon,
  DeviceMobileIcon,
  DownloadSimpleIcon,
  FileAudioIcon,
  FilePdfIcon,
  FileTextIcon,
  FilmStripIcon,
  FolderOpenIcon,
  GearSixIcon,
  GlobeIcon,
  ImageIcon,
  ImagesIcon,
  LaptopIcon,
  LinkSimpleIcon,
  LockSimpleIcon,
  MagnifyingGlassIcon,
  MoonIcon,
  NotePencilIcon,
  PauseIcon,
  PlayIcon,
  SidebarSimpleIcon,
  SunIcon,
  UploadSimpleIcon,
  WarningCircleIcon,
  WifiHighIcon,
  XIcon,
  type Icon as PhosphorIcon,
  type IconWeight,
} from '@phosphor-icons/react';
import type { TransferItem, WebPeerDevice } from '../../lib/transfer/models';
import { SendriftModal } from './SendriftOverlays';

const iconMap = {
  arrow_back: { component: ArrowLeftIcon },
  arrow_downward: { component: ArrowDownIcon },
  arrow_forward: { component: ArrowRightIcon },
  arrow_outward: { component: ArrowUpRightIcon },
  audio_file: { component: FileAudioIcon },
  check_circle: { component: CheckCircleIcon },
  close: { component: XIcon },
  cloud_done: { component: CloudCheckIcon },
  dark_mode: { component: MoonIcon },
  description: { component: FileTextIcon },
  desktop_windows: { component: DesktopIcon },
  dock_to_left: { component: SidebarSimpleIcon },
  download: { component: DownloadSimpleIcon },
  downloading: { component: ArrowCircleDownIcon },
  edit_note: { component: NotePencilIcon },
  error: { component: WarningCircleIcon },
  folder_open: { component: FolderOpenIcon },
  history: { component: ClockCounterClockwiseIcon },
  'history-fill': { component: ClockCounterClockwiseIcon, weight: 'bold' },
  image: { component: ImageIcon },
  language: { component: GlobeIcon },
  laptop_mac: { component: LaptopIcon },
  left_panel_close: { component: SidebarSimpleIcon },
  light_mode: { component: SunIcon },
  link: { component: LinkSimpleIcon },
  lock: { component: LockSimpleIcon },
  movie: { component: FilmStripIcon },
  pause: { component: PauseIcon },
  photo_library: { component: ImagesIcon },
  picture_as_pdf: { component: FilePdfIcon },
  play_arrow: { component: PlayIcon },
  radar: { component: BroadcastIcon },
  'radar-fill': { component: BroadcastIcon, weight: 'fill' },
  refresh: { component: ArrowsClockwiseIcon },
  schedule: { component: ClockIcon },
  search: { component: MagnifyingGlassIcon },
  settings: { component: GearSixIcon },
  smartphone: { component: DeviceMobileIcon },
  sync_alt: { component: ArrowsLeftRightIcon },
  'sync_alt-fill': { component: ArrowsLeftRightIcon, weight: 'bold' },
  task_alt: { component: CheckCircleIcon },
  upload: { component: UploadSimpleIcon },
  wifi: { component: WifiHighIcon },
} satisfies Record<string, { component: PhosphorIcon; weight?: IconWeight }>;

export type IconName = keyof typeof iconMap;

export function SendriftLogo({
  size = 28,
  variant = 'color',
}: {
  size?: number;
  variant?: 'color' | 'mono';
}) {
  if (variant === 'mono') {
    return (
      <svg className="sr-icon" width={size} height={size} viewBox="0 0 100 100" fill="none" aria-hidden="true">
        <path
          fillRule="evenodd"
          clipRule="evenodd"
          d="M34 16H66A16 16 0 0 1 82 32A16 16 0 0 1 66 48H34A16 16 0 0 1 18 32A16 16 0 0 1 34 16ZM34 52H66A16 16 0 0 1 82 68A16 16 0 0 1 66 84H34A16 16 0 0 1 18 68A16 16 0 0 1 34 52ZM27 42H73V58H27V42ZM28 50C28 39.5 35.5 34 46 34H60V28.5L72 38.5L60 48.5V42.5H45.5C40 42.5 36.5 45.5 35 50H28ZM72 50C72 60.5 64.5 66 54 66H40V71.5L28 61.5L40 51.5V57.5H54.5C60 57.5 63.5 54.5 65 50H72Z"
          fill="currentColor"
        />
      </svg>
    );
  }
  return (
    <svg className="sr-icon" width={size} height={size} viewBox="0 0 100 100" fill="none" aria-hidden="true">
      <rect width="100" height="100" rx="24" fill="#1A201E" />
      <rect x="18" y="16" width="64" height="32" rx="16" fill="#BD4120" />
      <rect x="18" y="52" width="64" height="32" rx="16" fill="#236246" />
      <rect x="27" y="42" width="46" height="16" fill="#183D2E" />
      <path d="M28 50C28 39.5 35.5 34 46 34H60V28.5L72 38.5L60 48.5V42.5H45.5C40 42.5 36.5 45.5 35 50H28Z" fill="#FEFBF5" />
      <path d="M72 50C72 60.5 64.5 66 54 66H40V71.5L28 61.5L40 51.5V57.5H54.5C60 57.5 63.5 54.5 65 50H72Z" fill="#FEFBF5" />
    </svg>
  );
}

export function Icon({ name, size = 16 }: { name: IconName; size?: number }) {
  const entry = iconMap[name];
  const Component = entry.component;
  const weight: IconWeight = 'weight' in entry ? entry.weight : 'regular';
  return (
    <Component
      className="sr-icon"
      size={size}
      weight={weight}
      aria-hidden="true"
    />
  );
}

export function deviceIcon(os: string): IconName {
  if (/android|ios|iphone|ipad/i.test(os)) return 'smartphone';
  if (/mac/i.test(os)) return 'laptop_mac';
  if (/windows|linux/i.test(os)) return 'desktop_windows';
  return 'language';
}

export function transportLabel(peer: WebPeerDevice) {
  return peer.transport === 'relay' ? 'Relay' : 'WebRTC';
}

export function itemAppearance(item: TransferItem): { icon: IconName; label: string; tone: string } {
  if (item.kind === 'LINK') return { icon: 'link', label: 'Web link', tone: '' };
  if (item.kind === 'TEXT') return { icon: 'edit_note', label: 'Note', tone: '' };
  if (item.mimeType.startsWith('image/')) return { icon: 'image', label: 'Photo', tone: 'sage' };
  if (item.mimeType.startsWith('video/')) return { icon: 'movie', label: 'Video', tone: 'sage' };
  if (item.mimeType.startsWith('audio/')) return { icon: 'audio_file', label: 'Audio', tone: 'sage' };
  return { icon: item.mimeType === 'application/pdf' ? 'picture_as_pdf' : 'description', label: 'Document', tone: 'accent' };
}

export function WorkspaceDialog({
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
  return (
    <SendriftModal
      open={open}
      titleId={titleId}
      className={className}
      variant={variant}
      closeOnBackdrop={closeOnBackdrop}
      onClose={onClose}
    >
      {children}
    </SendriftModal>
  );
}
