import { useState, type FormEvent } from 'react';
import { api } from '../api';
import type { AssignmentResponse, CourseResponse, Role, SubmissionResponse } from '../types';
import { ErrorBanner } from './ErrorBanner';
import { Sheet } from './MotionPrimitives';

const DEFAULT_YAML = `language: java
image: maven:3.9-eclipse-temurin-21
tests:
  command: mvn -o -q test
  reportsDir: target/surefire-reports
grading:
  - test: testAddition
    points: 2
  - test: testDivisionParZero
    points: 3
limits:
  timeoutSeconds: 30
  memoryMb: 256
  network: false
`;

export function CreateCourseSheet({
  open,
  onClose,
  token,
  onCreated,
}: {
  open: boolean;
  onClose: () => void;
  token: string;
  onCreated: (course: CourseResponse) => void;
}) {
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const course = await api.createCourse(token, name);
      setName('');
      onCreated(course);
      onClose();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} title="New Course">
      <ErrorBanner error={error} />
      <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        <label className="field">
          <span className="field-label">Course Name</span>
          <input
            className="input"
            required
            placeholder="e.g. Algorithms & Data Structures"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </label>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <button type="button" className="btn btn-secondary pressable" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary pressable" disabled={busy}>
            {busy ? 'Creating…' : 'Create Course'}
          </button>
        </div>
      </form>
    </Sheet>
  );
}

export function JoinCourseSheet({
  open,
  onClose,
  token,
  onJoined,
}: {
  open: boolean;
  onClose: () => void;
  token: string;
  onJoined: (courseId: number) => void;
}) {
  const [joinCode, setJoinCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const enrollment = await api.joinCourse(token, joinCode.trim());
      setJoinCode('');
      onJoined(enrollment.courseId);
      onClose();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} title="Join Course">
      <ErrorBanner error={error} />
      <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        <label className="field">
          <span className="field-label">8-Character Join Code</span>
          <input
            className="input mono"
            required
            placeholder="e.g. K7M9P2XQ"
            value={joinCode}
            onChange={(e) => setJoinCode(e.target.value.toUpperCase())}
          />
        </label>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <button type="button" className="btn btn-secondary pressable" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary pressable" disabled={busy}>
            {busy ? 'Joining…' : 'Join Course'}
          </button>
        </div>
      </form>
    </Sheet>
  );
}

export function PublishAssignmentSheet({
  open,
  onClose,
  token,
  courseId,
  onPublished,
}: {
  open: boolean;
  onClose: () => void;
  token: string;
  courseId: number;
  onPublished: (assignment: AssignmentResponse) => void;
}) {
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [deadline, setDeadline] = useState('');
  const [maxSubmissions, setMaxSubmissions] = useState('5');
  const [latePenalty, setLatePenalty] = useState('0.1');
  const [configYaml, setConfigYaml] = useState(DEFAULT_YAML);
  const [testsArchive, setTestsArchive] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!testsArchive) {
      setError(new Error('Please select a hidden tests ZIP archive.'));
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const created = await api.createAssignment(
        token,
        courseId,
        {
          title,
          description: description.trim() || undefined,
          deadline: deadline ? new Date(deadline).toISOString() : null,
          maxSubmissions: Number(maxSubmissions) || 10,
          latePenaltyPerDay: Number(latePenalty) || 0,
        },
        configYaml,
        testsArchive,
      );
      setTitle('');
      setDescription('');
      setDeadline('');
      setTestsArchive(null);
      onPublished(created);
      onClose();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} title="Publish Assignment">
      <ErrorBanner error={error} />
      <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <label className="field">
          <span className="field-label">Title</span>
          <input
            className="input"
            required
            placeholder="TP1 — Calculator"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>

        <label className="field">
          <span className="field-label">Description</span>
          <input
            className="input"
            placeholder="Brief instructions for students"
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </label>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
          <label className="field">
            <span className="field-label">Max Attempts</span>
            <input
              className="input tabular-nums"
              type="number"
              min={1}
              max={100}
              value={maxSubmissions}
              onChange={(e) => setMaxSubmissions(e.target.value)}
            />
          </label>
          <label className="field">
            <span className="field-label">Late Penalty / Day (0–1)</span>
            <input
              className="input tabular-nums"
              type="number"
              step="0.05"
              min={0}
              max={1}
              value={latePenalty}
              onChange={(e) => setLatePenalty(e.target.value)}
            />
          </label>
        </div>

        <label className="field">
          <span className="field-label">Deadline (optional)</span>
          <input
            className="input"
            type="datetime-local"
            value={deadline}
            onChange={(e) => setDeadline(e.target.value)}
          />
        </label>

        <label className="field">
          <span className="field-label">Assignment Rubric (config.yml)</span>
          <textarea
            className="textarea mono"
            style={{ minHeight: 160, fontSize: '0.8rem' }}
            value={configYaml}
            onChange={(e) => setConfigYaml(e.target.value)}
          />
        </label>

        <label className="field">
          <span className="field-label">Hidden Tests Archive (.zip)</span>
          <input
            type="file"
            accept=".zip,application/zip"
            required
            onChange={(e) => setTestsArchive(e.target.files?.[0] ?? null)}
          />
        </label>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 4 }}>
          <button type="button" className="btn btn-secondary pressable" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary pressable" disabled={busy}>
            {busy ? 'Publishing…' : 'Publish Assignment'}
          </button>
        </div>
      </form>
    </Sheet>
  );
}

export function ProvisionUserSheet({
  open,
  onClose,
  token,
}: {
  open: boolean;
  onClose: () => void;
  token: string;
}) {
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState<Role>('TEACHER');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const [createdEmail, setCreatedEmail] = useState<string | null>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setCreatedEmail(null);
    try {
      const user = await api.createUser(token, { email, password, role, fullName });
      setCreatedEmail(`${user.fullName || user.email} (${user.role})`);
      setFullName('');
      setEmail('');
      setPassword('');
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} title="Provision Account">
      <ErrorBanner error={error} />
      {createdEmail && (
        <div className="badge badge-success" style={{ padding: '8px 12px', borderRadius: 10 }}>
          Created {createdEmail}
        </div>
      )}
      <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <label className="field">
          <span className="field-label">Full Name</span>
          <input
            className="input"
            type="text"
            placeholder="Dr. Karim Benali"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
          />
        </label>
        <label className="field">
          <span className="field-label">Email</span>
          <input
            className="input"
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        </label>
        <label className="field">
          <span className="field-label">Password</span>
          <input
            className="input"
            type="password"
            required
            minLength={8}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </label>
        <label className="field">
          <span className="field-label">Role</span>
          <select className="select" value={role} onChange={(e) => setRole(e.target.value as Role)}>
            <option value="TEACHER">TEACHER</option>
            <option value="STUDENT">STUDENT</option>
            <option value="ADMIN">ADMIN</option>
          </select>
        </label>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <button type="button" className="btn btn-secondary pressable" onClick={onClose}>
            Done
          </button>
          <button type="submit" className="btn btn-primary pressable" disabled={busy}>
            {busy ? 'Creating…' : 'Create User'}
          </button>
        </div>
      </form>
    </Sheet>
  );
}

export function OverrideGradeSheet({
  open,
  onClose,
  token,
  submissionId,
  currentScore,
  maxScore,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  token: string;
  submissionId: number | null;
  currentScore: number | null;
  maxScore: number | null;
  onSaved: (updated: SubmissionResponse) => void;
}) {
  const [newScore, setNewScore] = useState(currentScore != null ? String(currentScore) : '0');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (submissionId == null) return;
    setBusy(true);
    setError(null);
    try {
      const updated = await api.overrideGrade(token, submissionId, Number(newScore), reason);
      onSaved(updated);
      setReason('');
      onClose();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <Sheet open={open} onClose={onClose} title={`Override Grade · #${submissionId ?? ''}`}>
      <ErrorBanner error={error} />
      <form onSubmit={submit} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <label className="field">
          <span className="field-label">
            New Score {maxScore != null ? `(Max ${maxScore})` : ''}
          </span>
          <input
            className="input tabular-nums"
            type="number"
            step="0.01"
            min={0}
            max={maxScore ?? undefined}
            required
            value={newScore}
            onChange={(e) => setNewScore(e.target.value)}
          />
        </label>
        <label className="field">
          <span className="field-label">Reason</span>
          <input
            className="input"
            required
            placeholder="e.g. Partial credit for edge-case handling"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </label>
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <button type="button" className="btn btn-secondary pressable" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary pressable" disabled={busy}>
            {busy ? 'Saving…' : 'Save Grade'}
          </button>
        </div>
      </form>
    </Sheet>
  );
}
