import {
  ArrowCircleDownIcon,
  ArrowDownIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  ArrowsClockwiseIcon,
  ArrowsLeftRightIcon,
  ArrowUpRightIcon,
  BroadcastIcon,
  CaretRightIcon,
  CheckCircleIcon,
  ClockCounterClockwiseIcon,
  ClockIcon,
  CloudCheckIcon,
  CopyIcon,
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
  QrCodeIcon,
  SidebarSimpleIcon,
  SlidersHorizontalIcon,
  SunIcon,
  UploadSimpleIcon,
  WarningCircleIcon,
  WifiHighIcon,
  XIcon,
  type Icon as PhosphorIcon,
  type IconWeight,
} from '@phosphor-icons/react';
import type { TransferItem, WebPeerDevice } from '../../../lib/transfer/models';

const iconMap = {
  arrow_back: { component: ArrowLeftIcon },
  arrow_downward: { component: ArrowDownIcon },
  arrow_forward: { component: ArrowRightIcon },
  arrow_outward: { component: ArrowUpRightIcon },
  audio_file: { component: FileAudioIcon },
  check_circle: { component: CheckCircleIcon },
  chevron_right: { component: CaretRightIcon },
  close: { component: XIcon },
  cloud_done: { component: CloudCheckIcon },
  content_copy: { component: CopyIcon },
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
  qr_code_scanner: { component: QrCodeIcon },
  radar: { component: BroadcastIcon },
  'radar-fill': { component: BroadcastIcon, weight: 'fill' },
  refresh: { component: ArrowsClockwiseIcon },
  schedule: { component: ClockIcon },
  search: { component: MagnifyingGlassIcon },
  settings: { component: GearSixIcon },
  sliders: { component: SlidersHorizontalIcon },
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
          d="M27.5 23A38 38 0 0 0 22.5 76.5M72.5 23A38 38 0 0 1 77.5 76.5"
          stroke="currentColor"
          strokeWidth="4.5"
          strokeLinecap="round"
        />
        <circle cx="50" cy="19.5" r="4.5" fill="currentColor" />
        <path d="M50 24V32" stroke="currentColor" strokeWidth="3.5" strokeLinecap="round" />
        <ellipse cx="50" cy="55.5" rx="22" ry="21" stroke="currentColor" strokeWidth="5" />
        <ellipse cx="42.5" cy="54.5" rx="3" ry="4" fill="currentColor" />
        <ellipse cx="57.5" cy="54.5" rx="3" ry="4" fill="currentColor" />
        <path d="M45 61.5C47 65 53 65 55 61.5" stroke="currentColor" strokeWidth="3.2" strokeLinecap="round" />
      </svg>
    );
  }
  return (
    <img
      className="sr-icon"
      src="/favicon.svg"
      alt=""
      width={size}
      height={size}
      aria-hidden="true"
      style={{ display: 'block', borderRadius: Math.round(size * 0.22) }}
    />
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
