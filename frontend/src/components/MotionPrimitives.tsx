import { useEffect, type ReactNode } from 'react';
import { AnimatePresence, motion, useReducedMotion, type PanInfo } from 'motion/react';
import type { SubmissionStatus } from '../types';
import { AlertCircleIcon, CheckCircleIcon, ClockIcon, CloseIcon } from './Icons';

// Apple critically damped spring (no overshoot)
export const APPLE_SPRING = {
  type: 'spring' as const,
  bounce: 0,
  duration: 0.35,
};

// Momentum-driven sheet spring
export const SHEET_SPRING = {
  type: 'spring' as const,
  bounce: 0.12,
  duration: 0.35,
};

interface SheetProps {
  open: boolean;
  onClose: () => void;
  title: string;
  children: ReactNode;
}

/**
 * Interruptible, swipe-to-dismiss modal sheet using Apple's momentum projection rule.
 */
export function Sheet({ open, onClose, title, children }: SheetProps) {
  const reducedMotion = useReducedMotion();

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, onClose]);

  const handleDragEnd = (_: MouseEvent | TouchEvent | PointerEvent, info: PanInfo) => {
    // Exponential momentum projection from Designing Fluid Interfaces
    const deceleration = 0.998;
    const projectedOffset = info.offset.y + (info.velocity.y / 1000) * (deceleration / (1 - deceleration)) * 0.12;
    if (projectedOffset > 120 || info.velocity.y > 500) {
      onClose();
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          className="sheet-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.2 }}
          onClick={(e) => {
            if (e.target === e.currentTarget) onClose();
          }}
          role="dialog"
          aria-modal="true"
          aria-label={title}
        >
          <motion.div
            className="sheet-panel"
            initial={reducedMotion ? { opacity: 0 } : { opacity: 0, y: 28, scale: 0.97 }}
            animate={reducedMotion ? { opacity: 1 } : { opacity: 1, y: 0, scale: 1 }}
            exit={reducedMotion ? { opacity: 0 } : { opacity: 0, y: 24, scale: 0.98 }}
            transition={reducedMotion ? { duration: 0.18 } : SHEET_SPRING}
            drag={reducedMotion ? false : 'y'}
            dragConstraints={{ top: 0, bottom: 300 }}
            dragElastic={{ top: 0.08, bottom: 0.4 }}
            onDragEnd={handleDragEnd}
          >
            <div className="sheet-grabber" aria-hidden="true" />
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
              <h2 className="t-title">{title}</h2>
              <button
                type="button"
                className="btn btn-ghost btn-icon pressable"
                onClick={onClose}
                aria-label="Close dialog"
              >
                <CloseIcon />
              </button>
            </div>
            {children}
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}

export function StatusBadge({ status }: { status: SubmissionStatus }) {
  switch (status) {
    case 'GRADED':
      return (
        <span className="badge badge-success">
          <CheckCircleIcon width={14} height={14} />
          Graded
        </span>
      );
    case 'RUNNING':
      return (
        <span className="badge badge-accent">
          <ClockIcon width={14} height={14} />
          Running
        </span>
      );
    case 'QUEUED':
      return (
        <span className="badge badge-neutral">
          <ClockIcon width={14} height={14} />
          Queued
        </span>
      );
    case 'TIMEOUT':
      return (
        <span className="badge badge-warning">
          <AlertCircleIcon width={14} height={14} />
          Timeout
        </span>
      );
    case 'ERROR':
      return (
        <span className="badge badge-error">
          <AlertCircleIcon width={14} height={14} />
          Error
        </span>
      );
  }
}
