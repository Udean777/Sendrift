import { useCallback, useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';
import { SendriftModal } from '../shell/SendriftOverlays';
import { Icon } from '../common/WorkspaceUI';

interface BarcodeDetectorLike {
  detect: (source: ImageBitmapSource) => Promise<Array<{ rawValue?: string }>>;
}

export function QrScannerModal({
  open,
  initialStream = null,
  initialError = null,
  onClose,
  onScan,
}: {
  open: boolean;
  initialStream?: MediaStream | null;
  initialError?: string | null;
  onClose: () => void;
  onScan: (rawValue: string) => void;
}) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(initialStream);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const onScanRef = useRef(onScan);
  const onCloseRef = useRef(onClose);
  const [error, setError] = useState<string | null>(initialError);
  const [requestTick, setRequestTick] = useState(0);

  useEffect(() => {
    onScanRef.current = onScan;
  }, [onScan]);

  useEffect(() => {
    onCloseRef.current = onClose;
  }, [onClose]);

  const attachVideoRef = useCallback((node: HTMLVideoElement | null) => {
    videoRef.current = node;
    if (node && streamRef.current && node.srcObject !== streamRef.current) {
      node.srcObject = streamRef.current;
      void node.play().catch(() => undefined);
    }
  }, []);

  useEffect(() => {
    if (!open) {
      setError(null);
      return;
    }
    if (!window.isSecureContext) {
      setError('Camera access requires HTTPS or localhost. Paste the invitation link or code instead.');
      return;
    }
    if (!navigator.mediaDevices?.getUserMedia) {
      setError('Camera access is unavailable in this browser. Paste the invitation link or code instead.');
      return;
    }

    let cancelled = false;
    let timer: number | null = null;

    const DetectorCtor = (
      globalThis as unknown as {
        BarcodeDetector?: new (options?: { formats?: string[] }) => BarcodeDetectorLike;
      }
    ).BarcodeDetector;
    const detector = DetectorCtor ? new DetectorCtor({ formats: ['qr_code'] }) : null;

    const scanFrame = async () => {
      if (cancelled) return;
      const video = videoRef.current;
      if (video && video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && video.videoWidth > 0) {
        try {
          if (detector) {
            const barcodes = await detector.detect(video);
            const value = barcodes.find((item) => item.rawValue)?.rawValue?.trim();
            if (value) {
              onScanRef.current(value);
              onCloseRef.current();
              return;
            }
          } else {
            const canvas = canvasRef.current ?? document.createElement('canvas');
            canvasRef.current = canvas;
            canvas.width = video.videoWidth;
            canvas.height = video.videoHeight;
            const ctx = canvas.getContext('2d', { willReadFrequently: true });
            if (ctx) {
              ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
              const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
              const decoded = jsQR(imageData.data, imageData.width, imageData.height, {
                inversionAttempts: 'dontInvert',
              });
              const value = decoded?.data.trim();
              if (value) {
                onScanRef.current(value);
                onCloseRef.current();
                return;
              }
            }
          }
        } catch {
          // Ignore transient frame decode failures while scanning
        }
      }
      if (!cancelled) {
        timer = window.setTimeout(() => {
          void scanFrame();
        }, 250);
      }
    };

    const startWithStream = (mediaStream: MediaStream) => {
      if (cancelled) {
        mediaStream.getTracks().forEach((track) => track.stop());
        return;
      }
      streamRef.current = mediaStream;
      setError(null);
      const video = videoRef.current;
      if (video) {
        video.srcObject = mediaStream;
        void video.play().catch(() => undefined);
      }
      timer = window.setTimeout(() => {
        void scanFrame();
      }, 250);
    };

    if (requestTick === 0 && streamRef.current) {
      startWithStream(streamRef.current);
    } else if (requestTick === 0 && initialError) {
      setError(initialError);
    } else {
      setError(null);
      void navigator.mediaDevices
        .getUserMedia({ video: { facingMode: { ideal: 'environment' } }, audio: false })
        .then(startWithStream)
        .catch(() => {
          if (!cancelled) {
            setError('Camera permission was denied or unavailable. Allow camera access and try again.');
          }
        });
    }

    return () => {
      cancelled = true;
      if (timer !== null) window.clearTimeout(timer);
      streamRef.current?.getTracks().forEach((track) => track.stop());
      streamRef.current = null;
    };
  }, [open, requestTick, initialError]);

  return (
    <SendriftModal open={open} titleId="qr-scanner-title" variant="sheet" closeOnBackdrop onClose={onClose}>
      <div className="sr-modal-shell">
        <header className="sr-modal-header">
          <div className="sr-column sr-modal-heading">
            <h2 id="qr-scanner-title" className="sr-headline">Scan QR invitation</h2>
            <span className="sr-small sr-muted">Point your camera at a Sendrift QR code</span>
          </div>
          <button type="button" className="sr-icon-button sr-modal-close" aria-label="Close scanner" onClick={onClose}>
            <Icon name="close" size={18} />
          </button>
        </header>
        <div className="sr-modal-body">
          {error ? (
            <div className="sr-qr-error-card" role="alert">
              <span className="sr-avatar sr-avatar-outlined"><Icon name="error" size={18} /></span>
              <p className="sr-small sr-muted">{error}</p>
            </div>
          ) : (
            <div className="sr-qr-viewport">
              <video
                ref={attachVideoRef}
                playsInline
                muted
                autoPlay
                className="sr-qr-video"
              />
              <div className="sr-qr-reticle" aria-hidden="true" />
            </div>
          )}
        </div>
        <footer className="sr-modal-footer">
          <button type="button" className="sr-button" onClick={onClose}>
            Close
          </button>
          {error && (
            <button
              type="button"
              className="sr-button sr-primary"
              onClick={() => setRequestTick((prev) => prev + 1)}
            >
              Try camera again
            </button>
          )}
        </footer>
      </div>
    </SendriftModal>
  );
}
