import { ApiError } from '../api';
import { AlertCircleIcon } from './Icons';

export function ErrorBanner({ error }: { error: unknown }) {
  if (!error) return null;

  const isApi = error instanceof ApiError;
  const message = error instanceof Error ? error.message : String(error);
  const traceId = isApi ? error.traceId : undefined;
  const fieldErrors = isApi ? error.fieldErrors : undefined;

  return (
    <div className="alert-banner" role="alert">
      <AlertCircleIcon width={18} height={18} style={{ flexShrink: 0, marginTop: 2 }} />
      <div style={{ display: 'flex', flexDirection: 'column', gap: 4, minWidth: 0 }}>
        <div style={{ fontWeight: 600 }}>{isApi ? error.title : 'Error'}</div>
        <div>{message}</div>
        {fieldErrors && Object.keys(fieldErrors).length > 0 && (
          <ul style={{ margin: '4px 0 0 16px', padding: 0 }}>
            {Object.entries(fieldErrors).map(([field, msg]) => (
              <li key={field}>
                <span className="mono">{field}</span>: {msg}
              </li>
            ))}
          </ul>
        )}
        {traceId && (
          <div className="t-caption mono" style={{ color: 'inherit', opacity: 0.8 }}>
            Trace ID: {traceId}
          </div>
        )}
      </div>
    </div>
  );
}
