import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { Modal } from '@/components/common/Modal';
import { TextAreaField } from '@/components/common/TextAreaField';
import { reportChatPhoto } from '@/features/reports/reportApi';

const MAX_REASON = 1000; // ChatPhotoReportDTO @Size(max = 1000)

interface ReportPhotoDialogProps {
  open: boolean;
  conversationId: number;
  messageId: number;
  name: string;
  onClose: () => void;
}

function ReportPhotoForm({ conversationId, messageId, name, onClose }: Omit<ReportPhotoDialogProps, 'open'>) {
  const [reason, setReason] = useState('');
  const report = useMutation({ mutationFn: () => reportChatPhoto(conversationId, messageId, reason) });

  if (report.isSuccess) {
    return (
      <>
        <Alert tone="success">Thank you. A moderator will look at this photo.</Alert>
        <div className="modal__actions">
          <Button onClick={onClose}>Close</Button>
        </div>
      </>
    );
  }

  return (
    <form
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        report.mutate();
      }}
    >
      <p className="modal__body">
        A moderator will see this photo and can act on {name}&rsquo;s account. {name} is not told who reported it.
      </p>
      {report.isError && <Alert tone="error">{toUserMessage(report.error, "We couldn't send your report. Please try again.")}</Alert>}
      <TextAreaField
        label="What is wrong with it? (optional)"
        rows={4}
        maxLength={MAX_REASON}
        hint={`Up to ${MAX_REASON} characters.`}
        value={reason}
        onChange={(event) => setReason(event.target.value)}
      />
      <div className="modal__actions">
        <Button variant="secondary" onClick={onClose} disabled={report.isPending}>
          Cancel
        </Button>
        <Button type="submit" loading={report.isPending}>
          Report photo
        </Button>
      </div>
    </form>
  );
}

/** V14: the recipient of a chat photo reports it to the moderators (manual moderation does not screen chat photos). */
export function ReportPhotoDialog({ open, conversationId, messageId, name, onClose }: ReportPhotoDialogProps) {
  return (
    <Modal open={open} title="Report this photo" onClose={onClose}>
      {/* Keyed by message: a fresh form (and outcome) for every photo. */}
      <ReportPhotoForm key={messageId} conversationId={conversationId} messageId={messageId} name={name} onClose={onClose} />
    </Modal>
  );
}
