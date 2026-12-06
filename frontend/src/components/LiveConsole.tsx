import { useEffect, useRef, useState } from 'react';
import { streamSubmissionLogs } from '../api';
import type { LogLineEvent, SubmissionStatus } from '../types';
import { StatusBadge } from './MotionPrimitives';

interface LiveConsoleProps {
  token: string;
  submissionId: number;
  initialStatus: SubmissionStatus;
  onTerminalStatus?: (status: SubmissionStatus) => void;
}

export function LiveConsole({
  token,
  submissionId,
  initialStatus,
  onTerminalStatus,
}: LiveConsoleProps) {
  const [lines, setLines] = useState<LogLineEvent[]>([]);
  const [status, setStatus] = useState<SubmissionStatus>(initialStatus);
  const [streamError, setStreamError] = useState<string | null>(null);
  const [autoScroll, setAutoScroll] = useState(true);
  const bodyRef = useRef<HTMLDivElement>(null);
  const lastLineRef = useRef<number>(0);

  useEffect(() => {
    setLines([]);
    setStatus(initialStatus);
    setStreamError(null);
    lastLineRef.current = 0;

    const close = streamSubmissionLogs(token, submissionId, 0, {
      onLog: (event) => {
        lastLineRef.current = Math.max(lastLineRef.current, event.lineNumber);
        setLines((prev) => {
          if (prev.some((l) => l.lineNumber === event.lineNumber)) return prev;
          return [...prev, event];
        });
      },
      onStatus: (terminalStatus) => {
        setStatus(terminalStatus);
        onTerminalStatus?.(terminalStatus);
      },
      onError: (err) => {
        setStreamError(err.message);
      },
    });

    return close;
  }, [token, submissionId]);

  useEffect(() => {
    if (autoScroll && bodyRef.current) {
      bodyRef.current.scrollTop = bodyRef.current.scrollHeight;
    }
  }, [lines, autoScroll]);

  return (
    <div className="console-box">
      <div className="console-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <span className="mono">Sandbox Output · #{submissionId}</span>
          <StatusBadge status={status} />
        </div>
        <button
          type="button"
          className="btn btn-ghost pressable"
          style={{ color: '#aeaeb2', minHeight: 26, padding: '2px 10px', fontSize: '0.76rem' }}
          onClick={() => setAutoScroll((v) => !v)}
        >
          {autoScroll ? 'Auto-scroll On' : 'Auto-scroll Paused'}
        </button>
      </div>

      <div className="console-body" ref={bodyRef} role="log" aria-live="polite">
        {lines.length === 0 && !streamError && (
          <div style={{ color: '#8e8e93' }}>
            {status === 'QUEUED' || status === 'RUNNING'
              ? 'Waiting for sandbox output…'
              : 'No console output recorded.'}
          </div>
        )}
        {lines.map((line) => (
          <div key={line.lineNumber} className="console-line">
            <span className="console-ln tabular-nums">{line.lineNumber}</span>
            <span>{line.content}</span>
          </div>
        ))}
        {streamError && (
          <div style={{ color: '#ff453a', marginTop: 8 }}>
            Stream interrupted: {streamError}
          </div>
        )}
      </div>
    </div>
  );
}
