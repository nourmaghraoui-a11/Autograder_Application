import { useState, type FormEvent } from 'react';
import { motion } from 'motion/react';
import { api } from '../api';
import type { AuthResponse } from '../types';
import { ErrorBanner } from './ErrorBanner';
import { TerminalIcon } from './Icons';
import { APPLE_SPRING } from './MotionPrimitives';

interface AuthViewProps {
  onAuthenticated: (auth: AuthResponse) => void;
}

export function AuthView({ onAuthenticated }: AuthViewProps) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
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
          : await api.register(email, password);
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
            {mode === 'login' ? 'Sign in to Studio' : 'Create Student Account'}
          </h1>
          <p className="t-caption">
            {mode === 'login'
              ? 'Submit code archives, stream sandbox runs, and review grades.'
              : 'Public registration creates a Student account. Teachers are provisioned by an Admin.'}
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
          <label className="field">
            <span className="field-label">Email</span>
            <input
              className="input"
              type="email"
              required
              autoComplete="email"
              placeholder="name@university.edu"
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
      </motion.section>
    </main>
  );
}
