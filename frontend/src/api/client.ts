import type { ApiErrorPayload } from '../types/api';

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
      'Tu sesión ha expirado o no has iniciado sesión.',
      'Inicia sesión de nuevo para continuar.'
    );
  }

  if (status === 403) {
    if (typeof body === 'string' && body.toLowerCase().includes('invalid cors request')) {
      return new ApiError(
        403,
        'CORS_REJECTED',
        'El servidor rechazó la solicitud por origen no permitido (CORS).',
        'Accede usando la URL configurada o añade este origen a la configuración CORS del backend.'
      );
    }
    return new ApiError(
      403,
      'FORBIDDEN',
      'No tienes permisos para realizar esta acción.',
      'Consulta con el Owner o Scrum Master de tu equipo.'
    );
  }

  return new ApiError(
    status,
    `HTTP_${status}`,
    `Error en la solicitud (código ${status}).`,
    'Inténtalo de nuevo en unos momentos.'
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
      'No se pudo conectar con el servidor.',
      'Comprueba que el backend esté en ejecución e inténtalo de nuevo.'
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
