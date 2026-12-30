import { useCallback, useEffect, useRef, useState } from 'react';
import { X } from 'lucide-react';
import { ApiError, api } from './api';
import { BrandLogo } from './components/Avatar';
import { AuthPage } from './components/AuthPage';
import { ChatPane } from './components/ChatPane';
import {
  CreateGroupModal,
  ForwardModal,
  ProfileModal,
  SettingsModal,
  ThemeModal,
} from './components/Modals';
import { Sidebar } from './components/Sidebar';
import type {
  ActiveChat,
  AuthUser,
  ChatMessage,
  ChatThemeId,
  GroupInfo,
  MessageKind,
  ReplyDraft,
  UserPrefs,
  UserProfile,
} from './types';
import { dmKey, groupKey, loadPrefs, playChime, savePrefs } from './utils';

type SseEvent =
  | { type: 'users'; users: string[]; lastSeen: Record<string, number> }
  | { type: 'message'; message: ChatMessage }
  | { type: 'message_edit'; message: ChatMessage }
  | { type: 'message_delete'; message: ChatMessage }
  | { type: 'typing'; convKey: string; from: string; typing: boolean }
  | { type: 'receipt'; convKey: string; reader: string; status: 'delivered' | 'read'; timestamp: number }
  | { type: 'group_update'; group: GroupInfo }
  | { type: 'group_delete'; groupId: number }
  | { type: 'avatar'; username: string; avatar: string }
  | { type: 'user_registered'; username: string }
  | { type: 'system'; text: string };

function convKeyFor(me: string, chat: ActiveChat): string {
  return chat.type === 'group' ? groupKey(chat.target) : dmKey(me, chat.target);
}

export default function App() {
  const [checkingAuth, setCheckingAuth] = useState(true);
  const [me, setMe] = useState<AuthUser | null>(null);
  const [prefs, setPrefs] = useState<UserPrefs>(() => {
    const p = loadPrefs();
    document.documentElement.classList.toggle('dark', p.darkMode);
    return p;
  });

  const [connected, setConnected] = useState(false);
  const [users, setUsers] = useState<UserProfile[]>([]);
  const [groups, setGroups] = useState<GroupInfo[]>([]);
  const [messagesByKey, setMessagesByKey] = useState<Record<string, ChatMessage[]>>({});
  const [chatThemes, setChatThemes] = useState<Record<string, ChatThemeId>>({});
  const [unread, setUnread] = useState<Record<string, number>>({});
  const [typingMap, setTypingMap] = useState<Record<string, string[]>>({});
  const [active, setActive] = useState<ActiveChat | null>(null);
  const [search, setSearch] = useState('');
  const [sidebarOpen, setSidebarOpen] = useState(true);

  const [replyDraft, setReplyDraft] = useState<ReplyDraft | null>(null);
  const [editingMsg, setEditingMsg] = useState<ChatMessage | null>(null);

  const [showNewGroup, setShowNewGroup] = useState(false);
  const [showSettings, setShowSettings] = useState(false);
  const [showTheme, setShowTheme] = useState(false);
  const [profileUser, setProfileUser] = useState<string | null>(null);
  const [forwardMsg, setForwardMsg] = useState<ChatMessage | null>(null);
  const [lightbox, setLightbox] = useState<{ url: string; name: string } | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const esRef = useRef<EventSource | null>(null);
  const reconnectTimerRef = useRef<number | null>(null);
  const activeRef = useRef<ActiveChat | null>(null);
  const meRef = useRef<AuthUser | null>(null);
  const prefsRef = useRef<UserPrefs>(prefs);
  const toastTimerRef = useRef<number | null>(null);

  activeRef.current = active;
  meRef.current = me;
  prefsRef.current = prefs;

  const showToast = useCallback((text: string) => {
    setToast(text);
    if (toastTimerRef.current) window.clearTimeout(toastTimerRef.current);
    toastTimerRef.current = window.setTimeout(() => setToast(null), 3200);
  }, []);

  const disconnectEvents = useCallback(() => {
    if (reconnectTimerRef.current) {
      window.clearTimeout(reconnectTimerRef.current);
      reconnectTimerRef.current = null;
    }
    if (esRef.current) {
      esRef.current.close();
      esRef.current = null;
    }
    setConnected(false);
  }, []);

  const resetAllState = useCallback(() => {
    disconnectEvents();
    setMe(null);
    setUsers([]);
    setGroups([]);
    setMessagesByKey({});
    setChatThemes({});
    setUnread({});
    setTypingMap({});
    setActive(null);
    setSearch('');
    setReplyDraft(null);
    setEditingMsg(null);
    setShowNewGroup(false);
    setShowSettings(false);
    setShowTheme(false);
    setProfileUser(null);
    setForwardMsg(null);
    setLightbox(null);
    setSidebarOpen(true);
  }, [disconnectEvents]);

  const upsertMessage = useCallback((msg: ChatMessage) => {
    setMessagesByKey((prev) => {
      const list = prev[msg.convKey] || [];
      const idx = list.findIndex((m) => m.id === msg.id);
      if (idx >= 0) {
        const next = list.slice();
        next[idx] = msg;
        return { ...prev, [msg.convKey]: next };
      }
      return { ...prev, [msg.convKey]: [...list, msg] };
    });
  }, []);

  const loadBootstrap = useCallback(async () => {
    const data = await api.bootstrap();
    setUsers(data.users);
    setGroups(data.groups);
    setChatThemes(data.chatThemes || {});
  }, []);

  const connectEvents = useCallback(
    (expectedUsername: string) => {
      disconnectEvents();
      const es = new EventSource(api.eventsUrl(), { withCredentials: true });
      esRef.current = es;

      es.onopen = () => {
        if (meRef.current?.username !== expectedUsername) {
          es.close();
          return;
        }
        setConnected(true);
      };

      es.onmessage = (ev) => {
        const currentUser = meRef.current;
        if (!currentUser || currentUser.username !== expectedUsername) {
          es.close();
          return;
        }
        let payload: SseEvent;
        try {
          payload = JSON.parse(ev.data) as SseEvent;
        } catch {
          return;
        }

        if (payload.type === 'users') {
          const onlineLower = new Set(payload.users.map((u) => u.toLowerCase()));
          const lsLower: Record<string, number> = {};
          Object.entries(payload.lastSeen || {}).forEach(([k, v]) => {
            lsLower[k.toLowerCase()] = v;
          });
          setUsers((prev) => {
            const seen = new Set(prev.map((u) => u.username.toLowerCase()));
            const updated = prev.map((u) => {
              const lower = u.username.toLowerCase();
              return {
                ...u,
                online: onlineLower.has(lower),
                lastSeen: lsLower[lower] || u.lastSeen,
              };
            });
            payload.users.forEach((name) => {
              if (!seen.has(name.toLowerCase())) {
                updated.push({
                  username: name,
                  avatar: '',
                  online: true,
                  lastSeen: lsLower[name.toLowerCase()] || Date.now(),
                });
              }
            });
            return updated;
          });
        } else if (payload.type === 'user_registered') {
          setUsers((prev) => {
            if (prev.some((u) => u.username.toLowerCase() === payload.username.toLowerCase())) {
              return prev;
            }
            return [...prev, { username: payload.username, avatar: '', online: false, lastSeen: Date.now() }];
          });
        } else if (payload.type === 'avatar') {
          setUsers((prev) =>
            prev.map((u) =>
              u.username.toLowerCase() === payload.username.toLowerCase()
                ? { ...u, avatar: payload.avatar }
                : u
            )
          );
        } else if (payload.type === 'group_update') {
          setGroups((prev) => {
            const idx = prev.findIndex((g) => g.id === payload.group.id);
            if (idx >= 0) {
              const next = prev.slice();
              next[idx] = payload.group;
              return next;
            }
            return [...prev, payload.group];
          });
        } else if (payload.type === 'group_delete') {
          setGroups((prev) => prev.filter((g) => g.id !== payload.groupId));
          const key = groupKey(payload.groupId);
          setUnread((prev) => {
            const next = { ...prev };
            delete next[key];
            return next;
          });
          if (activeRef.current?.type === 'group' && activeRef.current.target === String(payload.groupId)) {
            setActive(null);
            setSidebarOpen(true);
            showToast('This group was deleted.');
          }
        } else if (payload.type === 'message') {
          const msg = payload.message;
          upsertMessage(msg);
          const curActive = activeRef.current;
          const activeKey = curActive ? convKeyFor(currentUser.username, curActive) : '';
          const isFromMe = msg.from.toLowerCase() === currentUser.username.toLowerCase();
          if (msg.convKey === activeKey) {
            if (!isFromMe && prefsRef.current.readReceipts && document.visibilityState === 'visible') {
              void api.markRead(curActive!.type, curActive!.target);
            }
          } else if (!isFromMe) {
            setUnread((prev) => ({ ...prev, [msg.convKey]: (prev[msg.convKey] || 0) + 1 }));
            playChime(prefsRef.current.sound);
          }
        } else if (payload.type === 'message_edit' || payload.type === 'message_delete') {
          upsertMessage(payload.message);
        } else if (payload.type === 'typing') {
          setTypingMap((prev) => {
            const list = (prev[payload.convKey] || []).filter(
              (u) => u.toLowerCase() !== payload.from.toLowerCase()
            );
            if (payload.typing) list.push(payload.from);
            return { ...prev, [payload.convKey]: list };
          });
        } else if (payload.type === 'receipt') {
          setMessagesByKey((prev) => {
            const list = prev[payload.convKey];
            if (!list) return prev;
            const next = list.map((m) => {
              if (m.from.toLowerCase() === payload.reader.toLowerCase()) return m;
              if (payload.status === 'read' && m.readAt === 0 && m.createdAt <= payload.timestamp) {
                return { ...m, deliveredAt: m.deliveredAt || payload.timestamp, readAt: payload.timestamp };
              }
              if (payload.status === 'delivered' && m.deliveredAt === 0 && m.createdAt <= payload.timestamp) {
                return { ...m, deliveredAt: payload.timestamp };
              }
              return m;
            });
            return { ...prev, [payload.convKey]: next };
          });
        }
      };

      es.onerror = () => {
        setConnected(false);
        es.close();
        if (esRef.current !== es) return;
        if (!meRef.current || meRef.current.username !== expectedUsername) return;
        if (reconnectTimerRef.current) window.clearTimeout(reconnectTimerRef.current);
        reconnectTimerRef.current = window.setTimeout(async () => {
          try {
            await api.me();
            if (meRef.current?.username === expectedUsername) {
              await loadBootstrap();
              connectEvents(expectedUsername);
            }
          } catch (err) {
            if (err instanceof ApiError && err.status === 401) {
              resetAllState();
              showToast('Session expired. Please sign in again.');
            } else {
              connectEvents(expectedUsername);
            }
          }
        }, 2500);
      };
    },
    [disconnectEvents, loadBootstrap, resetAllState, showToast, upsertMessage]
  );

  const enterAuthenticated = useCallback(
    async (user: AuthUser) => {
      setMe(user);
      meRef.current = user;
      await loadBootstrap();
      connectEvents(user.username);
    },
    [connectEvents, loadBootstrap]
  );

  // Restore persistent HttpOnly session on initial load
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const user = await api.me();
        if (!cancelled) await enterAuthenticated(user);
      } catch {
        if (!cancelled) setMe(null);
      } finally {
        if (!cancelled) setCheckingAuth(false);
      }
    })();
    return () => {
      cancelled = true;
      disconnectEvents();
    };
  }, [disconnectEvents, enterAuthenticated]);

  // Mark active conversation read when user switches back to this tab
  useEffect(() => {
    const onVisible = () => {
      if (document.visibilityState === 'visible' && activeRef.current && prefsRef.current.readReceipts) {
        void api.markRead(activeRef.current.type, activeRef.current.target);
      }
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => document.removeEventListener('visibilitychange', onVisible);
  }, []);

  const selectChat = async (chat: ActiveChat) => {
    if (!me) return;
    setActive(chat);
    setReplyDraft(null);
    setEditingMsg(null);
    setSidebarOpen(false);
    const key = convKeyFor(me.username, chat);
    setUnread((prev) => ({ ...prev, [key]: 0 }));
    try {
      const { messages } = await api.messages(chat.type, chat.target);
      setMessagesByKey((prev) => ({ ...prev, [key]: messages }));
      if (prefs.readReceipts) {
        void api.markRead(chat.type, chat.target);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        resetAllState();
      } else {
        showToast((err as Error).message);
      }
    }
  };

  const handleLogout = async () => {
    try {
      await api.logout();
    } finally {
      resetAllState();
    }
  };

  const handleSendText = async (text: string) => {
    if (!active || !me) return;
    if (editingMsg) {
      const { message } = await api.editMessage(editingMsg.id, text);
      upsertMessage(message);
      setEditingMsg(null);
      return;
    }
    const { message } = await api.sendText(active.type, active.target, text, replyDraft);
    upsertMessage(message);
    setReplyDraft(null);
  };

  const handleUploadFile = async (blob: Blob, kind: Exclude<MessageKind, 'text'>, name: string) => {
    if (!active) return;
    const { message } = await api.uploadBinary(blob, active.type, active.target, kind, name, replyDraft);
    upsertMessage(message);
    setReplyDraft(null);
  };

  const handleDeleteMessage = async (id: string) => {
    if (!window.confirm('Delete this message for everyone?')) return;
    try {
      const { message } = await api.deleteMessage(id);
      upsertMessage(message);
    } catch (err) {
      showToast((err as Error).message);
    }
  };

  const handleCopyText = (text: string) => {
    if (navigator.clipboard?.writeText) {
      void navigator.clipboard.writeText(text).then(() => showToast('Copied to clipboard'));
    } else {
      showToast('Could not copy in this browser.');
    }
  };

  const handleUpdatePrefs = (next: UserPrefs) => {
    setPrefs(next);
    savePrefs(next);
  };

  const handleUploadAvatar = async (dataUrl: string) => {
    await api.updateAvatar(dataUrl);
    if (!me) return;
    setUsers((prev) =>
      prev.map((u) => (u.username.toLowerCase() === me.username.toLowerCase() ? { ...u, avatar: dataUrl } : u))
    );
  };

  if (checkingAuth) {
    return (
      <div className="h-full grid place-items-center bg-[#f0f2f5] dark:bg-[#0b141a]">
        <div className="flex flex-col items-center gap-3">
          <BrandLogo size={60} />
          <div className="w-6 h-6 border-2 border-[#00a884] border-t-transparent rounded-full animate-spin" />
        </div>
      </div>
    );
  }

  if (!me) {
    return (
      <AuthPage
        onAuthenticated={(user) => {
          void enterAuthenticated(user).catch((err) => {
            showToast((err as Error).message || 'Could not load chat data.');
            resetAllState();
          });
        }}
      />
    );
  }

  const activeKey = active ? convKeyFor(me.username, active) : '';
  const activeMessages = activeKey ? messagesByKey[activeKey] || [] : [];
  const activeTyping = activeKey ? typingMap[activeKey] || [] : [];
  const activeTheme: ChatThemeId = (activeKey && chatThemes[activeKey]) || 'classic';
  const myProfile = users.find((u) => u.username.toLowerCase() === me.username.toLowerCase());
  const modalProfile = profileUser
    ? users.find((u) => u.username.toLowerCase() === profileUser.toLowerCase()) || {
        username: profileUser,
        avatar: '',
        online: false,
        lastSeen: 0,
      }
    : null;

  return (
    <div className="h-full flex overflow-hidden bg-[#eae6df] dark:bg-[#0b141a] text-[#111b21] dark:text-[#e9edef]">
      <Sidebar
        me={me}
        myAvatar={myProfile?.avatar || ''}
        connected={connected}
        users={users}
        groups={groups}
        active={active}
        unread={unread}
        typingMap={typingMap}
        search={search}
        open={sidebarOpen}
        onSearch={setSearch}
        onSelect={(chat) => void selectChat(chat)}
        onOpenNewGroup={() => setShowNewGroup(true)}
        onOpenSettings={() => setShowSettings(true)}
        onOpenProfile={(username) => setProfileUser(username)}
        onLogout={() => void handleLogout()}
      />

      <ChatPane
        me={me}
        active={active}
        users={users}
        groups={groups}
        messages={activeMessages}
        typingUsers={activeTyping}
        theme={activeTheme}
        replyDraft={replyDraft}
        editingMsg={editingMsg}
        readReceipts={prefs.readReceipts}
        onBack={() => setSidebarOpen(true)}
        onOpenTheme={() => setShowTheme(true)}
        onOpenProfile={(username) => setProfileUser(username)}
        onDeleteGroup={(gid) => {
          void api
            .deleteGroup(String(gid))
            .then(() => {
              setGroups((prev) => prev.filter((g) => g.id !== gid));
              setActive(null);
              setSidebarOpen(true);
              showToast('Group deleted.');
            })
            .catch((err) => showToast((err as Error).message));
        }}
        onSendText={handleSendText}
        onUploadFile={handleUploadFile}
        onTyping={(typing) => {
          if (active) void api.sendTyping(active.type, active.target, typing);
        }}
        onSetReply={setReplyDraft}
        onSetEditing={setEditingMsg}
        onDeleteMessage={handleDeleteMessage}
        onForwardMessage={(msg) => setForwardMsg(msg)}
        onCopyText={handleCopyText}
        onOpenImage={(url, name) => setLightbox({ url, name })}
        onToast={showToast}
      />

      {showNewGroup && (
        <CreateGroupModal
          users={users}
          myUsername={me.username}
          onCreate={async (name, members) => {
            const { group } = await api.createGroup(name, members);
            setGroups((prev) => (prev.some((g) => g.id === group.id) ? prev : [...prev, group]));
            await selectChat({ type: 'group', target: String(group.id) });
            showToast(`Created group "${group.name}"`);
          }}
          onClose={() => setShowNewGroup(false)}
        />
      )}

      {showSettings && (
        <SettingsModal
          me={me}
          myAvatar={myProfile?.avatar || ''}
          prefs={prefs}
          onSaveProfile={async (displayName) => {
            const updated = await api.updateProfile(displayName);
            setMe(updated);
          }}
          onChangePassword={async (cur, next) => {
            await api.changePassword(cur, next);
          }}
          onUploadAvatar={handleUploadAvatar}
          onUpdatePrefs={handleUpdatePrefs}
          onClose={() => setShowSettings(false)}
        />
      )}

      {showTheme && active && (
        <ThemeModal
          current={activeTheme}
          onSelect={(themeId) => {
            setChatThemes((prev) => ({ ...prev, [activeKey]: themeId }));
            void api.setChatTheme(active.type, active.target, themeId).catch(() => {});
          }}
          onClose={() => setShowTheme(false)}
        />
      )}

      {modalProfile && (
        <ProfileModal
          user={modalProfile}
          isSelf={modalProfile.username.toLowerCase() === me.username.toLowerCase()}
          onUploadAvatar={handleUploadAvatar}
          onClose={() => setProfileUser(null)}
        />
      )}

      {forwardMsg && (
        <ForwardModal
          msg={forwardMsg}
          users={users}
          groups={groups}
          myUsername={me.username}
          onForward={(type, target, label) => {
            void api
              .forward(type, target, forwardMsg.kind, forwardMsg.text)
              .then(({ message }) => {
                upsertMessage(message);
                showToast(`Forwarded to ${label}`);
              })
              .catch((err) => showToast((err as Error).message));
          }}
          onCopy={() => handleCopyText(forwardMsg.text)}
          onClose={() => setForwardMsg(null)}
        />
      )}

      {lightbox && (
        <div
          className="fixed inset-0 z-50 bg-black/90 flex items-center justify-center p-4"
          onClick={() => setLightbox(null)}
        >
          <button
            type="button"
            onClick={() => setLightbox(null)}
            className="absolute top-4 right-4 w-10 h-10 rounded-full bg-white/15 text-white grid place-items-center hover:bg-white/25"
            aria-label="Close image"
          >
            <X className="w-5 h-5" />
          </button>
          <img
            src={lightbox.url}
            alt={lightbox.name}
            className="max-w-full max-h-[88dvh] rounded-lg shadow-2xl"
            onClick={(e) => e.stopPropagation()}
          />
        </div>
      )}

      {toast && (
        <div className="fixed bottom-5 left-1/2 -translate-x-1/2 z-50 bg-[#111b21] text-white px-4 py-2 rounded-full text-xs font-semibold shadow-xl">
          {toast}
        </div>
      )}
    </div>
  );
}
