export type ChatThemeId = 'classic' | 'ocean' | 'midnight' | 'sunset' | 'lavender' | 'forest';
export type MessageKind = 'text' | 'voice' | 'image' | 'video' | 'file';
export type ConvType = 'dm' | 'group';

export interface AuthUser {
  username: string;
  displayName: string;
  email: string;
}

export interface UserProfile {
  username: string;
  avatar: string;
  online: boolean;
  lastSeen: number;
}

export interface GroupInfo {
  id: number;
  name: string;
  createdBy: string;
  members: string[];
}

export interface ChatMessage {
  id: string;
  convType: ConvType;
  convKey: string;
  from: string;
  to: string;
  kind: MessageKind;
  text: string;
  edited: boolean;
  deleted: boolean;
  deliveredAt: number;
  readAt: number;
  replyToId: string;
  replySender: string;
  replyPreview: string;
  createdAt: number;
}

export interface MediaInfo {
  name: string;
  size: number;
  url: string;
}

export interface UserPrefs {
  darkMode: boolean;
  sound: boolean;
  readReceipts: boolean;
}

export interface ActiveChat {
  type: ConvType;
  target: string; // username for dm, String(groupId) for group
}

export interface ReplyDraft {
  id: string;
  sender: string;
  preview: string;
}
