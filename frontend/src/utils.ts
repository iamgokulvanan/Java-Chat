import type { ChatMessage, ChatThemeId, MediaInfo, UserPrefs } from './types';

export const AVATAR_COLORS = [
  '#008069', '#0284c7', '#7c3aed', '#ea580c',
  '#db2777', '#059669', '#2563eb', '#d97706',
];

export const EMOJIS = [
  '😀','😃','😄','😁','😆','😅','😂','🤣','😊','😇','🙂','😉','😍','🥰','😘','😋',
  '😎','🤩','🥳','😏','😒','😔','😢','😭','😡','🤯','🤔','🤫','😴','🤒','🤗','🤝',
  '👍','👎','👏','🙌','🙏','💪','✌️','🤞','👌','🔥','💯','❤️','🧡','💛','💚','💙',
  '💜','🖤','💔','✨','⭐','🎉','🎊','🚀','✅','❌','⚠️','💡','📌','🎵','🎤','📸',
];

export const CHAT_THEMES: Array<{ id: ChatThemeId; name: string; wall: string; out: string; inBg: string }> = [
  { id: 'classic',  name: 'Classic',       wall: '#efeae2', out: '#d9fdd3', inBg: '#ffffff' },
  { id: 'ocean',    name: 'Ocean Blue',    wall: '#e0f2fe', out: '#bae6fd', inBg: '#ffffff' },
  { id: 'midnight', name: 'Midnight Dark', wall: '#0b141a', out: '#005c4b', inBg: '#202c33' },
  { id: 'sunset',   name: 'Sunset Peach',  wall: '#fff1eb', out: '#ffd8c4', inBg: '#ffffff' },
  { id: 'lavender', name: 'Lavender',      wall: '#f3e8ff', out: '#e9d5ff', inBg: '#ffffff' },
  { id: 'forest',   name: 'Forest Mint',   wall: '#ecfdf5', out: '#bbf7d0', inBg: '#ffffff' },
];

export function dmKey(a: string, b: string): string {
  const x = (a || '').toLowerCase();
  const y = (b || '').toLowerCase();
  return x <= y ? `dm:${x}:${y}` : `dm:${y}:${x}`;
}

export function groupKey(id: string | number): string {
  return `group:${id}`;
}

export function avatarColor(name: string): string {
  let h = 0;
  const s = (name || '').toLowerCase();
  for (let i = 0; i < s.length; i++) h = ((h << 5) - h + s.charCodeAt(i)) | 0;
  return AVATAR_COLORS[Math.abs(h) % AVATAR_COLORS.length];
}

export function initials(name: string): string {
  const parts = (name || '?').trim().split(/[_\s-]+/).filter(Boolean);
  if (parts.length >= 2) return (parts[0][0] + parts[1][0]).toUpperCase();
  return (name || '?').slice(0, 2).toUpperCase();
}

export function formatTime(ms: number): string {
  return new Date(ms || Date.now()).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}

export function formatFullDateTime(ms: number): string {
  return new Date(ms || Date.now()).toLocaleString([], {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}

export function dayLabel(ms: number): string {
  const d = new Date(ms || Date.now());
  const now = new Date();
  const start = (dt: Date) => new Date(dt.getFullYear(), dt.getMonth(), dt.getDate()).getTime();
  const diff = Math.round((start(now) - start(d)) / 86400000);
  if (diff === 0) return 'Today';
  if (diff === 1) return 'Yesterday';
  return d.toLocaleDateString([], { day: 'numeric', month: 'short', year: 'numeric' });
}

export function formatLastSeen(ms: number): string {
  if (!ms || ms <= 0) return 'Offline';
  const lbl = dayLabel(ms);
  const t = formatTime(ms);
  if (lbl === 'Today') return `Last seen ${t}`;
  if (lbl === 'Yesterday') return `Last seen yesterday ${t}`;
  return `Last seen ${lbl}`;
}

export function formatBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1048576) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / 1048576).toFixed(1)} MB`;
}

export function parseMedia(msg: ChatMessage, mediaOrigin = ''): MediaInfo {
  if (!msg.text) return { name: 'file', size: 0, url: '' };
  if (msg.text.startsWith('{')) {
    try {
      const o = JSON.parse(msg.text) as { name?: string; size?: number; url?: string; data?: string };
      let url = o.url || o.data || '';
      if (url.startsWith('/api/media/') && mediaOrigin) {
        url = mediaOrigin + url;
      }
      return { name: o.name || 'file', size: o.size || 0, url };
    } catch {
      // fall through
    }
  }
  return {
    name: msg.kind === 'image' ? 'image.jpg' : msg.kind === 'video' ? 'video.mp4' : msg.kind === 'voice' ? 'voice.webm' : 'file',
    size: 0,
    url: msg.text,
  };
}

export function messagePreview(msg: ChatMessage): string {
  if (msg.deleted) return 'Deleted message';
  if (msg.kind === 'voice') return 'Voice message';
  if (msg.kind === 'image') return 'Photo';
  if (msg.kind === 'video') return 'Video';
  if (msg.kind === 'file') return parseMedia(msg).name || 'Document';
  return msg.text.slice(0, 120);
}

const PREFS_KEY = 'java_chat_web_prefs';

export function loadPrefs(): UserPrefs {
  try {
    const raw = JSON.parse(localStorage.getItem(PREFS_KEY) || '{}') as Partial<UserPrefs>;
    return {
      darkMode: Boolean(raw.darkMode),
      sound: raw.sound !== false,
      readReceipts: raw.readReceipts !== false,
    };
  } catch {
    return { darkMode: false, sound: true, readReceipts: true };
  }
}

export function savePrefs(prefs: UserPrefs): void {
  try {
    localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  } catch {
    // ignore storage errors
  }
  document.documentElement.classList.toggle('dark', prefs.darkMode);
}

export function playChime(enabled: boolean): void {
  if (!enabled) return;
  try {
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    const ctx = new AudioCtx();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = 'sine';
    osc.frequency.setValueAtTime(660, ctx.currentTime);
    osc.frequency.exponentialRampToValueAtTime(880, ctx.currentTime + 0.08);
    gain.gain.setValueAtTime(0.06, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.22);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.24);
  } catch {
    // ignore blocked autoplay
  }
}

export function compressImage(file: File, maxDim = 1280, quality = 0.78): Promise<Blob> {
  return new Promise((resolve) => {
    if (file.type === 'image/gif' || file.size <= 350 * 1024) {
      resolve(file);
      return;
    }
    const reader = new FileReader();
    reader.onload = (ev) => {
      const img = new Image();
      img.onload = () => {
        let { width, height } = img;
        if (width > maxDim || height > maxDim) {
          const scale = Math.min(maxDim / width, maxDim / height);
          width = Math.round(width * scale);
          height = Math.round(height * scale);
        }
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        canvas.getContext('2d')?.drawImage(img, 0, 0, width, height);
        canvas.toBlob((b) => resolve(b || file), 'image/jpeg', quality);
      };
      img.onerror = () => resolve(file);
      img.src = String(ev.target?.result || '');
    };
    reader.onerror = () => resolve(file);
    reader.readAsDataURL(file);
  });
}

export function cropAvatarToDataUrl(file: File, size = 128): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = (ev) => {
      const img = new Image();
      img.onload = () => {
        const canvas = document.createElement('canvas');
        canvas.width = size;
        canvas.height = size;
        const side = Math.min(img.width, img.height);
        canvas.getContext('2d')?.drawImage(
          img,
          (img.width - side) / 2,
          (img.height - side) / 2,
          side,
          side,
          0,
          0,
          size,
          size
        );
        resolve(canvas.toDataURL('image/jpeg', 0.84));
      };
      img.onerror = () => reject(new Error('Invalid image file'));
      img.src = String(ev.target?.result || '');
    };
    reader.onerror = () => reject(new Error('Could not read file'));
    reader.readAsDataURL(file);
  });
}
