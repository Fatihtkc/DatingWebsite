import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { t } from '@/i18n';

const MAX_SIDE = 1280;

interface SelfieCaptureProps {
  busy: boolean;
  onUse: (selfie: Blob) => void;
}

/**
 * Takes a photo with the front camera in the page. Only when there is no camera, or it may not be used, a file can be
 * chosen instead (on a phone that opens its camera); the moderator sees the same pose either way.
 */
export function SelfieCapture({ busy, onUse }: SelfieCaptureProps) {
  const videoRef = useRef<HTMLVideoElement>(null);
  const [stream, setStream] = useState<MediaStream | null>(null);
  const [cameraFailed, setCameraFailed] = useState(!navigator.mediaDevices?.getUserMedia);
  const [selfie, setSelfie] = useState<{ blob: Blob; url: string } | null>(null);
  const [fileProblem, setFileProblem] = useState<string | null>(null);

  useEffect(() => {
    if (videoRef.current) videoRef.current.srcObject = stream;
    return () => stream?.getTracks().forEach((track) => track.stop()); // the camera light goes off with the page, too
  }, [stream]);

  useEffect(() => () => {
    if (selfie) URL.revokeObjectURL(selfie.url);
  }, [selfie]);

  async function openCamera() {
    setSelfie(null);
    try {
      setStream(await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' }, audio: false }));
    } catch {
      setCameraFailed(true); // refused, or none
    }
  }

  function take() {
    const video = videoRef.current;
    if (!video || video.videoWidth === 0) return;
    const scale = Math.min(1, MAX_SIDE / Math.max(video.videoWidth, video.videoHeight));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(video.videoWidth * scale);
    canvas.height = Math.round(video.videoHeight * scale);
    canvas.getContext('2d')?.drawImage(video, 0, 0, canvas.width, canvas.height);
    canvas.toBlob(
      (blob) => {
        if (blob) show(blob);
        setStream(null);
      },
      'image/jpeg',
      0.9,
    );
  }

  function show(blob: Blob) {
    setSelfie({ blob, url: URL.createObjectURL(blob) });
  }

  function choose(file: File | undefined) {
    if (!file) return;
    const ok = (file.type === 'image/jpeg' || file.type === 'image/png') && file.size <= 5 * 1024 * 1024;
    setFileProblem(ok ? null : t('Choose a JPG or PNG image of up to 5 MB.'));
    if (ok) show(file);
  }

  if (selfie) {
    return (
      <div className="selfie">
        <img src={selfie.url} alt={t('Your selfie')} className="selfie__view" />
        <div className="selfie__actions">
          <Button onClick={() => onUse(selfie.blob)} loading={busy}>
            {t('Send this selfie')}
          </Button>
          <Button variant="secondary" disabled={busy} onClick={() => (cameraFailed ? setSelfie(null) : void openCamera())}>
            {t('Take another')}
          </Button>
        </div>
      </div>
    );
  }

  if (cameraFailed) {
    return (
      <div className="selfie">
        <Alert tone="info">{t('We can’t use a camera here. Allow it in your browser and reload the page, or choose a photo you take now.')}</Alert>
        <label className="btn btn--secondary">
          {t('Choose a photo')}
          <input
            type="file"
            accept="image/jpeg,image/png"
            capture="user"
            className="visually-hidden"
            onChange={(event) => choose(event.target.files?.[0])}
          />
        </label>
        {fileProblem && (
          <p className="field__error" role="alert">
            {fileProblem}
          </p>
        )}
      </div>
    );
  }

  return (
    <div className="selfie">
      {stream ? (
        <>
          <video ref={videoRef} className="selfie__view selfie__view--live" autoPlay muted playsInline aria-label={t('Camera preview')} />
          <Button onClick={take}>{t('Take the photo')}</Button>
        </>
      ) : (
        <Button onClick={() => void openCamera()}>{t('Open the camera')}</Button>
      )}
    </div>
  );
}
