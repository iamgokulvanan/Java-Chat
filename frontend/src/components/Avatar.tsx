import { avatarColor, initials } from '../utils';

export function BrandLogo({ size = 36, solid = true }: { size?: number; solid?: boolean }) {
  return (
    <div
      style={{ width: size, height: size }}
      className={`grid place-items-center shrink-0 rounded-xl ${
        solid ? 'bg-[#00a884]' : 'bg-white/20'
      }`}
    >
      <svg width={size * 0.58} height={size * 0.58} viewBox="0 0 24 24" fill="none">
        <path
          d="M12 3C6.8 3 3 6.6 3 11.1c0 1.8.6 3.5 1.8 4.9L3.5 20.5l4.8-1.3c1.1.5 2.4.8 3.7.8 5.2 0 9-3.6 9-8.9S17.2 3 12 3Z"
          fill="#fff"
        />
        <path
          d="M6.8 11.5h2l1.2-2.8 1.9 5.4 1.4-3.6h1.3l1 1h1.6"
          stroke="#008069"
          strokeWidth="1.8"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
    </div>
  );
}

export function Avatar({
  name,
  src,
  size = 40,
  isGroup = false,
  online,
}: {
  name: string;
  src?: string;
  size?: number;
  isGroup?: boolean;
  online?: boolean;
}) {
  return (
    <div className="relative shrink-0" style={{ width: size, height: size }}>
      <div
        className="w-full h-full rounded-full overflow-hidden grid place-items-center text-white font-bold select-none"
        style={{
          backgroundColor: isGroup ? '#008069' : avatarColor(name),
          fontSize: Math.max(11, Math.round(size * 0.34)),
        }}
      >
        {isGroup ? (
          '#'
        ) : src ? (
          <img src={src} alt={name} className="w-full h-full object-cover" />
        ) : (
          initials(name)
        )}
      </div>
      {typeof online === 'boolean' && (
        <span
          className={`absolute right-0 bottom-0 rounded-full border-2 border-white dark:border-[#111b21] ${
            online ? 'bg-[#25d366]' : 'bg-slate-400'
          }`}
          style={{ width: Math.max(10, Math.round(size * 0.28)), height: Math.max(10, Math.round(size * 0.28)) }}
        />
      )}
    </div>
  );
}
