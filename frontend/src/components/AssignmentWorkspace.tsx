import { useEffect, useRef, useState, type DragEvent } from 'react';
import { motion } from 'motion/react';
import { api } from '../api';
import type {
  AssignmentResponse,
  AssignmentResultResponse,
  PlagiarismMatchResponse,
  Role,
  SubmissionResponse,
  SubmissionStatus,
} from '../types';
import { ErrorBanner } from './ErrorBanner';
import {
  AlertCircleIcon,
  CheckCircleIcon,
  ChevronLeftIcon,
  DownloadIcon,
  ShieldIcon,
  SlidersIcon,
  UploadIcon,
} from './Icons';
import { LiveConsole } from './LiveConsole';
import { OverrideGradeSheet } from './Modals';
import { APPLE_SPRING, StatusBadge } from './MotionPrimitives';

interface AssignmentWorkspaceProps {
  token: string;
  userRole: Role;
  userId: number;
  assignment: AssignmentResponse;
  onBack: () => void;
}

export function AssignmentWorkspace({
  token,
  userRole,
  userId,
  assignment,
  onBack,
}: AssignmentWorkspaceProps) {
  const isStaff = userRole === 'TEACHER' || userRole === 'ADMIN';
  const [tab, setTab] = useState<'results' | 'plagiarism' | 'yaml'>('results');

  // Student submission state
  const storageKey = `ag_last_sub_${userId}_${assignment.id}`;
  const [activeSubmissionId, setActiveSubmissionId] = useState<number | null>(() => {
    const saved = localStorage.getItem(storageKey);
    return saved ? Number(saved) : null;
  });
  const [submissionDetail, setSubmissionDetail] = useState<SubmissionResponse | null>(null);
  const [dragging, setDragging] = useState(false);
  const [uploading, setUploading] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);

  // Staff state
  const [results, setResults] = useState<AssignmentResultResponse[]>([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [plagiarism, setPlagiarism] = useState<PlagiarismMatchResponse[] | null>(null);
  const [loadingPlagiarism, setLoadingPlagiarism] = useState(false);
  const [overrideTarget, setOverrideTarget] = useState<{
    submissionId: number;
    score: number | null;
    maxScore: number | null;
  } | null>(null);

  const [error, setError] = useState<unknown>(null);

  const loadSubmissionDetail = async (submissionId: number) => {
    try {
      const detail = await api.getSubmission(token, submissionId);
      setSubmissionDetail(detail);
    } catch (err) {
      setError(err);
    }
  };

  const loadResults = async () => {
    try {
      const rows = await api.getAssignmentResults(token, assignment.id);
      setResults(rows);
    } catch (err) {
      setError(err);
    }
  };

  useEffect(() => {
    setError(null);
    setSubmissionDetail(null);
    if (isStaff) {
      loadResults();
    } else if (activeSubmissionId != null) {
      loadSubmissionDetail(activeSubmissionId);
    }
  }, [assignment.id, isStaff]);

  const handleUploadFile = async (file: File | undefined) => {
    if (!file) return;
    setError(null);
    setUploading(true);
    try {
      const accepted = await api.submitArchive(token, assignment.id, file);
      localStorage.setItem(storageKey, String(accepted.submissionId));
      setActiveSubmissionId(accepted.submissionId);
      await loadSubmissionDetail(accepted.submissionId);
    } catch (err) {
      setError(err);
    } finally {
      setUploading(false);
    }
  };

  const handleDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setDragging(false);
    handleUploadFile(e.dataTransfer.files?.[0]);
  };

  const handleTerminalStatus = (_status: SubmissionStatus) => {
    if (activeSubmissionId != null) {
      loadSubmissionDetail(activeSubmissionId);
    }
    if (isStaff) {
      loadResults();
    }
  };

  const runPlagiarism = async () => {
    setLoadingPlagiarism(true);
    setError(null);
    try {
      const matches = await api.getPlagiarism(token, assignment.id);
      setPlagiarism(matches);
    } catch (err) {
      setError(err);
    } finally {
      setLoadingPlagiarism(false);
    }
  };

  useEffect(() => {
    if (isStaff && tab === 'plagiarism' && plagiarism === null) {
      runPlagiarism();
    }
  }, [tab, isStaff]);

  const filteredResults = results.filter((r) => {
    const q = searchQuery.trim().toLowerCase();
    return (
      r.studentEmail.toLowerCase().includes(q) ||
      (r.studentName?.toLowerCase().includes(q) ?? false)
    );
  });

  return (
    <motion.div
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={APPLE_SPRING}
      style={{ display: 'flex', flexDirection: 'column', gap: 18 }}
    >
      {/* Header / Wayfinding */}
      <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: 16, flexWrap: 'wrap' }}>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
          <button
            type="button"
            className="btn btn-ghost pressable"
            onClick={onBack}
            style={{ alignSelf: 'flex-start', paddingLeft: 4 }}
          >
            <ChevronLeftIcon />
            Back to Course
          </button>
          <h1 className="t-display">{assignment.title}</h1>
          {assignment.description && <p className="t-body" style={{ margin: 0, color: 'var(--text-secondary)' }}>{assignment.description}</p>}
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginTop: 4 }}>
            <span className="badge badge-neutral tabular-nums">Max Score: {assignment.maxScore}</span>
            <span className="badge badge-neutral tabular-nums">Max Attempts: {assignment.maxSubmissions}</span>
            {assignment.latePenaltyPerDay > 0 && (
              <span className="badge badge-warning tabular-nums">
                Late Penalty: {Math.round(assignment.latePenaltyPerDay * 100)}%/day
              </span>
            )}
            {assignment.deadline && (
              <span className="badge badge-neutral tabular-nums">
                Due {new Date(assignment.deadline).toLocaleString()}
              </span>
            )}
          </div>
        </div>
      </div>

      <ErrorBanner error={error} />

      {/* STUDENT VIEW */}
      {!isStaff && (
        <>
          <section className="card" aria-label="Submit code archive">
            <div className="card-header">
              <div>
                <h2 className="t-title">Submit Solution</h2>
                <p className="t-caption" style={{ margin: '4px 0 0' }}>
                  Upload a <span className="mono">.zip</span> archive containing your Java source files.
                </p>
              </div>
            </div>

            <div
              className={`dropzone${dragging ? ' active' : ''}`}
              onDragOver={(e) => {
                e.preventDefault();
                setDragging(true);
              }}
              onDragLeave={() => setDragging(false)}
              onDrop={handleDrop}
              onClick={() => fileInputRef.current?.click()}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') {
                  e.preventDefault();
                  fileInputRef.current?.click();
                }
              }}
            >
              <UploadIcon width={26} height={26} style={{ color: 'var(--accent)' }} />
              <div style={{ fontWeight: 600 }}>
                {uploading ? 'Uploading & queueing sandbox…' : 'Drop your .zip archive here or click to browse'}
              </div>
              <div className="t-caption">
                Runs in an isolated sandbox with live console streaming.
              </div>
              <input
                ref={fileInputRef}
                type="file"
                accept=".zip,application/zip"
                style={{ display: 'none' }}
                onChange={(e) => {
                  handleUploadFile(e.target.files?.[0]);
                  e.target.value = '';
                }}
              />
            </div>
          </section>

          {activeSubmissionId != null && (
            <section className="card" style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 12 }}>
                <div>
                  <h2 className="t-title">
                    Submission #{activeSubmissionId}
                    {submissionDetail ? ` · Attempt ${submissionDetail.attemptNumber}` : ''}
                  </h2>
                  {submissionDetail?.overrideReason && (
                    <p className="t-caption" style={{ margin: '4px 0 0' }}>
                      Override note: {submissionDetail.overrideReason}
                    </p>
                  )}
                </div>
                {submissionDetail && (
                  <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                    <StatusBadge status={submissionDetail.status} />
                    {submissionDetail.score != null && (
                      <div className="t-title tabular-nums">
                        {submissionDetail.score} / {submissionDetail.maxScore ?? assignment.maxScore}
                      </div>
                    )}
                  </div>
                )}
              </div>

              <LiveConsole
                token={token}
                submissionId={activeSubmissionId}
                initialStatus={submissionDetail?.status ?? 'QUEUED'}
                onTerminalStatus={handleTerminalStatus}
              />

              {submissionDetail && submissionDetail.testResults.length > 0 && (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Test</th>
                        <th>Result</th>
                        <th>Points</th>
                        <th>Details</th>
                      </tr>
                    </thead>
                    <tbody>
                      {submissionDetail.testResults.map((tr, idx) => (
                        <tr key={`${tr.testName}-${idx}`}>
                          <td className="mono">{tr.testName}</td>
                          <td>
                            {tr.passed ? (
                              <span className="badge badge-success">
                                <CheckCircleIcon width={14} height={14} />
                                Passed
                              </span>
                            ) : (
                              <span className="badge badge-error">
                                <AlertCircleIcon width={14} height={14} />
                                Failed
                              </span>
                            )}
                          </td>
                          <td className="tabular-nums">{tr.pointsEarned}</td>
                          <td style={{ color: 'var(--text-secondary)' }}>{tr.message || '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}
        </>
      )}

      {/* TEACHER / ADMIN VIEW */}
      {isStaff && (
        <>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
            <div className="segmented" role="tablist" aria-label="Assignment views">
              {(
                [
                  { id: 'results', label: 'Results' },
                  { id: 'plagiarism', label: 'Plagiarism' },
                  { id: 'yaml', label: 'Rubric YAML' },
                ] as const
              ).map((item) => {
                const active = tab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    className="segmented-btn"
                    onClick={() => setTab(item.id)}
                  >
                    {active && (
                      <motion.span
                        layoutId="staff-tab-pill"
                        className="segmented-pill"
                        transition={APPLE_SPRING}
                      />
                    )}
                    <span style={{ position: 'relative', zIndex: 1 }}>{item.label}</span>
                  </button>
                );
              })}
            </div>

            {tab === 'results' && (
              <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <input
                  className="input"
                  style={{ width: 220, minHeight: 34 }}
                  placeholder="Filter by student email…"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
                <button
                  type="button"
                  className="btn btn-secondary pressable"
                  onClick={() => api.downloadResultsCsv(token, assignment.id).catch(setError)}
                >
                  <DownloadIcon width={16} height={16} />
                  Export CSV
                </button>
              </div>
            )}

            {tab === 'plagiarism' && (
              <button
                type="button"
                className="btn btn-secondary pressable"
                onClick={runPlagiarism}
                disabled={loadingPlagiarism}
              >
                <ShieldIcon width={16} height={16} />
                {loadingPlagiarism ? 'Analyzing…' : 'Re-run Analysis'}
              </button>
            )}
          </div>

          {tab === 'results' && (
            <section className="card">
              {filteredResults.length === 0 ? (
                <p className="t-caption" style={{ margin: 0 }}>
                  No submissions recorded for this assignment yet.
                </p>
              ) : (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Student</th>
                        <th>Attempt</th>
                        <th>Status</th>
                        <th>Score</th>
                        <th>Submitted</th>
                        <th>Actions</th>
                      </tr>
                    </thead>
                    <tbody>
                      {filteredResults.map((row) => (
                        <tr key={row.submissionId}>
                          <td>
                            <div style={{ fontWeight: 500 }}>{row.studentName || row.studentEmail}</div>
                            {row.studentName && <div className="t-caption">{row.studentEmail}</div>}
                            {row.overrideReason && (
                              <div className="t-caption">Override: {row.overrideReason}</div>
                            )}
                          </td>
                          <td className="tabular-nums">#{row.attemptNumber}</td>
                          <td>
                            <StatusBadge status={row.status} />
                          </td>
                          <td className="tabular-nums" style={{ fontWeight: 600 }}>
                            {row.score != null ? `${row.score} / ${row.maxScore ?? assignment.maxScore}` : '—'}
                          </td>
                          <td className="t-caption tabular-nums">
                            {new Date(row.submittedAt).toLocaleString()}
                          </td>
                          <td>
                            <div style={{ display: 'flex', gap: 6 }}>
                              <button
                                type="button"
                                className="btn btn-secondary pressable"
                                style={{ minHeight: 28, padding: '4px 10px', fontSize: '0.8rem' }}
                                onClick={() => {
                                  setActiveSubmissionId(row.submissionId);
                                  loadSubmissionDetail(row.submissionId);
                                }}
                              >
                                Inspect
                              </button>
                              <button
                                type="button"
                                className="btn btn-ghost pressable"
                                style={{ minHeight: 28, padding: '4px 10px', fontSize: '0.8rem' }}
                                onClick={() =>
                                  setOverrideTarget({
                                    submissionId: row.submissionId,
                                    score: row.score,
                                    maxScore: row.maxScore ?? assignment.maxScore,
                                  })
                                }
                              >
                                <SlidersIcon width={14} height={14} />
                                Override
                              </button>
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}

          {tab === 'results' && activeSubmissionId != null && submissionDetail && (
            <section className="card" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <h3 className="t-headline">
                  Inspecting #{submissionDetail.id} — {submissionDetail.studentName ? `${submissionDetail.studentName} (${submissionDetail.studentEmail})` : submissionDetail.studentEmail}
                </h3>
                <button
                  type="button"
                  className="btn btn-ghost pressable"
                  onClick={() => {
                    setActiveSubmissionId(null);
                    setSubmissionDetail(null);
                  }}
                >
                  Close
                </button>
              </div>
              <LiveConsole
                token={token}
                submissionId={submissionDetail.id}
                initialStatus={submissionDetail.status}
                onTerminalStatus={handleTerminalStatus}
              />
              {submissionDetail.testResults.length > 0 && (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Test</th>
                        <th>Result</th>
                        <th>Points</th>
                        <th>Message</th>
                      </tr>
                    </thead>
                    <tbody>
                      {submissionDetail.testResults.map((tr, idx) => (
                        <tr key={`${tr.testName}-${idx}`}>
                          <td className="mono">{tr.testName}</td>
                          <td>
                            <span className={`badge ${tr.passed ? 'badge-success' : 'badge-error'}`}>
                              {tr.passed ? 'Passed' : 'Failed'}
                            </span>
                          </td>
                          <td className="tabular-nums">{tr.pointsEarned}</td>
                          <td style={{ color: 'var(--text-secondary)' }}>{tr.message || '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}

          {tab === 'plagiarism' && (
            <section className="card">
              {loadingPlagiarism ? (
                <p className="t-caption" style={{ margin: 0 }}>Computing 5-gram Jaccard similarity…</p>
              ) : !plagiarism || plagiarism.length === 0 ? (
                <p className="t-caption" style={{ margin: 0 }}>
                  At least two student submissions are needed for pairwise plagiarism comparison.
                </p>
              ) : (
                <div className="table-wrap">
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Student A</th>
                        <th>Student B</th>
                        <th>Similarity</th>
                      </tr>
                    </thead>
                    <tbody>
                      {plagiarism.map((m) => {
                        const pct = Math.round(m.similarityScore * 100);
                        const tone =
                          pct >= 70 ? 'badge-error' : pct >= 40 ? 'badge-warning' : 'badge-success';
                        return (
                          <tr key={`${m.submissionAId}-${m.submissionBId}`}>
                            <td>
                              <div style={{ fontWeight: 500 }}>{m.studentAName || m.studentAEmail}</div>
                              {m.studentAName && <div className="t-caption">{m.studentAEmail}</div>}
                            </td>
                            <td>
                              <div style={{ fontWeight: 500 }}>{m.studentBName || m.studentBEmail}</div>
                              {m.studentBName && <div className="t-caption">{m.studentBEmail}</div>}
                            </td>
                            <td>
                              <span className={`badge ${tone} tabular-nums`}>{pct}%</span>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </section>
          )}

          {tab === 'yaml' && (
            <section className="card">
              <pre
                className="mono"
                style={{
                  margin: 0,
                  padding: 14,
                  borderRadius: 12,
                  background: 'var(--bg-canvas)',
                  border: '1px solid var(--separator)',
                  overflowX: 'auto',
                  fontSize: '0.82rem',
                }}
              >
                {assignment.configYaml || 'No YAML configuration available.'}
              </pre>
            </section>
          )}
        </>
      )}

      <OverrideGradeSheet
        open={overrideTarget != null}
        onClose={() => setOverrideTarget(null)}
        token={token}
        submissionId={overrideTarget?.submissionId ?? null}
        currentScore={overrideTarget?.score ?? null}
        maxScore={overrideTarget?.maxScore ?? null}
        onSaved={(updated) => {
          setSubmissionDetail(updated);
          loadResults();
        }}
      />
    </motion.div>
  );
}
