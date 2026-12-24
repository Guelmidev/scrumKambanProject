import type { ApiErrorPayload } from '../types/api';
import { getActiveLocale, translate } from '../i18n/I18nContext';

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly actionHint?: string;
  readonly details?: Record<string, unknown>;

  constructor(
    status: number,
    code: string,
    message: string,
    actionHint?: string,
    details?: Record<string, unknown>
  ) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.actionHint = actionHint;
    this.details = details;
  }
}

export function parseApiError(status: number, body: unknown): ApiError {
  if (body && typeof body === 'object') {
    const payload = body as ApiErrorPayload;
    if (typeof payload.message === 'string' && payload.message.trim().length > 0) {
      return new ApiError(
        status,
        typeof payload.code === 'string' && payload.code.trim().length > 0
          ? payload.code
          : `HTTP_${status}`,
        payload.message,
        typeof payload.actionHint === 'string' && payload.actionHint.trim().length > 0
          ? payload.actionHint
          : undefined,
        payload.details && typeof payload.details === 'object' ? payload.details : undefined
      );
    }
  }

  if (status === 401) {
    return new ApiError(
      401,
      'UNAUTHORIZED',
      translate('error.unauthorized'),
      translate('error.unauthorizedHint')
    );
  }

  if (status === 403) {
    if (typeof body === 'string' && body.toLowerCase().includes('invalid cors request')) {
      return new ApiError(
        403,
        'CORS_REJECTED',
        translate('error.cors'),
        translate('error.corsHint')
      );
    }
    return new ApiError(
      403,
      'FORBIDDEN',
      translate('error.forbidden'),
      translate('error.forbiddenHint')
    );
  }

  return new ApiError(
    status,
    `HTTP_${status}`,
    translate('error.http', { status }),
    translate('error.httpHint')
  );
}

type UnauthorizedHandler = () => void;

let unauthorizedHandler: UnauthorizedHandler | null = null;

export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  unauthorizedHandler = handler;
}

const PUBLIC_PATHS = new Set(['/login', '/register', '/auth/callback']);

export interface ApiRequestOptions extends RequestInit {
  skipAuthRedirect?: boolean;
}

export async function apiRequest<T>(path: string, options: ApiRequestOptions = {}): Promise<T> {
  const { skipAuthRedirect = false, headers: customHeaders, body, ...rest } = options;

  const headers = new Headers(customHeaders);
  if (!headers.has('Accept-Language')) {
    headers.set('Accept-Language', getActiveLocale());
  }
  if (body !== undefined && body !== null && !(body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }

  let response: Response;
  try {
    response = await fetch(path, {
      ...rest,
      headers,
      body,
      credentials: 'include',
    });
  } catch {
    throw new ApiError(
      0,
      'NETWORK_ERROR',
      translate('error.network'),
      translate('error.networkHint')
    );
  }

  if (response.status === 204) {
    return undefined as T;
  }

  let parsedBody: unknown = null;
  const contentType = response.headers.get('content-type') ?? '';
  if (contentType.includes('application/json')) {
    try {
      parsedBody = await response.json();
    } catch {
      parsedBody = null;
    }
  } else {
    try {
      const text = await response.text();
      if (!text) {
        parsedBody = null;
      } else {
        try {
          parsedBody = JSON.parse(text);
        } catch {
          parsedBody = text;
        }
      }
    } catch {
      parsedBody = null;
    }
  }

  if (!response.ok) {
    const error = parseApiError(response.status, parsedBody);
    if (response.status === 401 && !skipAuthRedirect) {
      if (unauthorizedHandler) {
        unauthorizedHandler();
      } else if (typeof window !== 'undefined' && !PUBLIC_PATHS.has(window.location.pathname)) {
        window.location.assign('/login');
      }
    }
    throw error;
  }

  return parsedBody as T;
}
