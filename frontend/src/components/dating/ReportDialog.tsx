import { useMemo, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { Modal } from '@/components/common/Modal';
import { PhotoPicker } from '@/components/common/PhotoPicker';
import { TextAreaField } from '@/components/common/TextAreaField';
import { createComplaint } from '@/features/reports/reportApi';
import { checkPhotos } from '@/features/profile/photoRules';
import { t } from '@/i18n';

const MIN_REASON = 10;
const MAX_REASON = 1000;
const MAX_EVIDENCE = 5;

interface ReportDialogProps {
  open: boolean;
  userId: number;
  name: string;
  onClose: () => void;
}

function ReportForm({ userId, name, onClose }: Omit<ReportDialogProps, 'open'>) {
  const [reason, setReason] = useState('');
  const [files, setFiles] = useState<File[]>([]);
  const problems = useMemo(() => checkPhotos(files, MAX_EVIDENCE), [files]);
  const trimmed = reason.trim();
  const reasonError =
    trimmed.length > 0 && trimmed.length < MIN_REASON ? t('Please write at least {minReason} characters.', { minReason: MIN_REASON }) : undefined;

  const report = useMutation({ mutationFn: () => createComplaint({ complainedId: userId, reason: trimmed }, files) });

  if (report.isSuccess) {
    return (
      <>
        <Alert tone="success">{t('Thank you. A moderator will review your report.')}</Alert>
        <div className="modal__actions">
          <Button onClick={onClose}>{t('Close')}</Button>
        </div>
      </>
    );
  }

  return (
    <form
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        if (trimmed.length >= MIN_REASON && problems.length === 0) report.mutate();
      }}
    >
      <p className="modal__body">
        {t('Tell us what happened with {name}. Reports go to our moderators; {name2} is not told who reported them.', { name, name2: name })}
      </p>
      {report.isError && <Alert tone="error">{toUserMessage(report.error, t("We couldn't send your report. Please try again."))}</Alert>}
      <TextAreaField
        label={t('What happened?')}
        rows={5}
        maxLength={MAX_REASON}
        hint={t('{minReason} to {maxReason} characters.', { minReason: MIN_REASON, maxReason: MAX_REASON })}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
        error={reasonError}
      />
      <p className="field__label">{t('Screenshots (optional, up to {maxEvidence})', { maxEvidence: MAX_EVIDENCE })}</p>
      <PhotoPicker files={files} problems={problems} onChange={setFiles} label={t('Add screenshots')} />
      <div className="modal__actions">
        <Button variant="secondary" onClick={onClose} disabled={report.isPending}>
          {t('Cancel')}
        </Button>
        <Button type="submit" loading={report.isPending} disabled={trimmed.length < MIN_REASON || problems.length > 0}>
          {t('Send report')}
        </Button>
      </div>
    </form>
  );
}

export function ReportDialog({ open, userId, name, onClose }: ReportDialogProps) {
  return (
    <Modal open={open} title={t('Report {name}', { name })} onClose={onClose}>
      <ReportForm userId={userId} name={name} onClose={onClose} />
    </Modal>
  );
}
