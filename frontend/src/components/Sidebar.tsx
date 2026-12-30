import { Camera, LogOut, Search, Settings, UserPlus } from 'lucide-react';
import type { ActiveChat, AuthUser, GroupInfo, UserProfile } from '../types';
import { dmKey, formatLastSeen, groupKey } from '../utils';
import { Avatar, BrandLogo } from './Avatar';

interface SidebarProps {
  me: AuthUser;
  myAvatar: string;
  connected: boolean;
  users: UserProfile[];
  groups: GroupInfo[];
  active: ActiveChat | null;
  unread: Record<string, number>;
  typingMap: Record<string, string[]>;
  search: string;
  open: boolean;
  onSearch: (q: string) => void;
  onSelect: (chat: ActiveChat) => void;
  onOpenNewGroup: () => void;
  onOpenSettings: () => void;
  onOpenProfile: (username: string) => void;
  onLogout: () => void;
}

export function Sidebar({
  me,
  myAvatar,
  connected,
  users,
  groups,
  active,
  unread,
  typingMap,
  search,
  open,
  onSearch,
  onSelect,
  onOpenNewGroup,
  onOpenSettings,
  onOpenProfile,
  onLogout,
}: SidebarProps) {
  const q = search.trim().toLowerCase();
  const filteredGroups = groups.filter((g) => !q || g.name.toLowerCase().includes(q));
  const others = users
    .filter((u) => u.username !== me.username && (!q || u.username.toLowerCase().includes(q)))
    .sort((a, b) => Number(b.online) - Number(a.online) || a.username.localeCompare(b.username));
  const onlineCount = others.filter((u) => u.online).length;

  return (
    <aside
      className={`fixed md:static inset-y-0 left-0 z-30 w-full max-w-[340px] md:w-[320px] flex flex-col bg-white dark:bg-[#111b21] border-r border-slate-200 dark:border-[#222d34] transition-transform duration-200 ${
        open ? 'translate-x-0 shadow-2xl md:shadow-none' : '-translate-x-full md:translate-x-0'
      }`}
    >
      {/* Header */}
      <div className="bg-[#f0f2f5] dark:bg-[#202c33] px-3.5 py-2.5 flex items-center justify-between border-b border-slate-200 dark:border-[#222d34]">
        <div className="flex items-center gap-2.5">
          <BrandLogo size={36} />
          <div>
            <div className="font-extrabold text-[15.5px] leading-tight">Java Chat</div>
            <div className="text-[11px] text-[#667781] dark:text-[#8696a0] flex items-center gap-1.5">
              <span className={`w-2 h-2 rounded-full ${connected ? 'bg-[#25d366]' : 'bg-amber-400'}`} />
              <span>{connected ? 'Online' : 'Reconnecting...'}</span>
            </div>
          </div>
        </div>
        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={onOpenNewGroup}
            title="Create Group"
            className="w-9 h-9 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10"
          >
            <UserPlus className="w-[18px] h-[18px]" />
          </button>
          <button
            type="button"
            onClick={onOpenSettings}
            title="Settings"
            className="w-9 h-9 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10"
          >
            <Settings className="w-[18px] h-[18px]" />
          </button>
        </div>
      </div>

      {/* Search */}
      <div className="px-3 py-2 border-b border-slate-100 dark:border-[#222d34]">
        <div className="relative">
          <Search className="w-4 h-4 text-[#667781] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => onSearch(e.target.value)}
            placeholder="Search people or groups..."
            className="w-full pl-9 pr-3 py-1.5 rounded-lg bg-[#f0f2f5] dark:bg-[#202c33] text-sm outline-none"
          />
        </div>
      </div>

      {/* Lists */}
      <div className="flex-1 overflow-y-auto">
        <div className="flex items-center justify-between px-3.5 pt-3 pb-1.5">
          <span className="text-[11px] font-bold uppercase tracking-wider text-[#008069] dark:text-[#00a884]">
            Groups
          </span>
          <button
            type="button"
            onClick={onOpenNewGroup}
            className="text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-[#00a884]/15 text-[#008069] dark:text-[#00a884] hover:bg-[#00a884] hover:text-white transition"
          >
            + New Group
          </button>
        </div>

        {filteredGroups.length === 0 ? (
          <p className="px-4 py-2 text-xs text-[#667781] dark:text-[#8696a0]">
            {q ? 'No matching groups.' : 'No groups yet. Tap "+ New Group" to create one.'}
          </p>
        ) : (
          filteredGroups.map((g) => {
            const key = groupKey(g.id);
            const typers = typingMap[key] || [];
            const isActive = active?.type === 'group' && active.target === String(g.id);
            const badge = unread[key] || 0;
            return (
              <button
                key={g.id}
                type="button"
                onClick={() => onSelect({ type: 'group', target: String(g.id) })}
                className={`w-full px-3.5 py-2.5 flex items-center gap-3 text-left border-b border-slate-100/80 dark:border-[#222d34]/80 transition ${
                  isActive
                    ? 'bg-[#e9edef] dark:bg-[#2a3942]'
                    : 'hover:bg-[#f5f6f6] dark:hover:bg-[#202c33]'
                }`}
              >
                <Avatar name={g.name} isGroup size={44} />
                <div className="flex-1 min-w-0">
                  <div className="font-semibold text-[14.5px] truncate">{g.name}</div>
                  <div
                    className={`text-xs truncate mt-0.5 ${
                      typers.length
                        ? 'text-[#00a884] font-semibold'
                        : 'text-[#667781] dark:text-[#8696a0]'
                    }`}
                  >
                    {typers.length
                      ? `${typers[0]} is typing...`
                      : `${g.members.length} member${g.members.length === 1 ? '' : 's'}`}
                  </div>
                </div>
                {badge > 0 && (
                  <span className="min-w-[20px] h-5 px-1.5 rounded-full bg-[#25d366] text-white text-[11px] font-bold grid place-items-center">
                    {badge}
                  </span>
                )}
              </button>
            );
          })
        )}

        <div className="px-3.5 pt-4 pb-1.5">
          <span className="text-[11px] font-bold uppercase tracking-wider text-[#008069] dark:text-[#00a884]">
            People {onlineCount > 0 ? `(${onlineCount} online)` : ''}
          </span>
        </div>

        {others.length === 0 ? (
          <p className="px-4 py-2 text-xs text-[#667781] dark:text-[#8696a0]">
            {q ? 'No matching people.' : 'No other users registered yet.'}
          </p>
        ) : (
          others.map((u) => {
            const key = dmKey(me.username, u.username);
            const typers = typingMap[key] || [];
            const isActive = active?.type === 'dm' && active.target === u.username;
            const badge = unread[key] || 0;
            return (
              <button
                key={u.username}
                type="button"
                onClick={() => onSelect({ type: 'dm', target: u.username })}
                className={`w-full px-3.5 py-2.5 flex items-center gap-3 text-left border-b border-slate-100/80 dark:border-[#222d34]/80 transition ${
                  isActive
                    ? 'bg-[#e9edef] dark:bg-[#2a3942]'
                    : 'hover:bg-[#f5f6f6] dark:hover:bg-[#202c33]'
                }`}
              >
                <Avatar name={u.username} src={u.avatar} size={44} online={u.online} />
                <div className="flex-1 min-w-0">
                  <div className="font-semibold text-[14.5px] truncate">{u.username}</div>
                  <div
                    className={`text-xs truncate mt-0.5 ${
                      typers.length
                        ? 'text-[#00a884] font-semibold'
                        : 'text-[#667781] dark:text-[#8696a0]'
                    }`}
                  >
                    {typers.length ? 'typing...' : u.online ? 'Online' : formatLastSeen(u.lastSeen)}
                  </div>
                </div>
                {badge > 0 && (
                  <span className="min-w-[20px] h-5 px-1.5 rounded-full bg-[#25d366] text-white text-[11px] font-bold grid place-items-center">
                    {badge}
                  </span>
                )}
              </button>
            );
          })
        )}
      </div>

      {/* Footer */}
      <div className="bg-[#f0f2f5] dark:bg-[#202c33] px-3.5 py-2.5 flex items-center gap-2.5 border-t border-slate-200 dark:border-[#222d34]">
        <button
          type="button"
          onClick={() => onOpenProfile(me.username)}
          className="relative shrink-0"
          title="Profile photo"
        >
          <Avatar name={me.username} src={myAvatar} size={38} />
          <span className="absolute -right-0.5 -bottom-0.5 w-[17px] h-[17px] rounded-full bg-[#00a884] text-white grid place-items-center border-2 border-[#f0f2f5] dark:border-[#202c33]">
            <Camera className="w-2.5 h-2.5" />
          </span>
        </button>
        <div className="flex-1 min-w-0">
          <div className="font-bold text-[13.5px] truncate">{me.displayName || me.username}</div>
          <button
            type="button"
            onClick={() => onOpenProfile(me.username)}
            className="text-[11px] text-[#667781] dark:text-[#8696a0] hover:text-[#008069] hover:underline"
          >
            Profile &amp; photo
          </button>
        </div>
        <button
          type="button"
          onClick={onLogout}
          title="Log out"
          className="w-9 h-9 rounded-full grid place-items-center text-[#54656f] dark:text-[#aebac1] hover:bg-black/5 dark:hover:bg-white/10 hover:text-red-500"
        >
          <LogOut className="w-[18px] h-[18px]" />
        </button>
      </div>
    </aside>
  );
}
