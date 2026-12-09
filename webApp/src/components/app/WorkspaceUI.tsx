import { useEffect, useRef, type ReactNode } from 'react';
import {
  ArrowCircleDownIcon,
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

const iconMap = {
  arrow_back: { component: ArrowLeftIcon },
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
  titleId, className = '', onClose, children,
}: {
  titleId: string;
  className?: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const dialog = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);

  return (
    <dialog
      ref={dialog}
      className={`sr-dialog ${className}`}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
    >
      {children}
    </dialog>
  );
}
