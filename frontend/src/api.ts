import type {
  AuthUser,
  ChatMessage,
  ChatThemeId,
  ConvType,
  GroupInfo,
  MessageKind,
  ReplyDraft,
  UserProfile,
} from './types';

// Direct backend origin for long-lived SSE real-time stream & Range video streaming.
// Standard HTTP API calls use relative '/api/*' so Vercel rewrites keep HttpOnly cookies same-origin.
export const DIRECT_API_URL = (import.meta.env.VITE_API_URL as string | undefined)?.replace(/\/+$/, '') || '';

// In-memory bearer token fallback (never written to localStorage) used only if a browser
// blocks cross-origin cookies on direct SSE connections to Render.
let sessionToken: string | null = null;

export function setSessionToken(token: string | null): void {
  sessionToken = token;
}

export class ApiError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (sessionToken && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${sessionToken}`);
  }
  const res = await fetch(path, {
    ...init,
    credentials: 'include',
    headers,
  });
  const text = await res.text();
  let data: Record<string, unknown> | null = null;
  try {
    data = JSON.parse(text) as Record<string, unknown>;
  } catch {
    throw new ApiError(res.status, 'Server is waking up — please wait a few seconds and try again.');
  }
  if (!res.ok || data.ok === false) {
    throw new ApiError(res.status, String(data.message || `Request failed (${res.status})`));
  }
  return data as T;
}

export const api = {
  async me(): Promise<AuthUser> {
    const data = await request<{ ok: true; token?: string } & AuthUser>('/api/me');
    if (data.token) setSessionToken(data.token);
    return { username: data.username, displayName: data.displayName, email: data.email };
  },

  async login(email: string, password: string): Promise<AuthUser> {
    const data = await request<{ ok: true; token?: string } & AuthUser>('/api/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    });
    if (data.token) setSessionToken(data.token);
    return { username: data.username, displayName: data.displayName, email: data.email };
  },

  async register(name: string, email: string, password: string): Promise<AuthUser> {
    const data = await request<{ ok: true; token?: string } & AuthUser>('/api/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, email, password }),
    });
    if (data.token) setSessionToken(data.token);
    return { username: data.username, displayName: data.displayName, email: data.email };
  },

  async logout(): Promise<void> {
    try {
      await fetch('/api/logout', {
        method: 'POST',
        credentials: 'include',
        headers: sessionToken ? { Authorization: `Bearer ${sessionToken}` } : undefined,
      });
    } finally {
      setSessionToken(null);
    }
  },

  async bootstrap(): Promise<{
    username: string;
    users: UserProfile[];
    groups: GroupInfo[];
    chatThemes: Record<string, ChatThemeId>;
  }> {
    return request('/api/bootstrap');
  },

  async messages(type: ConvType, target: string): Promise<{ messages: ChatMessage[] }> {
    const qs = new URLSearchParams({ type, target });
    return request(`/api/messages?${qs.toString()}`);
  },

  async sendText(type: ConvType, to: string, text: string, reply?: ReplyDraft | null): Promise<{ message: ChatMessage }> {
    const body: Record<string, unknown> = { type, to, kind: 'text', text };
    if (reply) {
      body.replyToId = reply.id;
      body.replySender = reply.sender;
      body.replyPreview = reply.preview;
    }
    return request('/api/send', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  },

  async forward(type: ConvType, to: string, kind: MessageKind, text: string): Promise<{ message: ChatMessage }> {
    return request('/api/send', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ type, to, kind, text }),
    });
  },

  async uploadBinary(
    blob: Blob,
    type: ConvType,
    to: string,
    kind: Exclude<MessageKind, 'text'>,
    name: string,
    reply?: ReplyDraft | null
  ): Promise<{ message: ChatMessage }> {
    const qs = new URLSearchParams({ type, to, kind, name });
    if (reply) {
      qs.set('replyToId', reply.id);
      qs.set('replySender', reply.sender);
      qs.set('replyPreview', reply.preview);
    }
    return request(`/api/upload?${qs.toString()}`, {
      method: 'POST',
      headers: { 'Content-Type': blob.type || 'application/octet-stream' },
      body: blob,
    });
  },

  async editMessage(id: string, text: string): Promise<{ message: ChatMessage }> {
    return request('/api/edit', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id, text }),
    });
  },

  async deleteMessage(id: string): Promise<{ message: ChatMessage }> {
    return request('/api/delete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id }),
    });
  },

  async sendTyping(type: ConvType, to: string, typing: boolean): Promise<void> {
    await fetch('/api/typing', {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        ...(sessionToken ? { Authorization: `Bearer ${sessionToken}` } : {}),
      },
      body: JSON.stringify({ type, to, typing }),
    }).catch(() => {});
  },

  async markRead(type: ConvType, target: string): Promise<void> {
    await fetch('/api/read', {
      method: 'POST',
      credentials: 'include',
      headers: {
        'Content-Type': 'application/json',
        ...(sessionToken ? { Authorization: `Bearer ${sessionToken}` } : {}),
      },
      body: JSON.stringify({ type, target }),
    }).catch(() => {});
  },

  async createGroup(name: string, members: string[]): Promise<{ group: GroupInfo }> {
    return request('/api/groups', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, members }),
    });
  },

  async deleteGroup(groupId: string): Promise<void> {
    await request('/api/groups/delete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ groupId }),
    });
  },

  async updateAvatar(avatar: string): Promise<{ avatar: string }> {
    return request('/api/avatar', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ avatar }),
    });
  },

  async updateProfile(displayName: string): Promise<AuthUser> {
    return request('/api/settings/profile', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ displayName }),
    });
  },

  async changePassword(currentPassword: string, newPassword: string): Promise<{ message: string }> {
    return request('/api/settings/password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ currentPassword, newPassword }),
    });
  },

  async setChatTheme(type: ConvType, target: string, theme: ChatThemeId): Promise<void> {
    await request('/api/chat-theme', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ type, target, theme }),
    });
  },

  eventsUrl(): string {
    const base = DIRECT_API_URL || '';
    const path = `${base}/api/events`;
    return sessionToken && base ? `${path}?token=${encodeURIComponent(sessionToken)}` : path;
  },
};
