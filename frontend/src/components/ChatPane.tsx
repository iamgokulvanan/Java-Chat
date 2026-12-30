import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import {
  Check,
  CheckCheck,
  ChevronDown,
  CornerUpLeft,
  Download,
  FileText,
  Film,
  Image as ImageIcon,
  Menu,
  Mic,
  Palette,
  Paperclip,
  Send,
  Smile,
  Square,
  Trash2,
  X,
} from 'lucide-react';
import { DIRECT_API_URL } from '../api';
import type {
  ActiveChat,
  AuthUser,
  ChatMessage,
  ChatThemeId,
  GroupInfo,
  MessageKind,
  ReplyDraft,
  UserProfile,
} from '../types';
import {
  EMOJIS,
  compressImage,
  dayLabel,
  formatBytes,
  formatFullDateTime,
  formatLastSeen,
  formatTime,
  messagePreview,
  parseMedia,
} from '../utils';
import { Avatar, BrandLogo } from './Avatar';

interface ChatPaneProps {
  me: AuthUser;
  active: ActiveChat | null;
  users: UserProfile[];
  groups: GroupInfo[];
  messages: ChatMessage[];
  typingUsers: string[];
  theme: ChatThemeId;
  replyDraft: ReplyDraft | null;
  editingMsg: ChatMessage | null;
  readReceipts: boolean;
  onBack: () => void;
  onOpenTheme: () => void;
  onOpenProfile: (username: string) => void;
  onDeleteGroup: (groupId: number) => void;
  onSendText: (text: string) => Promise<void>;
  onUploadFile: (blob: Blob, kind: Exclude<MessageKind, 'text'>, name: string) => Promise<void>;
  onTyping: (typing: boolean) => void;
  onSetReply: (draft: ReplyDraft | null) => void;
  onSetEditing: (msg: ChatMessage | null) => void;
  onDeleteMessage: (id: string) => Promise<void>;
  onForwardMessage: (msg: ChatMessage) => void;
  onCopyText: (text: string) => void;
  onOpenImage: (url: string, name: string) => void;
  onToast: (text: string) => void;
}

const MAX_FILE_BYTES = 15 * 1024 * 1024;

export function ChatPane({
  me,
  active,
  users,
  groups,
  messages,
  typingUsers,
  theme,
  replyDraft,
  editingMsg,
  readReceipts,
  onBack,
  onOpenTheme,
  onOpenProfile,
  onDeleteGroup,
  onSendText,
  onUploadFile,
  onTyping,
  onSetReply,
  onSetEditing,
  onDeleteMessage,
  onForwardMessage,
  onCopyText,
  onOpenImage,
  onToast,
}: ChatPaneProps) {
  const [draft, setDraft] = useState('');
  const [sending, setSending] = useState(false);
  const [uploading, setUploading] = useState<string | null>(null);
  const [showEmoji, setShowEmoji] = useState(false);
  const [showAttach, setShowAttach] = useState(false);
  const [menuMsgId, setMenuMsgId] = useState<string | null>(null);
  const [flashId, setFlashId] = useState<string | null>(null);
  const [dragActive, setDragActive] = useState(false);
  const [recording, setRecording] = useState(false);
  const [recSeconds, setRecSeconds] = useState(0);
  const [swipeState, setSwipeState] = useState<{ id: string; dx: number } | null>(null);

  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const imgInputRef = useRef<HTMLInputElement>(null);
  const vidInputRef = useRef<HTMLInputElement>(null);
  const docInputRef = useRef<HTMLInputElement>(null);
  const typingTimerRef = useRef<number | null>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const recChunksRef = useRef<Blob[]>([]);
  const recStreamRef = useRef<MediaStream | null>(null);
  const recTimerRef = useRef<number | null>(null);
  const swipeStartRef = useRef<{ id: string; x: number; y: number; locked: boolean | null } | null>(null);
  const lastConvRef = useRef<string>('');

  const activeKey = active ? `${active.type}:${active.target}` : '';

  const activeGroup =
    active?.type === 'group' ? groups.find((g) => String(g.id) === active.target) || null : null;
  const activePeer =
    active?.type === 'dm'
      ? users.find((u) => u.username.toLowerCase() === active.target.toLowerCase()) || {
          username: active.target,
          avatar: '',
          online: false,
          lastSeen: 0,
        }
      : null;

  useEffect(() => {
    if (editingMsg) {
      setDraft(editingMsg.text);
      inputRef.current?.focus();
    }
  }, [editingMsg]);

  useEffect(() => {
    setShowEmoji(false);
    setShowAttach(false);
    setMenuMsgId(null);
    if (lastConvRef.current !== activeKey) {
      lastConvRef.current = activeKey;
      setDraft('');
    }
  }, [activeKey]);

  useLayoutEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    el.scrollTop = el.scrollHeight;
  }, [messages.length, typingUsers.length, activeKey]);

  useEffect(() => {
    const closeMenus = (e: MouseEvent) => {
      const target = e.target as HTMLElement | null;
      if (!target?.closest('[data-popover]')) {
        setShowEmoji(false);
        setShowAttach(false);
        setMenuMsgId(null);
      }
    };
    document.addEventListener('click', closeMenus);
    return () => document.removeEventListener('click', closeMenus);
  }, []);

  useEffect(() => {
    return () => {
      if (typingTimerRef.current) window.clearTimeout(typingTimerRef.current);
      if (recTimerRef.current) window.clearInterval(recTimerRef.current);
      recStreamRef.current?.getTracks().forEach((t) => t.stop());
    };
  }, []);

  const userAvatar = (username: string) =>
    users.find((u) => u.username.toLowerCase() === username.toLowerCase())?.avatar || '';

  const handleInputChange = (value: string) => {
    setDraft(value);
    if (!active) return;
    onTyping(Boolean(value.trim()));
    if (typingTimerRef.current) window.clearTimeout(typingTimerRef.current);
    typingTimerRef.current = window.setTimeout(() => onTyping(false), 1800);
  };

  const handleSubmit = async () => {
    const text = draft.trim();
    if (!text || !active || sending) return;
    setSending(true);
    setDraft('');
    if (typingTimerRef.current) window.clearTimeout(typingTimerRef.current);
    onTyping(false);
    try {
      await onSendText(text);
    } catch (err) {
      setDraft(text);
      onToast((err as Error).message);
    } finally {
      setSending(false);
      inputRef.current?.focus();
    }
  };

  const processFile = async (file: File, forceKind?: Exclude<MessageKind, 'text'>) => {
    if (!active) return;
    const isImg = forceKind === 'image' || file.type.startsWith('image/');
    const isVid = forceKind === 'video' || file.type.startsWith('video/');
    const kind: Exclude<MessageKind, 'text'> = isImg ? 'image' : isVid ? 'video' : 'file';
    if (!isImg && file.size > MAX_FILE_BYTES) {
      onToast('File too large (max 15 MB).');
      return;
    }
    setShowAttach(false);
    setUploading(file.name || kind);
    try {
      const blob = isImg ? await compressImage(file) : file;
      if (blob.size > MAX_FILE_BYTES) {
        onToast('File too large after compression (max 15 MB).');
        return;
      }
      const uploadName = isImg && blob.type === 'image/jpeg' && !file.name.toLowerCase().endsWith('.jpg')
        ? `${file.name.replace(/\.[^.]+$/, '') || 'photo'}.jpg`
        : file.name || kind;
      await onUploadFile(blob, kind, uploadName);
    } catch (err) {
      onToast((err as Error).message);
    } finally {
      setUploading(null);
    }
  };

  const startRecording = async () => {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      onToast('Voice recording is not supported in this browser.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      recStreamRef.current = stream;
      recChunksRef.current = [];
      const mime = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
        ? 'audio/webm;codecs=opus'
        : MediaRecorder.isTypeSupported('audio/webm')
          ? 'audio/webm'
          : '';
      const recorder = mime ? new MediaRecorder(stream, { mimeType: mime }) : new MediaRecorder(stream);
      recorderRef.current = recorder;
      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) recChunksRef.current.push(ev.data);
      };
      recorder.onstop = async () => {
        stream.getTracks().forEach((t) => t.stop());
        recStreamRef.current = null;
        if (recTimerRef.current) {
          window.clearInterval(recTimerRef.current);
          recTimerRef.current = null;
        }
        const chunks = recChunksRef.current;
        recChunksRef.current = [];
        setRecording(false);
        setRecSeconds(0);
        if (!chunks.length) return;
        const blob = new Blob(chunks, { type: recorder.mimeType || 'audio/webm' });
        if (blob.size < 200) return;
        setUploading('Voice message');
        try {
          await onUploadFile(blob, 'voice', `voice-${Date.now()}.webm`);
        } catch (err) {
          onToast((err as Error).message);
        } finally {
          setUploading(null);
        }
      };
      recorder.start();
      setRecording(true);
      setRecSeconds(0);
      recTimerRef.current = window.setInterval(() => setRecSeconds((s) => s + 1), 1000);
    } catch {
      onToast('Microphone permission was denied.');
    }
  };

  const stopRecording = (cancel = false) => {
    const rec = recorderRef.current;
    if (!rec || rec.state === 'inactive') return;
    if (cancel) recChunksRef.current = [];
    rec.stop();
  };

  const jumpToMessage = (id: string) => {
    const el = document.getElementById(`msg-${id}`);
    if (!el) return;
    el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    setFlashId(id);
    window.setTimeout(() => setFlashId((cur) => (cur === id ? null : cur)), 950);
  };

  if (!active) {
    return (
      <main className="flex-1 flex flex-col items-center justify-center bg-[#f0f2f5] dark:bg-[#222e35] border-l border-slate-200 dark:border-[#222d34] px-6 text-center relative">
        <button
          type="button"
          onClick={onBack}
          className="md:hidden absolute top-3 left-3 w-10 h-10 rounded-full grid place-items-center bg-white dark:bg-[#202c33] shadow"
          aria-label="Open chats"
        >
          <Menu className="w-5 h-5" />
        </button>
        <div className="mb-5">
          <BrandLogo size={76} />
        </div>
        <h2 className="text-2xl font-bold text-[#111b21] dark:text-[#e9edef] mb-2">
          Java Chat Web
        </h2>
        <p className="max-w-sm text-sm text-[#667781] dark:text-[#8696a0] leading-relaxed">
          Select a person or group to start real-time messaging with voice notes, photos, videos,
          documents, swipe-to-reply, and custom per-chat themes.
        </p>
      </main>
    );
  }

  const headerTitle = activeGroup ? activeGroup.name : activePeer?.username || active.target;
  const headerSubtitle = typingUsers.length
    ? activeGroup
      ? `${typingUsers[0]} is typing...`
      : 'typing...'
    : activeGroup
      ? `${activeGroup.members.length} members · ${activeGroup.members.join(', ')}`
      : activePeer?.online
        ? 'Online'
        : formatLastSeen(activePeer?.lastSeen || 0);

  const renderTicks = (msg: ChatMessage) => {
    if (msg.from.toLowerCase() !== me.username.toLowerCase() || msg.deleted) return null;
    if (msg.readAt > 0 && readReceipts) {
      return <CheckCheck className="w-3.5 h-3.5 text-[#53bdeb] inline-block" aria-label="Read" />;
    }
    if (msg.deliveredAt > 0) {
      return (
        <CheckCheck
          className="w-3.5 h-3.5 text-[#667781] dark:text-[#8696a0] inline-block"
          aria-label="Delivered"
        />
      );
    }
    return <Check className="w-3.5 h-3.5 text-[#667781] dark:text-[#8696a0] inline-block" aria-label="Sent" />;
  };

  let lastDay = '';

  return (
    <main
      data-chat-theme={theme}
      className="flex-1 flex flex-col min-w-0 h-full relative"
      onDragOver={(e) => {
        if (e.dataTransfer?.types?.includes('Files')) {
          e.preventDefault();
          setDragActive(true);
        }
      }}
      onDragLeave={(e) => {
        if (e.currentTarget === e.target) setDragActive(false);
      }}
      onDrop={(e) => {
        e.preventDefault();
        setDragActive(false);
        const file = e.dataTransfer?.files?.[0];
        if (file) void processFile(file);
      }}
    >
      {/* Drag Overlay */}
      {dragActive && (
        <div className="absolute inset-0 z-40 bg-[#00a884]/20 backdrop-blur-[2px] border-4 border-dashed border-[#00a884] grid place-items-center pointer-events-none">
          <div className="bg-white dark:bg-[#202c33] px-6 py-4 rounded-2xl shadow-xl font-bold text-[#008069] dark:text-[#00a884]">
            Drop image, video, or document to send
          </div>
        </div>
      )}

      {/* Header */}
      <header className="bg-[#f0f2f5] dark:bg-[#202c33] px-3 py-2 flex items-center gap-2.5 border-b border-slate-200 dark:border-[#222d34] shrink-0">
        <button
          type="button"
          onClick={onBack}
          className="md:hidden w-9 h-9 rounded-full grid place-items-center hover:bg-black/5 dark:hover:bg-white/10"
          aria-label="Back to chats"
        >
          <Menu className="w-5 h-5" />
        </button>

        <button
          type="button"
          onClick={() => {
            if (activePeer) onOpenProfile(activePeer.username);
          }}
          className="flex items-center gap-2.5 flex-1 min-w-0 text-left"
        >
          <Avatar
            name={headerTitle}
            src={activeGroup ? undefined : activePeer?.avatar}
            isGroup={Boolean(activeGroup)}
            size={40}
            online={activeGroup ? false : activePeer?.online}
          />
          <div className="min-w-0">
            <div className="font-bold text-[15px] leading-tight truncate">{headerTitle}</div>
            <div
              className={`text-xs truncate ${
                typingUsers.length
                  ? 'text-[#00a884] font-semibold'
                  : 'text-[#667781] dark:text-[#8696a0]'
              }`}
            >
              {headerSubtitle}
            </div>
          </div>
        </button>

        <button
          type="button"
          onClick={onOpenTheme}
          title="Change chat theme"
          className="w-9 h-9 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10"
        >
          <Palette className="w-[18px] h-[18px]" />
        </button>

        {activeGroup && activeGroup.createdBy.toLowerCase() === me.username.toLowerCase() && (
          <button
            type="button"
            onClick={() => {
              if (window.confirm(`Delete group "${activeGroup.name}" for all members?`)) {
                onDeleteGroup(activeGroup.id);
              }
            }}
            title="Delete group"
            className="px-2.5 py-1.5 rounded-lg text-xs font-semibold text-red-600 hover:bg-red-500/10 flex items-center gap-1"
          >
            <Trash2 className="w-3.5 h-3.5" />
            <span className="hidden sm:inline">Delete</span>
          </button>
        )}
      </header>

      {/* Messages */}
      <div
        ref={scrollRef}
        className="flex-1 overflow-y-auto px-3 sm:px-6 md:px-10 py-3 space-y-1.5 chat-wallpaper"
      >
        {messages.length === 0 ? (
          <div className="h-full grid place-items-center">
            <div className="bg-white/85 dark:bg-[#1f2c34]/90 text-[#54656f] dark:text-[#aebac1] text-xs px-4 py-2 rounded-full shadow-sm">
              Say hello to start chatting!
            </div>
          </div>
        ) : (
          messages.map((msg) => {
            const label = dayLabel(msg.createdAt);
            const showDivider = label !== lastDay;
            lastDay = label;
            const isOut = msg.from.toLowerCase() === me.username.toLowerCase();
            const isGroup = msg.convType === 'group';
            const media = msg.kind !== 'text' ? parseMedia(msg, DIRECT_API_URL) : null;
            const swiping = swipeState?.id === msg.id ? swipeState.dx : 0;
            const showMenu = menuMsgId === msg.id;

            return (
              <div key={msg.id}>
                {showDivider && (
                  <div className="flex justify-center my-2.5">
                    <span className="px-3 py-1 rounded-lg text-[11px] font-semibold bg-white/90 dark:bg-[#1f2c34]/90 text-[#54656f] dark:text-[#aebac1] shadow-sm">
                      {label}
                    </span>
                  </div>
                )}

                <div
                  id={`msg-${msg.id}`}
                  className={`flex items-end gap-1.5 ${isOut ? 'justify-end' : 'justify-start'} animate-msg-in`}
                >
                  {!isOut && isGroup && (
                    <button
                      type="button"
                      onClick={() => onOpenProfile(msg.from)}
                      className="shrink-0 mb-0.5"
                    >
                      <Avatar name={msg.from} src={userAvatar(msg.from)} size={28} />
                    </button>
                  )}

                  <div
                    className={`relative group max-w-[82%] sm:max-w-[70%] lg:max-w-[60%] rounded-xl px-2.5 pt-1.5 pb-1 shadow-sm transition-transform ${
                      isOut ? 'rounded-tr-sm' : 'rounded-tl-sm'
                    } ${flashId === msg.id ? 'animate-flash' : ''}`}
                    style={{
                      backgroundColor: isOut ? 'var(--bubble-out)' : 'var(--bubble-in)',
                      color: isOut ? 'var(--bubble-out-text)' : 'var(--bubble-in-text)',
                      transform: swiping ? `translateX(${swiping}px)` : undefined,
                    }}
                    onDoubleClick={() => {
                      if (!msg.deleted) {
                        onSetReply({
                          id: msg.id,
                          sender: msg.from,
                          preview: messagePreview(msg),
                        });
                        inputRef.current?.focus();
                      }
                    }}
                    onTouchStart={(e) => {
                      if (msg.deleted) return;
                      const t = e.touches[0];
                      swipeStartRef.current = { id: msg.id, x: t.clientX, y: t.clientY, locked: null };
                    }}
                    onTouchMove={(e) => {
                      const st = swipeStartRef.current;
                      if (!st || st.id !== msg.id) return;
                      const t = e.touches[0];
                      const dx = t.clientX - st.x;
                      const dy = t.clientY - st.y;
                      if (st.locked === null && (Math.abs(dx) > 8 || Math.abs(dy) > 8)) {
                        st.locked = Math.abs(dx) > Math.abs(dy);
                      }
                      if (st.locked && dx > 0) {
                        setSwipeState({ id: msg.id, dx: Math.min(68, dx) });
                      }
                    }}
                    onTouchEnd={() => {
                      const st = swipeStartRef.current;
                      if (st && st.id === msg.id && swipeState && swipeState.id === msg.id && swipeState.dx >= 48) {
                        onSetReply({
                          id: msg.id,
                          sender: msg.from,
                          preview: messagePreview(msg),
                        });
                        inputRef.current?.focus();
                      }
                      swipeStartRef.current = null;
                      setSwipeState(null);
                    }}
                  >
                    {/* Menu trigger */}
                    {!msg.deleted && (
                      <button
                        type="button"
                        data-popover
                        onClick={(e) => {
                          e.stopPropagation();
                          setMenuMsgId(showMenu ? null : msg.id);
                        }}
                        className="absolute top-1 right-1 w-6 h-6 rounded-full grid place-items-center bg-black/5 dark:bg-white/10 opacity-0 group-hover:opacity-100 focus:opacity-100 transition"
                        aria-label="Message actions"
                      >
                        <ChevronDown className="w-3.5 h-3.5" />
                      </button>
                    )}

                    {/* Context dropdown */}
                    {showMenu && (
                      <div
                        data-popover
                        className={`absolute top-7 z-20 min-w-[148px] bg-white dark:bg-[#233138] text-[#111b21] dark:text-[#e9edef] rounded-xl shadow-xl border border-slate-200 dark:border-slate-700 py-1 text-[13px] ${
                          isOut ? 'right-0' : 'left-0'
                        }`}
                      >
                        <button
                          type="button"
                          onClick={() => {
                            onSetReply({
                              id: msg.id,
                              sender: msg.from,
                              preview: messagePreview(msg),
                            });
                            setMenuMsgId(null);
                            inputRef.current?.focus();
                          }}
                          className="w-full px-3 py-1.5 text-left hover:bg-[#f5f6f6] dark:hover:bg-[#182229]"
                        >
                          Reply
                        </button>
                        {msg.kind === 'text' && (
                          <button
                            type="button"
                            onClick={() => {
                              onCopyText(msg.text);
                              setMenuMsgId(null);
                            }}
                            className="w-full px-3 py-1.5 text-left hover:bg-[#f5f6f6] dark:hover:bg-[#182229]"
                          >
                            Copy
                          </button>
                        )}
                        {media?.url && (
                          <a
                            href={media.url}
                            download={media.name}
                            onClick={() => setMenuMsgId(null)}
                            className="block w-full px-3 py-1.5 text-left hover:bg-[#f5f6f6] dark:hover:bg-[#182229]"
                          >
                            Download
                          </a>
                        )}
                        <button
                          type="button"
                          onClick={() => {
                            onForwardMessage(msg);
                            setMenuMsgId(null);
                          }}
                          className="w-full px-3 py-1.5 text-left hover:bg-[#f5f6f6] dark:hover:bg-[#182229]"
                        >
                          Forward
                        </button>
                        {isOut && msg.kind === 'text' && (
                          <button
                            type="button"
                            onClick={() => {
                              onSetEditing(msg);
                              setMenuMsgId(null);
                            }}
                            className="w-full px-3 py-1.5 text-left hover:bg-[#f5f6f6] dark:hover:bg-[#182229]"
                          >
                            Edit
                          </button>
                        )}
                        {isOut && (
                          <button
                            type="button"
                            onClick={() => {
                              setMenuMsgId(null);
                              void onDeleteMessage(msg.id);
                            }}
                            className="w-full px-3 py-1.5 text-left text-red-600 hover:bg-red-500/10"
                          >
                            Delete
                          </button>
                        )}
                      </div>
                    )}

                    {/* Sender name in group */}
                    {!isOut && isGroup && (
                      <div className="text-[11.5px] font-bold text-[#008069] dark:text-[#00a884] mb-0.5 pr-6">
                        {msg.from}
                      </div>
                    )}

                    {/* Quoted reply */}
                    {!msg.deleted && msg.replyToId && (
                      <button
                        type="button"
                        onClick={() => jumpToMessage(msg.replyToId)}
                        className="w-full text-left mb-1.5 px-2 py-1 rounded-md bg-black/5 dark:bg-white/10 border-l-[3px] border-[var(--chat-accent)]"
                      >
                        <div className="text-[11px] font-bold text-[var(--chat-accent)] truncate">
                          {msg.replySender || 'Message'}
                        </div>
                        <div className="text-[11.5px] opacity-80 truncate">{msg.replyPreview}</div>
                      </button>
                    )}

                    {/* Content */}
                    {msg.deleted ? (
                      <div className="text-[13.5px] italic opacity-60 pr-2">
                        This message was deleted
                      </div>
                    ) : msg.kind === 'image' && media ? (
                      <button
                        type="button"
                        onClick={() => onOpenImage(media.url, media.name)}
                        className="block rounded-lg overflow-hidden mb-1"
                      >
                        <img
                          src={media.url}
                          alt={media.name}
                          loading="lazy"
                          className="max-h-72 max-w-full object-cover rounded-lg"
                        />
                      </button>
                    ) : msg.kind === 'video' && media ? (
                      <video
                        controls
                        preload="metadata"
                        src={media.url}
                        className="max-h-72 max-w-full rounded-lg mb-1 bg-black"
                      />
                    ) : msg.kind === 'voice' && media ? (
                      <div className="flex items-center gap-2 py-0.5 pr-5">
                        <audio controls preload="metadata" src={media.url} className="h-9 max-w-[230px]" />
                      </div>
                    ) : msg.kind === 'file' && media ? (
                      <a
                        href={media.url}
                        download={media.name}
                        className="flex items-center gap-2.5 p-2 rounded-lg bg-black/5 dark:bg-white/10 hover:bg-black/10 transition mb-0.5 pr-6"
                      >
                        <div className="w-9 h-9 rounded-lg bg-[#00a884]/20 text-[#008069] dark:text-[#00a884] grid place-items-center shrink-0">
                          <FileText className="w-5 h-5" />
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="text-[13px] font-semibold truncate">{media.name}</div>
                          {media.size > 0 && (
                            <div className="text-[11px] opacity-70">{formatBytes(media.size)}</div>
                          )}
                        </div>
                        <Download className="w-4 h-4 shrink-0 opacity-70" />
                      </a>
                    ) : (
                      <div className="text-[14.2px] leading-snug whitespace-pre-wrap break-words pr-6">
                        {msg.text}
                      </div>
                    )}

                    {/* Meta row */}
                    <div
                      className="flex items-center justify-end gap-1 mt-0.5 text-[10.5px] opacity-65 select-none"
                      title={formatFullDateTime(msg.createdAt)}
                    >
                      {msg.edited && !msg.deleted && <span className="italic">edited</span>}
                      <span>{formatTime(msg.createdAt)}</span>
                      {renderTicks(msg)}
                    </div>
                  </div>
                </div>
              </div>
            );
          })
        )}

        {/* Typing indicator bubble */}
        {typingUsers.length > 0 && (
          <div className="flex justify-start pt-1">
            <div className="bg-white dark:bg-[#202c33] rounded-xl rounded-tl-sm px-3.5 py-2.5 shadow-sm flex items-center gap-1">
              <span className="w-1.5 h-1.5 rounded-full bg-[#667781] animate-bounce [animation-delay:-0.2s]" />
              <span className="w-1.5 h-1.5 rounded-full bg-[#667781] animate-bounce [animation-delay:-0.1s]" />
              <span className="w-1.5 h-1.5 rounded-full bg-[#667781] animate-bounce" />
            </div>
          </div>
        )}
      </div>

      {/* Upload banner */}
      {uploading && (
        <div className="px-4 py-1.5 bg-[#00a884]/15 text-[#008069] dark:text-[#00a884] text-xs font-semibold flex items-center gap-2 shrink-0">
          <span className="w-3.5 h-3.5 border-2 border-current border-t-transparent rounded-full animate-spin" />
          Sending {uploading}...
        </div>
      )}

      {/* Reply / Edit Banner */}
      {(replyDraft || editingMsg) && (
        <div className="px-3 py-2 bg-[#f0f2f5] dark:bg-[#202c33] border-t border-slate-200 dark:border-[#222d34] flex items-center gap-2.5 shrink-0">
          <CornerUpLeft className="w-4 h-4 text-[var(--chat-accent)] shrink-0" />
          <div className="flex-1 min-w-0 border-l-[3px] border-[var(--chat-accent)] pl-2">
            <div className="text-[11.5px] font-bold text-[var(--chat-accent)] truncate">
              {editingMsg ? 'Editing message' : `Replying to ${replyDraft?.sender}`}
            </div>
            <div className="text-xs text-[#667781] dark:text-[#8696a0] truncate">
              {editingMsg ? editingMsg.text : replyDraft?.preview}
            </div>
          </div>
          <button
            type="button"
            onClick={() => {
              onSetReply(null);
              if (editingMsg) {
                onSetEditing(null);
                setDraft('');
              }
            }}
            className="p-1.5 rounded-full hover:bg-black/5 dark:hover:bg-white/10"
            aria-label="Cancel"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Composer */}
      <div className="bg-[#f0f2f5] dark:bg-[#202c33] px-2.5 py-2 flex items-end gap-2 relative shrink-0 border-t border-slate-200 dark:border-[#222d34]">
        {/* Hidden file inputs */}
        <input
          ref={imgInputRef}
          type="file"
          accept="image/*"
          className="hidden"
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) void processFile(f, 'image');
          }}
        />
        <input
          ref={vidInputRef}
          type="file"
          accept="video/*"
          className="hidden"
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) void processFile(f, 'video');
          }}
        />
        <input
          ref={docInputRef}
          type="file"
          className="hidden"
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) void processFile(f, 'file');
          }}
        />

        {/* Emoji picker popover */}
        {showEmoji && (
          <div
            data-popover
            className="absolute bottom-14 left-2 z-30 w-72 max-h-56 overflow-y-auto bg-white dark:bg-[#233138] rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 p-2 grid grid-cols-8 gap-0.5"
          >
            {EMOJIS.map((emoji) => (
              <button
                key={emoji}
                type="button"
                onClick={() => {
                  handleInputChange(draft + emoji);
                  inputRef.current?.focus();
                }}
                className="w-8 h-8 text-xl rounded-lg hover:bg-black/5 dark:hover:bg-white/10 grid place-items-center"
              >
                {emoji}
              </button>
            ))}
          </div>
        )}

        {/* Attach menu popover */}
        {showAttach && (
          <div
            data-popover
            className="absolute bottom-14 left-12 z-30 bg-white dark:bg-[#233138] rounded-2xl shadow-2xl border border-slate-200 dark:border-slate-700 p-2 w-48 space-y-1"
          >
            <button
              type="button"
              onClick={() => imgInputRef.current?.click()}
              className="w-full flex items-center gap-3 px-3 py-2 rounded-xl hover:bg-[#f5f6f6] dark:hover:bg-[#182229] text-sm font-medium"
            >
              <span className="w-8 h-8 rounded-full bg-violet-500/15 text-violet-600 grid place-items-center">
                <ImageIcon className="w-4 h-4" />
              </span>
              Photo
            </button>
            <button
              type="button"
              onClick={() => vidInputRef.current?.click()}
              className="w-full flex items-center gap-3 px-3 py-2 rounded-xl hover:bg-[#f5f6f6] dark:hover:bg-[#182229] text-sm font-medium"
            >
              <span className="w-8 h-8 rounded-full bg-rose-500/15 text-rose-600 grid place-items-center">
                <Film className="w-4 h-4" />
              </span>
              Video
            </button>
            <button
              type="button"
              onClick={() => docInputRef.current?.click()}
              className="w-full flex items-center gap-3 px-3 py-2 rounded-xl hover:bg-[#f5f6f6] dark:hover:bg-[#182229] text-sm font-medium"
            >
              <span className="w-8 h-8 rounded-full bg-sky-500/15 text-sky-600 grid place-items-center">
                <FileText className="w-4 h-4" />
              </span>
              Document
            </button>
          </div>
        )}

        {recording ? (
          <div className="flex-1 flex items-center justify-between bg-white dark:bg-[#2a3942] rounded-full px-4 py-2 shadow-sm">
            <div className="flex items-center gap-2 text-red-600 font-semibold text-sm">
              <span className="w-2.5 h-2.5 rounded-full bg-red-600 animate-pulse" />
              <span>
                Recording {Math.floor(recSeconds / 60)}:{String(recSeconds % 60).padStart(2, '0')}
              </span>
            </div>
            <button
              type="button"
              onClick={() => stopRecording(true)}
              className="text-xs font-semibold text-[#667781] hover:text-red-500"
            >
              Cancel
            </button>
          </div>
        ) : (
          <div className="flex-1 flex items-end bg-white dark:bg-[#2a3942] rounded-2xl px-1.5 py-1 shadow-sm min-h-[42px]">
            <button
              type="button"
              data-popover
              onClick={(e) => {
                e.stopPropagation();
                setShowAttach(false);
                setShowEmoji((v) => !v);
              }}
              className="w-8 h-8 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10 shrink-0 mb-0.5"
              title="Emoji"
            >
              <Smile className="w-5 h-5" />
            </button>
            <button
              type="button"
              data-popover
              onClick={(e) => {
                e.stopPropagation();
                setShowEmoji(false);
                setShowAttach((v) => !v);
              }}
              className="w-8 h-8 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10 shrink-0 mb-0.5"
              title="Attach file"
            >
              <Paperclip className="w-5 h-5" />
            </button>
            <textarea
              ref={inputRef}
              rows={1}
              value={draft}
              onChange={(e) => handleInputChange(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.shiftKey) {
                  e.preventDefault();
                  void handleSubmit();
                }
              }}
              onPaste={(e) => {
                const file = e.clipboardData?.files?.[0];
                if (file) {
                  e.preventDefault();
                  void processFile(file);
                }
              }}
              placeholder={editingMsg ? 'Edit message...' : 'Type a message'}
              className="flex-1 bg-transparent outline-none resize-none text-[14.5px] leading-5 px-2 py-1.5 max-h-28 text-[#111b21] dark:text-[#e9edef] placeholder:text-[#667781]"
            />
          </div>
        )}

        {/* Dynamic circular Send / Mic button */}
        <button
          type="button"
          onClick={() => {
            if (recording) stopRecording(false);
            else if (draft.trim() || editingMsg) void handleSubmit();
            else void startRecording();
          }}
          disabled={sending}
          title={recording ? 'Stop & send voice note' : draft.trim() ? 'Send' : 'Record voice message'}
          className={`w-[42px] h-[42px] rounded-full grid place-items-center text-white shrink-0 shadow transition ${
            recording
              ? 'bg-red-600 hover:bg-red-700'
              : 'bg-[#00a884] hover:bg-[#008069]'
          }`}
        >
          {recording ? (
            <Square className="w-4 h-4 fill-white" />
          ) : draft.trim() || editingMsg ? (
            <Send className="w-[18px] h-[18px] ml-0.5" />
          ) : (
            <Mic className="w-5 h-5" />
          )}
        </button>
      </div>
    </main>
  );
}
