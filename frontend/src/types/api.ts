export type ThemePreference = 'LIGHT' | 'DARK' | 'SYSTEM';
export type AuthProvider = 'LOCAL' | 'GOOGLE';
export type TeamRole = 'OWNER' | 'PO' | 'SM' | 'DEV';
export type Methodology = 'SCRUM' | 'KANBAN' | 'SIMPLE';
export type ApprovalMode = 'PO_SM' | 'PEER_REVIEW';
export type ItemType = 'STORY' | 'BUG' | 'TASK';
export type ItemStatus = 'BACKLOG' | 'TODO' | 'IN_PROGRESS' | 'IN_REVIEW' | 'DONE';
export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type InvitationType = 'CODE' | 'EMAIL';
export type InvitationStatus = 'ACTIVE' | 'ACCEPTED' | 'EXPIRED' | 'REVOKED';
export type SprintStatus = 'PLANNED' | 'ACTIVE' | 'CLOSED';
export type CarryOverTarget = 'BACKLOG' | 'SPRINT';
export type RetroCategory = 'WENT_WELL' | 'TO_IMPROVE' | 'ACTION_ITEM';
export type CalendarEventType = 'DAILY' | 'PLANNING' | 'REVIEW' | 'RETRO' | 'CUSTOM';
export type RecurrenceRule = 'NONE' | 'DAILY' | 'WEEKDAYS' | 'WEEKLY';
export type NotificationType =
  | 'ASSIGNED'
  | 'REVIEW_REQUESTED'
  | 'CHANGES_REQUESTED'
  | 'INVITATION'
  | 'MENTIONED'
  | 'DIRECT_MESSAGE'
  | 'DEPENDENCY_UNBLOCKED';
export type CommitLinkStatus = 'LINKED' | 'SUGGESTED' | 'IGNORED';
export type ChatChannelType = 'TEAM' | 'PROJECT' | 'CHANNEL' | 'DM';

export interface ChatChannel {
  id: string;
  teamId: string;
  name: string;
  description: string | null;
  isPrivate: boolean;
  createdById: string;
  memberIds: string[];
  createdAt: string;
}

export interface CreateChatChannelRequest {
  name: string;
  description?: string;
  isPrivate: boolean;
  memberIds?: string[];
}

export interface ChatMessage {
  id: string;
  teamId: string;
  channelType: ChatChannelType;
  projectId: string | null;
  channelId: string | null;
  senderId: string;
  senderName: string;
  senderAvatarUrl: string | null;
  recipientId: string | null;
  recipientName: string | null;
  content: string;
  createdAt: string;
  updatedAt: string | null;
}

export interface SendChatMessageRequest {
  channelType: ChatChannelType;
  recipientId?: string;
  projectId?: string;
  channelId?: string;
  content: string;
}

export interface ChatUnreadSummary {
  totalUnread: number;
  byScope: Record<string, number>;
}

export interface ChatTypingEvent {
  userId: string;
  userName: string;
  channelType: ChatChannelType;
  projectId?: string;
  channelId?: string;
  recipientId?: string;
}

export interface ItemDependencySummary {
  id: string;
  itemKey: string;
  title: string;
  status: ItemStatus;
}

export interface ActivityLogEntry {
  id: string;
  projectId: string;
  itemId: string | null;
  itemKey: string | null;
  itemTitle: string | null;
  actorId: string | null;
  actorName: string;
  actorAvatarUrl: string | null;
  field: string;
  oldValue: string | null;
  newValue: string | null;
  createdAt: string;
}

export interface GitHubCommitLink {
  id: string;
  itemId: string;
  deliveryId: string;
  commitSha: string;
  commitMessage: string;
  branch: string;
  authorUsername: string | null;
  authorEmail: string | null;
  commitUrl: string;
  compareUrl: string | null;
  effectiveUrl: string;
  matchScore: number;
  status: CommitLinkStatus;
  filesChanged: number | null;
  additions: number | null;
  deletions: number | null;
  createdAt: string;
}

export interface Attachment {
  id: string;
  itemId: string;
  commentId: string | null;
  uploadedById: string;
  uploadedByName: string;
  originalFilename: string;
  mimeType: string;
  sizeBytes: number;
  downloadUrl: string;
  isImage: boolean;
  createdAt: string;
}

export interface GitHubDeliveryRow {
  link: GitHubCommitLink;
  itemKey: string;
  itemTitle: string;
}

export interface GitHubMatchCandidate {
  itemId: string;
  itemKey: string;
  title: string;
  status: string;
  score: number;
  keywordMatches: number;
}

export interface GitHubDryRunResult {
  commitMessage: string;
  decision: CommitLinkStatus;
  explicitKeyMatch: boolean;
  bestMatch: GitHubMatchCandidate | null;
  candidates: GitHubMatchCandidate[];
}

export interface ApiErrorPayload {
  code?: string;
  message?: string;
  actionHint?: string;
  details?: Record<string, unknown>;
}

export interface UserProfile {
  id: string;
  name: string;
  email: string;
  authProvider: AuthProvider;
  githubUsername: string | null;
  avatarUrl: string | null;
  themePreference: ThemePreference;
}

export interface UpdateProfileRequest {
  name?: string;
  githubUsername?: string;
  themePreference?: ThemePreference;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  name: string;
  email: string;
  password: string;
}

export interface TeamMember {
  userId: string;
  name: string;
  email: string;
  avatarUrl: string | null;
  githubUsername: string | null;
  role: TeamRole;
  joinedAt: string;
}

export interface Invitation {
  id: string;
  teamId: string;
  type: InvitationType;
  code: string | null;
  targetEmail: string | null;
  role: TeamRole;
  expiresAt: string | null;
  maxUses: number | null;
  usedCount: number | null;
  status: InvitationStatus;
}

export interface ProjectSummary {
  id: string;
  teamId: string;
  name: string;
  projectKey: string;
  methodology: Methodology;
  approvalMode: ApprovalMode;
  wipInProgressLimit: number | null;
  wipReviewLimit: number | null;
  simpleUseInReview: boolean | null;
  logoUrl: string | null;
  bannerUrl: string | null;
  createdAt: string;
}

export interface Team {
  id: string;
  name: string;
  slug: string;
  myRole: TeamRole;
  createdAt: string;
  projects: ProjectSummary[];
  members: TeamMember[];
  activeInvitations: Invitation[];
}

export interface CreateTeamRequest {
  name: string;
}

export interface AcceptInvitationRequest {
  code?: string;
  invitationId?: string;
}

export interface Project {
  id: string;
  teamId: string;
  name: string;
  projectKey: string;
  methodology: Methodology;
  wipInProgressLimit: number | null;
  wipReviewLimit: number | null;
  autoMoveToReviewOnPush: boolean | null;
  simpleUseInReview: boolean | null;
  approvalMode: ApprovalMode;
  githubRepoUrl: string | null;
  githubWebhookConfigured: boolean;
  chatWebhookUrl: string | null;
  logoUrl: string | null;
  bannerUrl: string | null;
  myRole: TeamRole;
  invitationCode: string | null;
  createdAt: string;
}

export interface CreateProjectRequest {
  name: string;
  projectKey?: string;
  methodology: Methodology;
  useBasicTemplate: boolean;
}

export interface ChecklistItem {
  id: string;
  itemId: string;
  text: string;
  isCompleted: boolean;
  position: number;
}

export interface TaskComment {
  id: string;
  itemId: string;
  authorId: string;
  authorName: string;
  authorAvatarUrl: string | null;
  content: string;
  createdAt: string;
  updatedAt: string | null;
}

export interface BacklogItem {
  id: string;
  projectId: string;
  sprintId: string | null;
  itemKey: string;
  title: string;
  description: string | null;
  type: ItemType;
  status: ItemStatus;
  storyPoints: number | null;
  keywords: string[];
  priority: Priority;
  assigneeId: string | null;
  assigneeName: string | null;
  position: number | null;
  isBlocked: boolean;
  blockReason: string | null;
  addedAfterSprintStart: boolean | null;
  scheduledStart: string | null;
  scheduledEnd: string | null;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
  statusChangedAt: string | null;
  version: number;
  checklistTotal: number;
  checklistCompleted: number;
  checklist: ChecklistItem[];
  comments: TaskComment[];
  latestCommitUrl: string | null;
  hasSuggestedCommits: boolean;
  latestSuggestedCommitLinkId: string | null;
  commitLinks: GitHubCommitLink[];
  coverAttachmentId: string | null;
  coverUrl: string | null;
  attachmentCount: number;
  attachments: Attachment[];
  blockedBy: ItemDependencySummary[];
  blocks: ItemDependencySummary[];
  openBlockerCount: number;
}

export interface CreateItemRequest {
  title: string;
  description?: string;
  type?: ItemType;
  status?: ItemStatus;
  priority?: Priority;
  storyPoints?: number | null;
  clearStoryPoints?: boolean;
  keywords?: string[];
  assigneeId?: string | null;
  sprintId?: string | null;
  position?: number;
  scheduledStart?: string | null;
  scheduledEnd?: string | null;
}

export interface UpdateItemRequest {
  title?: string;
  description?: string | null;
  type?: ItemType;
  priority?: Priority;
  storyPoints?: number | null;
  clearStoryPoints?: boolean;
  keywords?: string[];
  assigneeId?: string | null;
  unassign?: boolean;
  isBlocked?: boolean;
  blockReason?: string | null;
  scheduledStart?: string | null;
  scheduledEnd?: string | null;
  sprintId?: string | null;
  unassignSprint?: boolean;
  position?: number;
  version?: number;
}

export interface TransitionItemRequest {
  targetStatus: ItemStatus;
  version?: number;
}

export interface CreateChecklistItemRequest {
  text: string;
}

export interface UpdateChecklistItemRequest {
  text?: string;
  isCompleted?: boolean;
  position?: number;
}

export interface CreateCommentRequest {
  content: string;
}

export interface ItemFilterParams {
  status?: ItemStatus;
  assigneeId?: string;
  blocked?: boolean;
  q?: string;
  sprintId?: string;
  page?: number;
  size?: number;
}

export interface CreateInvitationRequest {
  type: InvitationType;
  role: TeamRole;
  targetEmail?: string;
  expiresAt?: string;
  maxUses?: number;
}

export interface UpdateMemberRoleRequest {
  role: TeamRole;
}

export interface UpdateProjectSettingsRequest {
  methodology?: Methodology;
  wipInProgressLimit?: number;
  wipReviewLimit?: number;
  autoMoveToReviewOnPush?: boolean;
  simpleUseInReview?: boolean;
  approvalMode?: ApprovalMode;
  githubRepoUrl?: string;
  githubWebhookSecret?: string;
  chatWebhookUrl?: string;
}

export interface ImportItemsResponse {
  importedCount: number;
  items: BacklogItem[];
}

export interface Sprint {
  id: string;
  projectId: string;
  name: string;
  goal: string | null;
  startDate: string;
  endDate: string;
  status: SprintStatus;
  initialCommittedPoints: number | null;
  startedAt: string | null;
  closedAt: string | null;
}

export interface CreateSprintRequest {
  name: string;
  goal?: string;
  startDate: string;
  endDate: string;
}

export interface UpdateSprintRequest {
  name?: string;
  goal?: string;
  startDate?: string;
  endDate?: string;
}

export interface CloseSprintRequest {
  carryOverTarget: CarryOverTarget;
  nextSprintId?: string;
}

export interface RetroNote {
  id: string;
  sprintId: string;
  category: RetroCategory;
  content: string;
  ownerId: string;
  ownerName: string;
  convertedItemId: string | null;
  convertedItemKey: string | null;
  createdAt: string;
}

export interface CreateRetroNoteRequest {
  category: RetroCategory;
  content: string;
}

export interface CalendarEntry {
  kind: 'EVENT' | 'TASK';
  sourceId: string;
  projectId: string;
  sprintId: string | null;
  title: string;
  itemKey: string | null;
  eventType: CalendarEventType | null;
  itemType: ItemType | null;
  itemStatus: ItemStatus | null;
  assigneeId: string | null;
  isBlocked: boolean | null;
  blockReason: string | null;
  allDay: boolean;
  startAt: string;
  endAt: string;
  recurrenceRule: RecurrenceRule | null;
  recurrenceUntil?: string | null;
  color: string | null;
  latestCommitUrl: string | null;
  hasSuggestedCommits: boolean;
}

export interface CalendarResponse {
  from: string;
  to: string;
  items: CalendarEntry[];
}

export interface CalendarEvent {
  id: string;
  projectId: string;
  sprintId: string | null;
  title: string;
  type: CalendarEventType;
  startAt: string;
  endAt: string;
  recurrenceRule: RecurrenceRule;
  recurrenceUntil: string | null;
  color: string | null;
  createdBy: string;
}

export interface CreateCalendarEventRequest {
  title: string;
  type: CalendarEventType;
  startAt: string;
  endAt: string;
  recurrenceRule?: RecurrenceRule;
  recurrenceUntil?: string | null;
  color?: string;
  sprintId?: string | null;
}

export interface UpdateCalendarEventRequest {
  title?: string;
  type?: CalendarEventType;
  startAt?: string;
  endAt?: string;
  recurrenceRule?: RecurrenceRule;
  recurrenceUntil?: string | null;
  color?: string;
}

export interface BurndownPoint {
  day: number;
  date: string;
  value: number;
}

export interface SprintMetrics {
  sprintId: string;
  initialCommittedPoints: number;
  velocity: number;
  averageVelocity: number;
  scopeCreepPercent: number;
  burndownIdeal: BurndownPoint[];
  burndownReal: BurndownPoint[];
}

export interface WeeklyThroughput {
  week: string;
  completedCount: number;
}

export interface FlowMetrics {
  projectId: string;
  leadTimeHours: number;
  cycleTimeHours: number;
  completedCount: number;
  throughputByWeek: WeeklyThroughput[];
}

export interface NotificationItem {
  id: string;
  projectId: string | null;
  type: NotificationType;
  message: string;
  targetUrl: string | null;
  isRead: boolean;
  createdAt: string;
}

export interface StandupItemSummary {
  id: string;
  itemKey: string;
  title: string;
  status: string;
  assigneeName: string | null;
  blockReason: string | null;
}

export interface DailyStandupResponse {
  projectId: string;
  projectName: string;
  scope: 'me' | 'team';
  authorName: string;
  generatedAt: string;
  yesterday: StandupItemSummary[];
  today: StandupItemSummary[];
  blockers: StandupItemSummary[];
  markdown: string;
}

export interface MyWorkItemSummary {
  id: string;
  projectId: string;
  projectName: string;
  projectKey: string;
  teamId: string;
  teamName: string;
  itemKey: string;
  title: string;
  type: ItemType;
  status: ItemStatus;
  priority: Priority;
  storyPoints: number | null;
  isBlocked: boolean;
  blockReason: string | null;
  scheduledEnd: string | null;
  statusChangedAt: string | null;
  assigneeName: string | null;
  blockingCount: number;
}

export interface MyWorkResponse {
  overdueAndDueToday: MyWorkItemSummary[];
  inProgress: MyWorkItemSummary[];
  awaitingMyReview: MyWorkItemSummary[];
  blockingOthers: MyWorkItemSummary[];
  assignedUpNext: MyWorkItemSummary[];
  unreadNotificationsCount: number;
}

export interface HealthSignal {
  severity: 'CRITICAL' | 'WARN' | 'INFO';
  code: string;
  title: string;
  detail: string;
  count: number;
}

export interface AgingItemSummary {
  itemId: string;
  itemKey: string;
  title: string;
  status: ItemStatus;
  assigneeName: string | null;
  ageDays: number;
}

export interface ProjectHealth {
  projectId: string;
  status: 'HEALTHY' | 'AT_RISK' | 'CRITICAL';
  score: number;
  agingWipCount: number;
  blockedCount: number;
  scopeCreepPoints: number;
  activeSprintName: string | null;
  signals: HealthSignal[];
  agingItems: AgingItemSummary[];
}

export interface CalendarFeedToken {
  token: string;
  feedPath: string;
}
