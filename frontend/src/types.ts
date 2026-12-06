export type Role = 'STUDENT' | 'TEACHER' | 'ADMIN';

export type SubmissionStatus = 'QUEUED' | 'RUNNING' | 'GRADED' | 'ERROR' | 'TIMEOUT';

export interface UserResponse {
  id: number;
  email: string;
  fullName?: string | null;
  role: Role;
  createdAt: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserResponse;
}

export interface CourseResponse {
  id: number;
  name: string;
  joinCode: string | null;
  teacherId: number;
  teacherEmail: string;
  teacherName?: string | null;
  createdAt: string;
}

export interface EnrollmentResponse {
  enrollmentId: number;
  courseId: number;
  courseName: string;
  studentId: number;
  enrolledAt: string;
}

export interface AssignmentResponse {
  id: number;
  courseId: number;
  title: string;
  description: string | null;
  configYaml: string | null;
  deadline: string | null;
  maxSubmissions: number;
  latePenaltyPerDay: number;
  maxScore: number;
  createdAt: string;
}

export interface SubmissionAcceptedResponse {
  submissionId: number;
  assignmentId: number;
  attemptNumber: number;
  status: SubmissionStatus;
  submittedAt: string;
}

export interface TestResultResponse {
  testName: string;
  passed: boolean;
  pointsEarned: number;
  message: string | null;
}

export interface SubmissionResponse {
  id: number;
  assignmentId: number;
  studentId: number;
  studentEmail: string;
  studentName?: string | null;
  attemptNumber: number;
  status: SubmissionStatus;
  score: number | null;
  maxScore: number | null;
  submittedAt: string;
  finishedAt: string | null;
  overrideReason: string | null;
  testResults: TestResultResponse[];
}

export interface AssignmentResultResponse {
  submissionId: number;
  studentId: number;
  studentEmail: string;
  studentName?: string | null;
  attemptNumber: number;
  status: SubmissionStatus;
  score: number | null;
  maxScore: number | null;
  submittedAt: string;
  finishedAt: string | null;
  overrideReason: string | null;
}

export interface PlagiarismMatchResponse {
  submissionAId: number;
  studentAId: number;
  studentAEmail: string;
  studentAName?: string | null;
  submissionBId: number;
  studentBId: number;
  studentBEmail: string;
  studentBName?: string | null;
  similarityScore: number;
  computedAt: string;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  traceId?: string;
  errors?: Record<string, string>;
}

export interface LogLineEvent {
  lineNumber: number;
  content: string;
  timestamp: string;
}
