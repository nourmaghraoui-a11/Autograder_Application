import { useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { api } from '../api';
import type { AuthResponse, Role } from '../types';
import { ErrorBanner } from './ErrorBanner';
import { TerminalIcon } from './Icons';
import { APPLE_SPRING } from './MotionPrimitives';

interface AuthViewProps {
  onAuthenticated: (auth: AuthResponse) => void;
}

const DEMO_ACCOUNTS: Array<{ label: string; name: string; email: string; password: string; role: Role }> = [
  {
    label: 'Admin',
    name: 'Amine Mansouri',
    email: 'amine.mansouri@univ-atlas.edu',
    password: 'AdminStrongPass123!',
    role: 'ADMIN',
  },
  {
    label: 'Prof',
    name: 'Dr. Karim Benali',
    email: 'karim.benali@univ-atlas.edu',
    password: 'TeacherPass123!',
    role: 'TEACHER',
  },
  {
    label: 'Student',
    name: 'Salma El Amrani',
    email: 'salma.elamrani@etu.univ-atlas.edu',
    password: 'StudentPass123!',
    role: 'STUDENT',
  },
];

export function AuthView({ onAuthenticated }: AuthViewProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState<Role>('STUDENT');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);
    try {
      const result =
        mode === 'login'
          ? await api.login(email, password)
          : await api.register(email, password, fullName, role);
      onAuthenticated(result);
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  };

  const quickLogin = async (account: (typeof DEMO_ACCOUNTS)[number]) => {
    setError(null);
    setEmail(account.email);
    setPassword(account.password);
    setSubmitting(true);
    try {
      const result = await api.login(account.email, account.password);
      onAuthenticated(result);
    } catch (err) {
      setError(err);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <main className="auth-page">
      <motion.section
        className="auth-card"
        initial={{ opacity: 0, y: 12 }}
        animate={{ opacity: 1, y: 0 }}
        transition={APPLE_SPRING}
        aria-label="Authentication"
      >
        <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
          <div className="brand-mark">
            <div className="brand-icon">
              <TerminalIcon width={17} height={17} />
            </div>
            <span>Autograder</span>
          </div>
          <h1 className="t-display">
            {mode === 'login' ? 'Sign in to Studio' : 'Create Account'}
          </h1>
          <p className="t-caption">
            {mode === 'login'
              ? 'Sign in as Admin, Professor, or Student to manage courses, grade submissions, or submit labs.'
              : 'Register as Student, Professor, or Admin with your full name and academic email.'}
          </p>
        </div>

        <div className="segmented" role="tablist" aria-label="Authentication mode" style={{ width: '100%' }}>
          {(['login', 'register'] as const).map((tab) => {
            const active = mode === tab;
            return (
              <button
                key={tab}
                type="button"
                role="tab"
                aria-selected={active}
                className="segmented-btn"
                style={{ flex: 1 }}
                onClick={() => {
                  setMode(tab);
                  setError(null);
                }}
              >
                {active && (
                  <motion.span
                    layoutId="auth-tab-pill"
                    className="segmented-pill"
                    transition={APPLE_SPRING}
                  />
                )}
                <span style={{ position: 'relative', zIndex: 1 }}>
                  {tab === 'login' ? 'Sign In' : 'Register'}
                </span>
              </button>
            );
          })}
        </div>

        <ErrorBanner error={error} />

        <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
          {mode === 'register' && (
            <>
              <label className="field">
                <span className="field-label">Full Name</span>
                <input
                  className="input"
                  type="text"
                  required
                  autoComplete="name"
                  placeholder="Salma El Amrani"
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                />
              </label>

              <div className="field">
                <span className="field-label">Role</span>
                <div className="segmented" role="radiogroup" aria-label="Account role" style={{ width: '100%' }}>
                  {(
                    [
                      { id: 'STUDENT', label: 'Student' },
                      { id: 'TEACHER', label: 'Prof' },
                      { id: 'ADMIN', label: 'Admin' },
                    ] as const
                  ).map((item) => {
                    const active = role === item.id;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        role="radio"
                        aria-checked={active}
                        className="segmented-btn"
                        style={{ flex: 1 }}
                        onClick={() => setRole(item.id)}
                      >
                        {active && (
                          <motion.span
                            layoutId="register-role-pill"
                            className="segmented-pill"
                            transition={APPLE_SPRING}
                          />
                        )}
                        <span style={{ position: 'relative', zIndex: 1 }}>{item.label}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </>
          )}

          <label className="field">
            <span className="field-label">Email</span>
            <input
              className="input"
              type="email"
              required
              autoComplete="email"
              placeholder="name@univ-atlas.edu"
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
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              placeholder="Minimum 8 characters"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </label>

          <button
            type="submit"
            className="btn btn-primary pressable"
            disabled={submitting}
            style={{ width: '100%', minHeight: 40, marginTop: 4 }}
          >
            {submitting
              ? mode === 'login'
                ? 'Signing in…'
                : 'Creating account…'
              : mode === 'login'
                ? 'Sign In'
                : 'Create Account'}
          </button>
        </form>

        {mode === 'login' && (
          <div style={{ borderTop: '1px solid var(--separator)', paddingTop: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
            <span className="t-caption" style={{ fontWeight: 600 }}>Quick Sign In</span>
            <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
              {DEMO_ACCOUNTS.map((acc) => (
                <button
                  key={acc.role}
                  type="button"
                  className="btn btn-secondary pressable"
                  style={{ flex: 1, minHeight: 32, fontSize: '0.8rem', padding: '4px 10px' }}
                  disabled={submitting}
                  onClick={() => quickLogin(acc)}
                  title={`${acc.name} (${acc.email})`}
                >
                  {acc.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </motion.section>
    </main>
  );
}
