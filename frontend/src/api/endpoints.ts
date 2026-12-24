import { apiRequest, parseApiError } from './client';
import type {
  AcceptInvitationRequest,
  ActivityLogEntry,
  Attachment,
  BacklogItem,
  CalendarEvent,
  CalendarResponse,
  ChatChannel,
  ChatChannelType,
  ChatMessage,
  ChatUnreadSummary,
  ChecklistItem,
  CloseSprintRequest,
  CreateCalendarEventRequest,
  CreateChatChannelRequest,
  CreateChecklistItemRequest,
  CreateCommentRequest,
  CreateInvitationRequest,
  CreateItemRequest,
  CreateProjectRequest,
  CreateRetroNoteRequest,
  CreateSprintRequest,
  CreateTeamRequest,
  DailyStandupResponse,
  FlowMetrics,
  GitHubDeliveryRow,
  GitHubDryRunResult,
  ImportItemsResponse,
  Invitation,
  ItemFilterParams,
  LoginRequest,
  NotificationItem,
  MyWorkResponse,
  ProjectHealth,
  CalendarFeedToken,
  Project,
  RegisterRequest,
  RetroNote,
  SendChatMessageRequest,
  Sprint,
  SprintMetrics,
  TaskComment,
  Team,
  TeamMember,
  TransitionItemRequest,
  UpdateCalendarEventRequest,
  UpdateChecklistItemRequest,
  UpdateItemRequest,
  UpdateMemberRoleRequest,
  UpdateProfileRequest,
  UpdateProjectSettingsRequest,
  UpdateSprintRequest,
  UserProfile,
} from '../types/api';

export const authApi = {
  googleOAuthUrl: '/api/auth/oauth2/google',
  login(data: LoginRequest) {
    return apiRequest<UserProfile>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(data),
      skipAuthRedirect: true,
    });
  },
  register(data: RegisterRequest) {
    return apiRequest<UserProfile>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(data),
      skipAuthRedirect: true,
    });
  },
  logout() {
    return apiRequest<void>('/api/auth/logout', {
      method: 'POST',
      skipAuthRedirect: true,
    });
  },
};

export const userApi = {
  getMe(skipAuthRedirect = false) {
    return apiRequest<UserProfile>('/api/users/me', {
      method: 'GET',
      skipAuthRedirect,
    });
  },
  updateMe(data: UpdateProfileRequest) {
    return apiRequest<UserProfile>('/api/users/me', {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  uploadAvatar(file: File) {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest<UserProfile>('/api/users/me/avatar', {
      method: 'POST',
      body: fd,
    });
  },
  deleteAvatar() {
    return apiRequest<UserProfile>('/api/users/me/avatar', {
      method: 'DELETE',
    });
  },
  getMyWork() {
    return apiRequest<MyWorkResponse>('/api/users/me/work', {
      method: 'GET',
    });
  },
};

export const teamApi = {
  listTeams() {
    return apiRequest<Team[]>('/api/teams', { method: 'GET' });
  },
  createTeam(data: CreateTeamRequest) {
    return apiRequest<Team>('/api/teams', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  deleteTeam(teamId: string) {
    return apiRequest<void>(`/api/teams/${teamId}`, {
      method: 'DELETE',
    });
  },
  createInvitation(teamId: string, data: CreateInvitationRequest) {
    return apiRequest<Invitation>(`/api/teams/${teamId}/invitations`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  revokeInvitation(teamId: string, invitationId: string) {
    return apiRequest<void>(`/api/teams/${teamId}/invitations/${invitationId}`, {
      method: 'DELETE',
    });
  },
  updateMemberRole(teamId: string, userId: string, data: UpdateMemberRoleRequest) {
    return apiRequest<TeamMember>(`/api/teams/${teamId}/members/${userId}/role`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  removeMember(teamId: string, userId: string) {
    return apiRequest<void>(`/api/teams/${teamId}/members/${userId}`, {
      method: 'DELETE',
    });
  },
  acceptInvitation(data: AcceptInvitationRequest) {
    return apiRequest<TeamMember>('/api/invitations/accept', {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
};

export const projectApi = {
  createProject(teamId: string, data: CreateProjectRequest) {
    return apiRequest<Project>(`/api/teams/${teamId}/projects`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  getProject(projectId: string) {
    return apiRequest<Project>(`/api/projects/${projectId}`, {
      method: 'GET',
    });
  },
  updateSettings(projectId: string, data: UpdateProjectSettingsRequest) {
    return apiRequest<Project>(`/api/projects/${projectId}/settings`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  async exportProject(
    projectId: string,
    format: 'json' | 'csv'
  ): Promise<{ blob: Blob; filename: string }> {
    const response = await fetch(`/api/projects/${projectId}/export?format=${format}`, {
      method: 'GET',
      credentials: 'include',
    });
    if (!response.ok) {
      let body: unknown = null;
      try {
        body = await response.json();
      } catch {
        body = null;
      }
      throw parseApiError(response.status, body);
    }
    const blob = await response.blob();
    const disposition = response.headers.get('content-disposition') ?? '';
    const match = disposition.match(/filename="([^"]+)"/);
    const filename = match?.[1] ?? `project-${projectId}.${format}`;
    return { blob, filename };
  },
  importProject(projectId: string, contentType: 'application/json' | 'text/csv', rawBody: string) {
    return apiRequest<ImportItemsResponse>(`/api/projects/${projectId}/import`, {
      method: 'POST',
      headers: { 'Content-Type': contentType },
      body: rawBody,
    });
  },
  uploadLogo(projectId: string, file: File) {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest<Project>(`/api/projects/${projectId}/logo`, {
      method: 'POST',
      body: fd,
    });
  },
  deleteLogo(projectId: string) {
    return apiRequest<Project>(`/api/projects/${projectId}/logo`, {
      method: 'DELETE',
    });
  },
  uploadBanner(projectId: string, file: File) {
    const fd = new FormData();
    fd.append('file', file);
    return apiRequest<Project>(`/api/projects/${projectId}/banner`, {
      method: 'POST',
      body: fd,
    });
  },
  deleteBanner(projectId: string) {
    return apiRequest<Project>(`/api/projects/${projectId}/banner`, {
      method: 'DELETE',
    });
  },
  listGitHubDeliveries(projectId: string) {
    return apiRequest<GitHubDeliveryRow[]>(`/api/projects/${projectId}/github/deliveries`, {
      method: 'GET',
    });
  },
  dryRunGitHubMatch(projectId: string, commitMessage: string, authorId?: string) {
    return apiRequest<GitHubDryRunResult>(`/api/projects/${projectId}/github/dry-run`, {
      method: 'POST',
      body: JSON.stringify({ commitMessage, authorId: authorId || undefined }),
    });
  },
  testChatWebhook(projectId: string) {
    return apiRequest<{ delivered: boolean; httpStatus: number }>(
      `/api/projects/${projectId}/chat-webhook/test`,
      { method: 'POST' }
    );
  },
  deleteProject(projectId: string) {
    return apiRequest<void>(`/api/projects/${projectId}`, {
      method: 'DELETE',
    });
  },
  listActivity(projectId: string, limit = 20) {
    return apiRequest<ActivityLogEntry[]>(`/api/projects/${projectId}/activity?limit=${limit}`, {
      method: 'GET',
    });
  },
  getDailyStandup(projectId: string, scope: 'me' | 'team' = 'me') {
    return apiRequest<DailyStandupResponse>(
      `/api/projects/${projectId}/daily-standup?scope=${scope}`,
      { method: 'GET' }
    );
  },
};

export const itemApi = {
  listItems(projectId: string, filters?: ItemFilterParams) {
    const params = new URLSearchParams();
    if (filters?.status) params.set('status', filters.status);
    if (filters?.assigneeId) params.set('assigneeId', filters.assigneeId);
    if (filters?.blocked !== undefined) params.set('blocked', String(filters.blocked));
    if (filters?.q && filters.q.trim().length > 0) params.set('q', filters.q.trim());
    if (filters?.sprintId) params.set('sprintId', filters.sprintId);
    if (filters?.page !== undefined) params.set('page', String(filters.page));
    if (filters?.size !== undefined) params.set('size', String(filters.size));
    const qs = params.toString();
    return apiRequest<BacklogItem[]>(`/api/projects/${projectId}/items${qs ? `?${qs}` : ''}`, {
      method: 'GET',
    });
  },
  getItem(id: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}`, { method: 'GET' });
  },
  createItem(projectId: string, data: CreateItemRequest) {
    return apiRequest<BacklogItem>(`/api/projects/${projectId}/items`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  updateItem(id: string, data: UpdateItemRequest) {
    return apiRequest<BacklogItem>(`/api/items/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  deleteItem(id: string) {
    return apiRequest<void>(`/api/items/${id}`, { method: 'DELETE' });
  },
  restoreItem(id: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}/restore`, { method: 'POST' });
  },
  transitionItem(id: string, data: TransitionItemRequest) {
    return apiRequest<BacklogItem>(`/api/items/${id}/transition`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  addChecklistItem(id: string, data: CreateChecklistItemRequest) {
    return apiRequest<ChecklistItem>(`/api/items/${id}/checklist`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  updateChecklistItem(checkId: string, data: UpdateChecklistItemRequest) {
    return apiRequest<ChecklistItem>(`/api/checklist/${checkId}`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  deleteChecklistItem(checkId: string) {
    return apiRequest<void>(`/api/checklist/${checkId}`, {
      method: 'DELETE',
    });
  },
  addComment(id: string, data: CreateCommentRequest) {
    return apiRequest<TaskComment>(`/api/items/${id}/comments`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  updateComment(commentId: string, content: string) {
    return apiRequest<TaskComment>(`/api/comments/${commentId}`, {
      method: 'PATCH',
      body: JSON.stringify({ content }),
    });
  },
  deleteComment(commentId: string) {
    return apiRequest<void>(`/api/comments/${commentId}`, {
      method: 'DELETE',
    });
  },
  confirmCommitLink(id: string, linkId: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}/commits/${linkId}/confirm`, {
      method: 'POST',
    });
  },
  dismissCommitLink(id: string, linkId: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}/commits/${linkId}/dismiss`, {
      method: 'POST',
    });
  },
  uploadAttachment(id: string, file: File, commentId?: string) {
    const fd = new FormData();
    fd.append('file', file);
    const qs = commentId ? `?commentId=${encodeURIComponent(commentId)}` : '';
    return apiRequest<Attachment>(`/api/items/${id}/attachments${qs}`, {
      method: 'POST',
      body: fd,
    });
  },
  deleteAttachment(attachmentId: string) {
    return apiRequest<void>(`/api/attachments/${attachmentId}`, {
      method: 'DELETE',
    });
  },
  setCover(id: string, attachmentId: string | null) {
    return apiRequest<BacklogItem>(`/api/items/${id}/cover`, {
      method: 'PATCH',
      body: JSON.stringify({ attachmentId }),
    });
  },
  addDependency(id: string, dependsOnItemId: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}/dependencies`, {
      method: 'POST',
      body: JSON.stringify({ dependsOnItemId }),
    });
  },
  removeDependency(id: string, dependsOnItemId: string) {
    return apiRequest<BacklogItem>(`/api/items/${id}/dependencies/${dependsOnItemId}`, {
      method: 'DELETE',
    });
  },
  listItemActivity(id: string, limit = 25) {
    return apiRequest<ActivityLogEntry[]>(`/api/items/${id}/activity?limit=${limit}`, {
      method: 'GET',
    });
  },
};

export const sprintApi = {
  listSprints(projectId: string) {
    return apiRequest<Sprint[]>(`/api/projects/${projectId}/sprints`, { method: 'GET' });
  },
  createSprint(projectId: string, data: CreateSprintRequest) {
    return apiRequest<Sprint>(`/api/projects/${projectId}/sprints`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  updateSprint(sprintId: string, data: UpdateSprintRequest) {
    return apiRequest<Sprint>(`/api/sprints/${sprintId}`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  deleteSprint(sprintId: string) {
    return apiRequest<void>(`/api/sprints/${sprintId}`, {
      method: 'DELETE',
    });
  },
  startSprint(sprintId: string) {
    return apiRequest<Sprint>(`/api/sprints/${sprintId}/start`, {
      method: 'POST',
    });
  },
  closeSprint(sprintId: string, data: CloseSprintRequest) {
    return apiRequest<Sprint>(`/api/sprints/${sprintId}/close`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  listRetroNotes(sprintId: string) {
    return apiRequest<RetroNote[]>(`/api/sprints/${sprintId}/retro`, { method: 'GET' });
  },
  addRetroNote(sprintId: string, data: CreateRetroNoteRequest) {
    return apiRequest<RetroNote>(`/api/sprints/${sprintId}/retro`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  convertRetroNote(sprintId: string, noteId: string) {
    return apiRequest<RetroNote>(`/api/sprints/${sprintId}/retro/${noteId}/convert`, {
      method: 'POST',
    });
  },
};

export const calendarApi = {
  getCalendar(projectId: string, fromIso: string, toIso: string) {
    const params = new URLSearchParams({ from: fromIso, to: toIso });
    return apiRequest<CalendarResponse>(`/api/projects/${projectId}/calendar?${params.toString()}`, {
      method: 'GET',
    });
  },
  createEvent(projectId: string, data: CreateCalendarEventRequest) {
    return apiRequest<CalendarEvent>(`/api/projects/${projectId}/events`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  updateEvent(eventId: string, data: UpdateCalendarEventRequest) {
    return apiRequest<CalendarEvent>(`/api/events/${eventId}`, {
      method: 'PATCH',
      body: JSON.stringify(data),
    });
  },
  deleteEvent(eventId: string) {
    return apiRequest<void>(`/api/events/${eventId}`, {
      method: 'DELETE',
    });
  },
  getIcalToken() {
    return apiRequest<CalendarFeedToken>('/api/calendar/ical-token', {
      method: 'GET',
    });
  },
  regenerateIcalToken() {
    return apiRequest<CalendarFeedToken>('/api/calendar/ical-token/regenerate', {
      method: 'POST',
    });
  },
};

export const metricsApi = {
  getSprintMetrics(sprintId: string) {
    return apiRequest<SprintMetrics>(`/api/sprints/${sprintId}/metrics`, { method: 'GET' });
  },
  getFlowMetrics(projectId: string) {
    return apiRequest<FlowMetrics>(`/api/projects/${projectId}/flow-metrics`, { method: 'GET' });
  },
  getProjectHealth(projectId: string) {
    return apiRequest<ProjectHealth>(`/api/projects/${projectId}/health`, { method: 'GET' });
  },
};

export const notificationApi = {
  list() {
    return apiRequest<NotificationItem[]>('/api/notifications', { method: 'GET' });
  },
  markAsRead(id: string) {
    return apiRequest<NotificationItem>(`/api/notifications/${id}/read`, {
      method: 'PATCH',
    });
  },
  markAllAsRead() {
    return apiRequest<{ updatedCount: number }>('/api/notifications/read-all', {
      method: 'PATCH',
    });
  },
};

export const chatApi = {
  listChannels(teamId: string) {
    return apiRequest<ChatChannel[]>(`/api/teams/${teamId}/chat/channels`, {
      method: 'GET',
    });
  },
  createChannel(teamId: string, data: CreateChatChannelRequest) {
    return apiRequest<ChatChannel>(`/api/teams/${teamId}/chat/channels`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  deleteChannel(channelId: string) {
    return apiRequest<void>(`/api/chat/channels/${channelId}`, {
      method: 'DELETE',
    });
  },
  listMessages(
    teamId: string,
    channel: ChatChannelType,
    opts?: { peerId?: string; projectId?: string; channelId?: string; limit?: number }
  ) {
    const params = new URLSearchParams({ channel, limit: String(opts?.limit ?? 60) });
    if (opts?.peerId) params.set('peerId', opts.peerId);
    if (opts?.projectId) params.set('projectId', opts.projectId);
    if (opts?.channelId) params.set('channelId', opts.channelId);
    return apiRequest<ChatMessage[]>(`/api/teams/${teamId}/chat/messages?${params.toString()}`, {
      method: 'GET',
    });
  },
  sendMessage(teamId: string, data: SendChatMessageRequest) {
    return apiRequest<ChatMessage>(`/api/teams/${teamId}/chat/messages`, {
      method: 'POST',
      body: JSON.stringify(data),
    });
  },
  deleteMessage(messageId: string) {
    return apiRequest<void>(`/api/chat/messages/${messageId}`, {
      method: 'DELETE',
    });
  },
  getUnread(teamId: string) {
    return apiRequest<ChatUnreadSummary>(`/api/teams/${teamId}/chat/unread`, {
      method: 'GET',
    });
  },
  markRead(
    teamId: string,
    payload: { channelType: ChatChannelType; peerId?: string; projectId?: string; channelId?: string }
  ) {
    return apiRequest<void>(`/api/teams/${teamId}/chat/read`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },
  sendTyping(
    teamId: string,
    payload: { channelType: ChatChannelType; recipientId?: string; projectId?: string; channelId?: string }
  ) {
    return apiRequest<void>(`/api/teams/${teamId}/chat/typing`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },
};
