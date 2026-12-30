import { useRef, useState } from 'react';
import { X } from 'lucide-react';
import type { AuthUser, ChatMessage, ChatThemeId, GroupInfo, UserPrefs, UserProfile } from '../types';
import { CHAT_THEMES, cropAvatarToDataUrl, formatLastSeen, messagePreview } from '../utils';
import { Avatar } from './Avatar';

export function ProfileModal({
  user,
  isSelf,
  onUploadAvatar,
  onClose,
}: {
  user: UserProfile;
  isSelf: boolean;
  onUploadAvatar: (dataUrl: string) => Promise<void>;
  onClose: () => void;
}) {
  const inputRef = useRef<HTMLInputElement>(null);
  return (
    <div className="fixed inset-0 z-50 bg-black/60 grid place-items-center p-4">
      <div className="w-full max-w-sm bg-white dark:bg-[#1f2c34] rounded-2xl p-5 shadow-2xl space-y-4">
        <div className="flex items-center justify-between">
          <h3 className="font-bold text-lg">{isSelf ? 'Your Profile Photo' : user.username}</h3>
          <button type="button" onClick={onClose} className="p-1 rounded-full hover:bg-black/5">
            <X className="w-5 h-5" />
          </button>
        </div>
        <div className="flex flex-col items-center gap-2 py-2">
          <Avatar name={user.username} src={user.avatar} size={96} />
          <span className="text-xs text-[#667781] dark:text-[#8696a0]">
            {isSelf ? 'Visible to everyone on Java Chat' : user.online ? 'Online' : formatLastSeen(user.lastSeen)}
          </span>
        </div>
        {isSelf && (
          <div className="flex justify-center gap-2">
            <input
              ref={inputRef}
              type="file"
              accept="image/*"
              className="hidden"
              onChange={async (e) => {
                const f = e.target.files?.[0];
                e.target.value = '';
                if (!f) return;
                const url = await cropAvatarToDataUrl(f);
                await onUploadAvatar(url);
                onClose();
              }}
            />
            <button
              type="button"
              onClick={() => inputRef.current?.click()}
              className="px-4 py-2 rounded-xl bg-[#00a884] text-white text-sm font-semibold hover:bg-[#008069]"
            >
              Upload Photo
            </button>
            {user.avatar && (
              <button
                type="button"
                onClick={async () => {
                  await onUploadAvatar('');
                  onClose();
                }}
                className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
              >
                Remove
              </button>
            )}
          </div>
        )}
        <div className="flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
}

export function SettingsModal({
  me,
  myAvatar,
  prefs,
  onSaveProfile,
  onChangePassword,
  onUploadAvatar,
  onUpdatePrefs,
  onClose,
}: {
  me: AuthUser;
  myAvatar: string;
  prefs: UserPrefs;
  onSaveProfile: (displayName: string) => Promise<void>;
  onChangePassword: (cur: string, next: string) => Promise<void>;
  onUploadAvatar: (dataUrl: string) => Promise<void>;
  onUpdatePrefs: (next: UserPrefs) => void;
  onClose: () => void;
}) {
  const [tab, setTab] = useState<'profile' | 'security' | 'prefs'>('profile');
  const [displayName, setDisplayName] = useState(me.displayName || me.username);
  const [curPass, setCurPass] = useState('');
  const [newPass, setNewPass] = useState('');
  const [confirmPass, setConfirmPass] = useState('');
  const [banner, setBanner] = useState<{ text: string; ok: boolean } | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  return (
    <div className="fixed inset-0 z-50 bg-black/60 grid place-items-center p-4">
      <div className="w-full max-w-md bg-white dark:bg-[#1f2c34] rounded-2xl p-5 shadow-2xl space-y-4 max-h-[88dvh] overflow-y-auto">
        <div className="flex items-center justify-between">
          <h3 className="font-bold text-lg">Settings</h3>
          <button type="button" onClick={onClose} className="p-1 rounded-full hover:bg-black/5">
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="grid grid-cols-3 gap-1 bg-[#f0f2f5] dark:bg-[#111b21] p-1 rounded-xl">
          {(['profile', 'security', 'prefs'] as const).map((t) => (
            <button
              key={t}
              type="button"
              onClick={() => {
                setTab(t);
                setBanner(null);
              }}
              className={`py-1.5 rounded-lg text-xs font-bold capitalize transition ${
                tab === t ? 'bg-white dark:bg-[#2a3942] text-[#008069] dark:text-[#00a884] shadow-sm' : 'text-[#667781]'
              }`}
            >
              {t === 'prefs' ? 'Preferences' : t}
            </button>
          ))}
        </div>

        {banner && (
          <div
            className={`px-3 py-2 rounded-xl text-xs font-medium ${
              banner.ok
                ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-900/30 dark:text-emerald-300'
                : 'bg-red-100 text-red-800 dark:bg-red-900/30 dark:text-red-300'
            }`}
          >
            {banner.text}
          </div>
        )}

        {tab === 'profile' && (
          <div className="space-y-3">
            <div className="flex flex-col items-center gap-2">
              <Avatar name={me.username} src={myAvatar} size={76} />
              <input
                ref={inputRef}
                type="file"
                accept="image/*"
                className="hidden"
                onChange={async (e) => {
                  const f = e.target.files?.[0];
                  e.target.value = '';
                  if (!f) return;
                  try {
                    const url = await cropAvatarToDataUrl(f);
                    await onUploadAvatar(url);
                    setBanner({ text: 'Profile photo updated.', ok: true });
                  } catch (err) {
                    setBanner({ text: (err as Error).message, ok: false });
                  }
                }}
              />
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => inputRef.current?.click()}
                  className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-semibold"
                >
                  Upload Photo
                </button>
                {myAvatar && (
                  <button
                    type="button"
                    onClick={async () => {
                      await onUploadAvatar('');
                      setBanner({ text: 'Profile photo removed.', ok: true });
                    }}
                    className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-xs font-semibold"
                  >
                    Remove
                  </button>
                )}
              </div>
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Display Name</label>
              <input
                type="text"
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-sm outline-none focus:border-[#00a884]"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Email</label>
              <div className="px-3 py-2 rounded-xl bg-[#f0f2f5] dark:bg-[#111b21] text-sm text-[#667781]">
                {me.email || '(Legacy username account)'}
              </div>
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Chat Handle</label>
              <div className="px-3 py-2 rounded-xl bg-[#f0f2f5] dark:bg-[#111b21] text-sm text-[#667781]">
                {me.username}
              </div>
            </div>
            <button
              type="button"
              onClick={async () => {
                if (displayName.trim().length < 2) {
                  setBanner({ text: 'Display name must be at least 2 characters.', ok: false });
                  return;
                }
                try {
                  await onSaveProfile(displayName.trim());
                  setBanner({ text: 'Profile updated.', ok: true });
                } catch (err) {
                  setBanner({ text: (err as Error).message, ok: false });
                }
              }}
              className="w-full py-2.5 rounded-xl bg-[#00a884] text-white font-bold text-sm hover:bg-[#008069]"
            >
              Save Profile
            </button>
          </div>
        )}

        {tab === 'security' && (
          <div className="space-y-3">
            <div>
              <label className="block text-xs font-semibold mb-1">Current Password</label>
              <input
                type="password"
                value={curPass}
                onChange={(e) => setCurPass(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-sm outline-none focus:border-[#00a884]"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">New Password</label>
              <input
                type="password"
                value={newPass}
                onChange={(e) => setNewPass(e.target.value)}
                placeholder="At least 6 characters"
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-sm outline-none focus:border-[#00a884]"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold mb-1">Confirm New Password</label>
              <input
                type="password"
                value={confirmPass}
                onChange={(e) => setConfirmPass(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-sm outline-none focus:border-[#00a884]"
              />
            </div>
            <button
              type="button"
              onClick={async () => {
                if (!curPass) { setBanner({ text: 'Enter your current password.', ok: false }); return; }
                if (newPass.length < 6) { setBanner({ text: 'New password must be at least 6 characters.', ok: false }); return; }
                if (newPass !== confirmPass) { setBanner({ text: 'New passwords do not match.', ok: false }); return; }
                try {
                  await onChangePassword(curPass, newPass);
                  setCurPass(''); setNewPass(''); setConfirmPass('');
                  setBanner({ text: 'Password updated successfully.', ok: true });
                } catch (err) {
                  setBanner({ text: (err as Error).message, ok: false });
                }
              }}
              className="w-full py-2.5 rounded-xl bg-[#00a884] text-white font-bold text-sm hover:bg-[#008069]"
            >
              Update Password
            </button>
          </div>
        )}

        {tab === 'prefs' && (
          <div className="divide-y divide-slate-200 dark:divide-slate-700">
            <label className="flex items-center justify-between py-3 cursor-pointer">
              <div>
                <div className="text-sm font-semibold">Dark Mode</div>
                <div className="text-xs text-[#667781]">Switch between light and dark theme</div>
              </div>
              <input
                type="checkbox"
                checked={prefs.darkMode}
                onChange={(e) => onUpdatePrefs({ ...prefs, darkMode: e.target.checked })}
                className="w-5 h-5 accent-[#00a884]"
              />
            </label>
            <label className="flex items-center justify-between py-3 cursor-pointer">
              <div>
                <div className="text-sm font-semibold">Notification Sound</div>
                <div className="text-xs text-[#667781]">Chime for incoming messages</div>
              </div>
              <input
                type="checkbox"
                checked={prefs.sound}
                onChange={(e) => onUpdatePrefs({ ...prefs, sound: e.target.checked })}
                className="w-5 h-5 accent-[#00a884]"
              />
            </label>
            <label className="flex items-center justify-between py-3 cursor-pointer">
              <div>
                <div className="text-sm font-semibold">Read Receipts</div>
                <div className="text-xs text-[#667781]">Blue double ticks when you read messages</div>
              </div>
              <input
                type="checkbox"
                checked={prefs.readReceipts}
                onChange={(e) => onUpdatePrefs({ ...prefs, readReceipts: e.target.checked })}
                className="w-5 h-5 accent-[#00a884]"
              />
            </label>
          </div>
        )}
      </div>
    </div>
  );
}

export function CreateGroupModal({
  users,
  myUsername,
  onCreate,
  onClose,
}: {
  users: UserProfile[];
  myUsername: string;
  onCreate: (name: string, members: string[]) => Promise<void>;
  onClose: () => void;
}) {
  const [name, setName] = useState('');
  const [selected, setSelected] = useState<string[]>([]);
  const [error, setError] = useState('');
  const others = users.filter((u) => u.username !== myUsername);

  const toggle = (u: string) =>
    setSelected((prev) => (prev.includes(u) ? prev.filter((x) => x !== u) : [...prev, u]));

  return (
    <div className="fixed inset-0 z-50 bg-black/60 grid place-items-center p-4">
      <div className="w-full max-w-md bg-white dark:bg-[#1f2c34] rounded-2xl p-5 shadow-2xl space-y-3">
        <h3 className="font-bold text-lg">Create New Group</h3>
        <input
          type="text"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Group name (e.g. Project Team)"
          className="w-full px-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-sm outline-none focus:border-[#00a884]"
        />
        <div className="text-xs font-semibold">Select members</div>
        <div className="max-h-56 overflow-y-auto border border-slate-200 dark:border-slate-700 rounded-xl p-1.5 space-y-1">
          {others.length === 0 ? (
            <p className="text-xs text-[#667781] p-2">No other users registered yet.</p>
          ) : (
            others.map((u) => (
              <label key={u.username} className="flex items-center gap-3 p-2 rounded-lg hover:bg-[#f5f6f6] dark:hover:bg-[#2a3942] cursor-pointer">
                <input
                  type="checkbox"
                  checked={selected.includes(u.username)}
                  onChange={() => toggle(u.username)}
                  className="accent-[#00a884]"
                />
                <Avatar name={u.username} src={u.avatar} size={32} />
                <div>
                  <div className="text-sm font-semibold">{u.username}</div>
                  <div className="text-[11px] text-[#667781]">
                    {u.online ? 'Online' : formatLastSeen(u.lastSeen)}
                  </div>
                </div>
              </label>
            ))
          )}
        </div>
        {error && <div className="text-xs text-red-600">{error}</div>}
        <div className="flex justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={async () => {
              if (name.trim().length < 2) {
                setError('Enter a group name (at least 2 characters).');
                return;
              }
              try {
                await onCreate(name.trim(), selected);
                onClose();
              } catch (err) {
                setError((err as Error).message);
              }
            }}
            className="px-4 py-2 rounded-xl bg-[#00a884] text-white text-sm font-bold hover:bg-[#008069]"
          >
            Create
          </button>
        </div>
      </div>
    </div>
  );
}

export function ThemeModal({
  current,
  onSelect,
  onClose,
}: {
  current: ChatThemeId;
  onSelect: (id: ChatThemeId) => void;
  onClose: () => void;
}) {
  return (
    <div className="fixed inset-0 z-50 bg-black/60 grid place-items-center p-4">
      <div className="w-full max-w-sm bg-white dark:bg-[#1f2c34] rounded-2xl p-5 shadow-2xl space-y-3">
        <div>
          <h3 className="font-bold text-lg">Chat Theme</h3>
          <p className="text-xs text-[#667781]">Applies only to this conversation.</p>
        </div>
        <div className="grid grid-cols-2 gap-2.5">
          {CHAT_THEMES.map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => {
                onSelect(t.id);
                onClose();
              }}
              className={`p-2.5 rounded-xl border-2 text-left transition ${
                current === t.id ? 'border-[#00a884]' : 'border-slate-200 dark:border-slate-700'
              }`}
            >
              <div
                className="h-11 rounded-lg p-1.5 flex flex-col justify-between mb-1.5"
                style={{ backgroundColor: t.wall }}
              >
                <div className="h-2.5 w-3/5 rounded" style={{ backgroundColor: t.inBg }} />
                <div className="h-2.5 w-2/3 rounded self-end" style={{ backgroundColor: t.out }} />
              </div>
              <div className="text-xs font-bold">{t.name}</div>
            </button>
          ))}
        </div>
        <div className="flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
          >
            Done
          </button>
        </div>
      </div>
    </div>
  );
}

export function ForwardModal({
  msg,
  users,
  groups,
  myUsername,
  onForward,
  onCopy,
  onClose,
}: {
  msg: ChatMessage;
  users: UserProfile[];
  groups: GroupInfo[];
  myUsername: string;
  onForward: (type: 'dm' | 'group', target: string, label: string) => void;
  onCopy: () => void;
  onClose: () => void;
}) {
  return (
    <div className="fixed inset-0 z-50 bg-black/60 grid place-items-center p-4">
      <div className="w-full max-w-sm bg-white dark:bg-[#1f2c34] rounded-2xl p-5 shadow-2xl space-y-3">
        <h3 className="font-bold text-lg">Forward Message</h3>
        <div className="text-xs text-[#667781] bg-[#f0f2f5] dark:bg-[#111b21] p-2.5 rounded-lg truncate">
          {messagePreview(msg)}
        </div>
        <div className="max-h-60 overflow-y-auto border border-slate-200 dark:border-slate-700 rounded-xl p-1.5 space-y-1">
          {groups.map((g) => (
            <button
              key={g.id}
              type="button"
              onClick={() => {
                onForward('group', String(g.id), g.name);
                onClose();
              }}
              className="w-full flex items-center gap-3 p-2 rounded-lg hover:bg-[#f5f6f6] dark:hover:bg-[#2a3942] text-left"
            >
              <Avatar name={g.name} isGroup size={32} />
              <div className="text-sm font-semibold">{g.name}</div>
            </button>
          ))}
          {users
            .filter((u) => u.username !== myUsername)
            .map((u) => (
              <button
                key={u.username}
                type="button"
                onClick={() => {
                  onForward('dm', u.username, u.username);
                  onClose();
                }}
                className="w-full flex items-center gap-3 p-2 rounded-lg hover:bg-[#f5f6f6] dark:hover:bg-[#2a3942] text-left"
              >
                <Avatar name={u.username} src={u.avatar} size={32} />
                <div className="text-sm font-semibold">{u.username}</div>
              </button>
            ))}
        </div>
        <div className="flex justify-end gap-2">
          {msg.kind === 'text' && (
            <button
              type="button"
              onClick={() => {
                onCopy();
                onClose();
              }}
              className="px-4 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
            >
              Copy Text
            </button>
          )}
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-1.5 rounded-xl border border-slate-200 dark:border-slate-700 text-sm font-semibold"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
}
