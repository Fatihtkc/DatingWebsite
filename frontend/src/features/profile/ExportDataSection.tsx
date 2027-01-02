import { useState, type FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { ApiError, toUserMessage } from '@/api/errors';
import { Alert } from '@/components/common/Alert';
import { Button } from '@/components/common/Button';
import { FormField } from '@/components/common/FormField';
import { exportMyData } from './profileApi';

function save(file: Blob) {
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = 'soulm-data.zip';
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 60_000); // the browser may still be reading it
}

/** Everything SoulM stores about the member, as a file. */
export function ExportDataSection() {
  const [password, setPassword] = useState('');
  const download = useMutation({
    mutationFn: () => exportMyData(password),
    onSuccess: (file) => {
      setPassword('');
      save(file);
    },
  });
  const wrongPassword = download.error instanceof ApiError && download.error.code === 'INVALID_PASSWORD';

  function onSubmit(event: FormEvent) {
    event.preventDefault();
    if (password !== '') download.mutate();
  }

  return (
    <section className="settings-section" aria-labelledby="export-heading">
      <h2 id="export-heading" className="profile__heading">
        Download your data
      </h2>
      <p className="form-note">
        A ZIP file with your profile, photos, likes, matches and the messages you sent. What other people wrote to you is theirs and is not included.
      </p>
      <form className="panel" noValidate onSubmit={onSubmit}>
        <FormField
          label="Password to download"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          error={wrongPassword ? 'That is not your password.' : undefined}
        />
        {download.isError && !wrongPassword && <Alert tone="error">{toUserMessage(download.error, "We couldn't prepare your data. Please try again.")}</Alert>}
        {download.isSuccess && <Alert tone="success">Your download has started.</Alert>}
        <Button type="submit" variant="secondary" loading={download.isPending} disabled={password === ''}>
          Download my data
        </Button>
      </form>
    </section>
  );
}
