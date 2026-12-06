import { useEffect, useState } from 'react';
import { ApiError, api } from './api';
import { AssignmentWorkspace } from './components/AssignmentWorkspace';
import { AuthView } from './components/AuthView';
import { ErrorBanner } from './components/ErrorBanner';
import {
  BookIcon,
  ChevronLeftIcon,
  CopyIcon,
  LogoutIcon,
  MenuIcon,
  PlusIcon,
  TerminalIcon,
  UsersIcon,
} from './components/Icons';
import {
  CreateCourseSheet,
  JoinCourseSheet,
  ProvisionUserSheet,
  PublishAssignmentSheet,
} from './components/Modals';
import type { AssignmentResponse, AuthResponse, CourseResponse } from './types';

const SESSION_KEY = 'autograder_session_v1';

export function App() {
  const [session, setSession] = useState<AuthResponse | null>(() => {
    try {
      const raw = localStorage.getItem(SESSION_KEY);
      return raw ? (JSON.parse(raw) as AuthResponse) : null;
    } catch {
      return null;
    }
  });

  const [courses, setCourses] = useState<CourseResponse[]>([]);
  const [selectedCourseId, setSelectedCourseId] = useState<number | null>(null);
  const [assignments, setAssignments] = useState<AssignmentResponse[]>([]);
  const [selectedAssignment, setSelectedAssignment] = useState<AssignmentResponse | null>(null);

  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [showCreateCourse, setShowCreateCourse] = useState(false);
  const [showJoinCourse, setShowJoinCourse] = useState(false);
  const [showPublishAssignment, setShowPublishAssignment] = useState(false);
  const [showProvisionUser, setShowProvisionUser] = useState(false);
  const [copiedCode, setCopiedCode] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const handleAuthenticated = (auth: AuthResponse) => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(auth));
    setSession(auth);
  };

  const handleLogout = () => {
    localStorage.removeItem(SESSION_KEY);
    setSession(null);
    setCourses([]);
    setSelectedCourseId(null);
    setAssignments([]);
    setSelectedAssignment(null);
  };

  const loadCourses = async (token: string, preferCourseId?: number) => {
    try {
      const list = await api.listCourses(token);
      setCourses(list);
      if (preferCourseId != null) {
        setSelectedCourseId(preferCourseId);
      } else if (list.length > 0 && !list.some((c) => c.id === selectedCourseId)) {
        setSelectedCourseId(list[0].id);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        handleLogout();
        return;
      }
      setError(err);
    }
  };

  useEffect(() => {
    if (!session) return;
    loadCourses(session.accessToken);
  }, [session?.accessToken]);

  useEffect(() => {
    if (!session || selectedCourseId == null) {
      setAssignments([]);
      return;
    }
    setSelectedAssignment(null);
    setError(null);
    api
      .listAssignments(session.accessToken, selectedCourseId)
      .then(setAssignments)
      .catch((err) => {
        if (err instanceof ApiError && err.status === 401) {
          handleLogout();
          return;
        }
        setError(err);
      });
  }, [session?.accessToken, selectedCourseId]);

  if (!session) {
    return <AuthView onAuthenticated={handleAuthenticated} />;
  }

  const { user, accessToken } = session;
  const activeCourse = courses.find((c) => c.id === selectedCourseId) ?? null;
  const canManageCourses = user.role === 'TEACHER' || user.role === 'ADMIN';

  const copyJoinCode = async (code: string) => {
    await navigator.clipboard.writeText(code);
    setCopiedCode(true);
    setTimeout(() => setCopiedCode(false), 1800);
  };

  return (
    <div className="app-shell">
      {/* Translucent Sidebar */}
      <aside className={`sidebar${sidebarOpen ? ' open' : ''}`} aria-label="Courses navigation">
        <div className="sidebar-brand">
          <div className="brand-mark">
            <div className="brand-icon">
              <TerminalIcon width={16} height={16} />
            </div>
            <span>Autograder</span>
          </div>
          <span className="badge badge-accent">{user.role}</span>
        </div>

        <div>
          <div className="sidebar-section-label">Courses</div>
          <nav className="course-list">
            {courses.length === 0 ? (
              <div className="t-caption" style={{ padding: '6px 10px' }}>
                No courses yet.
              </div>
            ) : (
              courses.map((course) => (
                <button
                  key={course.id}
                  type="button"
                  className="course-item pressable"
                  aria-current={course.id === selectedCourseId ? 'page' : undefined}
                  onClick={() => {
                    setSelectedCourseId(course.id);
                    setSelectedAssignment(null);
                    setSidebarOpen(false);
                  }}
                >
                  <span style={{ display: 'flex', alignItems: 'center', gap: 8, minWidth: 0 }}>
                    <BookIcon width={16} height={16} style={{ flexShrink: 0 }} />
                    <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {course.name}
                    </span>
                  </span>
                </button>
              ))
            )}
          </nav>
        </div>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 6, padding: '0 4px' }}>
          {canManageCourses && (
            <button
              type="button"
              className="btn btn-secondary pressable"
              style={{ justifyContent: 'flex-start' }}
              onClick={() => setShowCreateCourse(true)}
            >
              <PlusIcon width={16} height={16} />
              New Course
            </button>
          )}
          {user.role === 'STUDENT' && (
            <button
              type="button"
              className="btn btn-secondary pressable"
              style={{ justifyContent: 'flex-start' }}
              onClick={() => setShowJoinCourse(true)}
            >
              <PlusIcon width={16} height={16} />
              Join Course
            </button>
          )}
          {user.role === 'ADMIN' && (
            <button
              type="button"
              className="btn btn-secondary pressable"
              style={{ justifyContent: 'flex-start' }}
              onClick={() => setShowProvisionUser(true)}
            >
              <UsersIcon width={16} height={16} />
              Provision User
            </button>
          )}
        </div>

        <div className="sidebar-footer">
          <div className="user-chip">
            <div className="avatar-circle" aria-hidden="true">
              {(user.fullName || user.email)
                .split(/\s+/)
                .map((p) => p[0])
                .join('')
                .slice(0, 2)
                .toUpperCase()}
            </div>
            <div style={{ minWidth: 0 }}>
              <div
                style={{
                  fontSize: '0.85rem',
                  fontWeight: 600,
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                  whiteSpace: 'nowrap',
                }}
              >
                {user.fullName || user.email}
              </div>
              <div
                className="t-caption"
                style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}
              >
                {user.fullName ? user.email : user.role}
              </div>
            </div>
          </div>
          <button
            type="button"
            className="btn btn-ghost pressable"
            style={{ justifyContent: 'flex-start' }}
            onClick={handleLogout}
          >
            <LogoutIcon width={16} height={16} />
            Sign Out
          </button>
        </div>
      </aside>

      {/* Main Content */}
      <div className="main-pane">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="btn btn-ghost btn-icon mobile-menu-btn pressable"
              onClick={() => setSidebarOpen((v) => !v)}
              aria-label="Toggle courses sidebar"
            >
              <MenuIcon />
            </button>
            <div className="t-headline" style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
              {selectedAssignment
                ? `${activeCourse?.name ?? 'Course'} / ${selectedAssignment.title}`
                : activeCourse?.name ?? 'Select a Course'}
            </div>
          </div>

          <div className="topbar-actions">
            {activeCourse?.joinCode && (
              <button
                type="button"
                className="btn btn-secondary pressable mono"
                onClick={() => copyJoinCode(activeCourse.joinCode!)}
                title="Copy course join code"
              >
                <CopyIcon width={15} height={15} />
                {copiedCode ? 'Copied' : activeCourse.joinCode}
              </button>
            )}
            {activeCourse && canManageCourses && !selectedAssignment && (
              <button
                type="button"
                className="btn btn-primary pressable"
                onClick={() => setShowPublishAssignment(true)}
              >
                <PlusIcon width={16} height={16} />
                Publish Assignment
              </button>
            )}
          </div>
        </header>

        <main className="content-container">
          <ErrorBanner error={error} />

          {!activeCourse ? (
            <>
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
                <div>
                  <h1 className="t-display">Courses</h1>
                  <p className="t-caption" style={{ margin: '4px 0 0' }}>
                    {courses.length === 0
                      ? user.role === 'STUDENT'
                        ? 'Join a course using your instructor’s 8-character code.'
                        : 'Create a course to publish assignments and grade submissions.'
                      : 'Select a course to view assignments, submissions, and grades.'}
                  </p>
                </div>
                {user.role === 'STUDENT' ? (
                  <button type="button" className="btn btn-primary pressable" onClick={() => setShowJoinCourse(true)}>
                    <PlusIcon width={16} height={16} />
                    Join Course
                  </button>
                ) : (
                  <button type="button" className="btn btn-primary pressable" onClick={() => setShowCreateCourse(true)}>
                    <PlusIcon width={16} height={16} />
                    New Course
                  </button>
                )}
              </div>

              {courses.length === 0 ? (
                <section className="card" style={{ textAlign: 'center', padding: '40px 24px' }}>
                  <p className="t-body" style={{ margin: '0 auto', color: 'var(--text-secondary)' }}>
                    No courses available yet.
                  </p>
                </section>
              ) : (
                <div className="assignment-grid">
                  {courses.map((course) => (
                    <button
                      key={course.id}
                      type="button"
                      className="assignment-card pressable"
                      onClick={() => {
                        setSelectedCourseId(course.id);
                        setSelectedAssignment(null);
                      }}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
                        <h2 className="t-headline">{course.name}</h2>
                        {course.joinCode && (
                          <span className="badge badge-accent mono">{course.joinCode}</span>
                        )}
                      </div>
                      <p className="t-caption" style={{ margin: 0 }}>
                        Instructor: {course.teacherName ? `${course.teacherName} (${course.teacherEmail})` : course.teacherEmail}
                      </p>
                    </button>
                  ))}
                </div>
              )}
            </>
          ) : selectedAssignment ? (
            <AssignmentWorkspace
              token={accessToken}
              userRole={user.role}
              userId={user.id}
              assignment={selectedAssignment}
              onBack={() => setSelectedAssignment(null)}
            />
          ) : (
            <>
              <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
                <button
                  type="button"
                  className="btn btn-ghost pressable"
                  onClick={() => {
                    setSelectedCourseId(null);
                    setSelectedAssignment(null);
                  }}
                  style={{ alignSelf: 'flex-start', paddingLeft: 4 }}
                >
                  <ChevronLeftIcon />
                  All Courses
                </button>
                <h1 className="t-display" style={{ overflowWrap: 'anywhere' }}>{activeCourse.name}</h1>
                <p className="t-caption" style={{ margin: 0 }}>
                  Instructor: {activeCourse.teacherName ? `${activeCourse.teacherName} (${activeCourse.teacherEmail})` : activeCourse.teacherEmail}
                </p>
              </div>

              {assignments.length === 0 ? (
                <section className="card">
                  <p className="t-caption" style={{ margin: 0 }}>
                    No assignments published in this course yet.
                  </p>
                </section>
              ) : (
                <div className="assignment-grid">
                  {assignments.map((item) => (
                    <button
                      key={item.id}
                      type="button"
                      className="assignment-card pressable"
                      onClick={() => setSelectedAssignment(item)}
                    >
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
                        <h2 className="t-headline">{item.title}</h2>
                        <span className="badge badge-accent tabular-nums">{item.maxScore} pts</span>
                      </div>
                      {item.description && (
                        <p className="t-caption" style={{ margin: 0 }}>
                          {item.description}
                        </p>
                      )}
                      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginTop: 'auto', paddingTop: 4 }}>
                        <span className="badge badge-neutral tabular-nums">
                          {item.maxSubmissions} attempts
                        </span>
                        {item.deadline && (
                          <span className="badge badge-neutral tabular-nums">
                            Due {new Date(item.deadline).toLocaleDateString()}
                          </span>
                        )}
                      </div>
                    </button>
                  ))}
                </div>
              )}
            </>
          )}
        </main>
      </div>

      <CreateCourseSheet
        open={showCreateCourse}
        onClose={() => setShowCreateCourse(false)}
        token={accessToken}
        onCreated={(course) => {
          setCourses((prev) => [course, ...prev]);
          setSelectedCourseId(course.id);
        }}
      />

      <JoinCourseSheet
        open={showJoinCourse}
        onClose={() => setShowJoinCourse(false)}
        token={accessToken}
        onJoined={(courseId) => loadCourses(accessToken, courseId)}
      />

      {activeCourse && (
        <PublishAssignmentSheet
          open={showPublishAssignment}
          onClose={() => setShowPublishAssignment(false)}
          token={accessToken}
          courseId={activeCourse.id}
          onPublished={(assignment) => setAssignments((prev) => [assignment, ...prev])}
        />
      )}

      <ProvisionUserSheet
        open={showProvisionUser}
        onClose={() => setShowProvisionUser(false)}
        token={accessToken}
      />
    </div>
  );
}

export default App;
