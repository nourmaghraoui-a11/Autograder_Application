import type {
  AssignmentResponse,
  AssignmentResultResponse,
  AuthResponse,
  CourseResponse,
  EnrollmentResponse,
  LogLineEvent,
  PlagiarismMatchResponse,
  ProblemDetail,
  Role,
  SubmissionAcceptedResponse,
  SubmissionResponse,
  SubmissionStatus,
  UserResponse,
} from './types';

export class ApiError extends Error {
  readonly status: number;
  readonly title: string;
  readonly traceId?: string;
  readonly fieldErrors?: Record<string, string>;

  constructor(status: number, problem: ProblemDetail, fallbackMessage: string) {
    super(problem.detail || fallbackMessage);
    this.name = 'ApiError';
    this.status = status;
    this.title = problem.title || 'Request failed';
    this.traceId = problem.traceId;
    this.fieldErrors = problem.errors;
  }
}

async function parseError(response: Response): Promise<ApiError> {
  try {
    const data = (await response.json()) as ProblemDetail;
    return new ApiError(response.status, data, response.statusText || 'Unexpected error');
  } catch {
    return new ApiError(response.status, {}, response.statusText || 'Unexpected error');
  }
}

async function requestJson<T>(
  url: string,
  options: RequestInit = {},
  token?: string | null,
): Promise<T> {
  const headers = new Headers(options.headers);
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }
  if (options.body && !(options.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  const response = await fetch(url, { ...options, headers });
  if (!response.ok) {
    throw await parseError(response);
  }
  return (await response.json()) as T;
}

export const api = {
  register(email: string, password: string, fullName?: string, role?: Role): Promise<AuthResponse> {
    return requestJson('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName, role }),
    });
  },

  login(email: string, password: string): Promise<AuthResponse> {
    return requestJson('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
  },

  createUser(
    token: string,
    payload: { email: string; password: string; role: Role; fullName?: string },
  ): Promise<UserResponse> {
    return requestJson(
      '/api/admin/users',
      { method: 'POST', body: JSON.stringify(payload) },
      token,
    );
  },

  listCourses(token: string): Promise<CourseResponse[]> {
    return requestJson('/api/courses', {}, token);
  },

  getCourse(token: string, courseId: number): Promise<CourseResponse> {
    return requestJson(`/api/courses/${courseId}`, {}, token);
  },

  createCourse(token: string, name: string): Promise<CourseResponse> {
    return requestJson('/api/courses', { method: 'POST', body: JSON.stringify({ name }) }, token);
  },

  joinCourse(token: string, joinCode: string): Promise<EnrollmentResponse> {
    return requestJson(
      '/api/courses/join',
      { method: 'POST', body: JSON.stringify({ joinCode }) },
      token,
    );
  },

  listAssignments(token: string, courseId: number): Promise<AssignmentResponse[]> {
    return requestJson(`/api/courses/${courseId}/assignments`, {}, token);
  },

  createAssignment(
    token: string,
    courseId: number,
    metadata: {
      title: string;
      description?: string;
      deadline?: string | null;
      maxSubmissions?: number;
      latePenaltyPerDay?: number;
    },
    configYaml: string,
    testsArchive: File,
  ): Promise<AssignmentResponse> {
    const form = new FormData();
    form.append(
      'metadata',
      new Blob([JSON.stringify(metadata)], { type: 'application/json' }),
    );
    form.append(
      'configYaml',
      new Blob([configYaml], { type: 'text/plain' }),
      'config.yml',
    );
    form.append('testsArchive', testsArchive);
    return requestJson(`/api/courses/${courseId}/assignments`, { method: 'POST', body: form }, token);
  },

  submitArchive(
    token: string,
    assignmentId: number,
    archive: File,
  ): Promise<SubmissionAcceptedResponse> {
    const form = new FormData();
    form.append('archive', archive);
    return requestJson(
      `/api/assignments/${assignmentId}/submissions`,
      { method: 'POST', body: form },
      token,
    );
  },

  getSubmission(token: string, submissionId: number): Promise<SubmissionResponse> {
    return requestJson(`/api/submissions/${submissionId}`, {}, token);
  },

  getAssignmentResults(token: string, assignmentId: number): Promise<AssignmentResultResponse[]> {
    return requestJson(`/api/assignments/${assignmentId}/results`, {}, token);
  },

  async downloadResultsCsv(token: string, assignmentId: number): Promise<void> {
    const response = await fetch(`/api/assignments/${assignmentId}/results/export.csv`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!response.ok) {
      throw await parseError(response);
    }
    const blob = await response.blob();
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `assignment-${assignmentId}-results.csv`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  },

  overrideGrade(
    token: string,
    submissionId: number,
    newScore: number,
    reason: string,
  ): Promise<SubmissionResponse> {
    return requestJson(
      `/api/submissions/${submissionId}/override-grade`,
      { method: 'POST', body: JSON.stringify({ newScore, reason }) },
      token,
    );
  },

  getPlagiarism(token: string, assignmentId: number): Promise<PlagiarismMatchResponse[]> {
    return requestJson(`/api/assignments/${assignmentId}/plagiarism`, {}, token);
  },
};

export interface StreamCallbacks {
  onLog: (line: LogLineEvent) => void;
  onStatus: (status: SubmissionStatus) => void;
  onError: (err: Error) => void;
}

/**
 * Authenticated SSE client using fetch + ReadableStream with Last-Event-ID support.
 */
export function streamSubmissionLogs(
  token: string,
  submissionId: number,
  lastEventId: number,
  callbacks: StreamCallbacks,
): () => void {
  const controller = new AbortController();

  (async () => {
    try {
      const headers: Record<string, string> = {
        Authorization: `Bearer ${token}`,
        Accept: 'text/event-stream',
      };
      if (lastEventId > 0) {
        headers['Last-Event-ID'] = String(lastEventId);
      }

      const response = await fetch(`/api/submissions/${submissionId}/logs/stream`, {
        headers,
        signal: controller.signal,
      });

      if (!response.ok || !response.body) {
        throw await parseError(response);
      }

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });

        const frames = buffer.split(/\r?\n\r?\n/);
        buffer = frames.pop() ?? '';

        for (const frame of frames) {
          if (!frame.trim()) continue;
          let eventName = 'message';
          const dataLines: string[] = [];

          for (const line of frame.split(/\r?\n/)) {
            if (line.startsWith('event:')) {
              eventName = line.slice(6).trim();
            } else if (line.startsWith('data:')) {
              dataLines.push(line.slice(5).trim());
            }
          }

          if (dataLines.length === 0) continue;
          const rawData = dataLines.join('\n');
          if (eventName === 'log') {
            callbacks.onLog(JSON.parse(rawData) as LogLineEvent);
          } else if (eventName === 'status') {
            const payload = JSON.parse(rawData) as { status: SubmissionStatus };
            callbacks.onStatus(payload.status);
          }
        }
      }
    } catch (err) {
      if (controller.signal.aborted) return;
      callbacks.onError(err instanceof Error ? err : new Error('SSE stream failed'));
    }
  })();

  return () => controller.abort();
}
