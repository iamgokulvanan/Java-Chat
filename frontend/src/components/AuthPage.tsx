import { useEffect, useState, type FormEvent } from 'react';
import { Eye, EyeOff, Lock, Mail, MessageSquare, Mic, Shield, User } from 'lucide-react';
import { api, ApiError } from '../api';
import type { AuthUser } from '../types';
import { BrandLogo } from './Avatar';

const LAST_EMAIL_KEY = 'java_chat_last_email';

export function AuthPage({ onAuthenticated }: { onAuthenticated: (user: AuthUser) => void }) {
  const [mode, setMode] = useState<'login' | 'signup'>('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    try {
      const saved = localStorage.getItem(LAST_EMAIL_KEY);
      if (saved) setEmail(saved);
    } catch {
      // ignore
    }
  }, []);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const cleanName = name.trim();
    const cleanEmail = email.trim();
    if (mode === 'signup') {
      if (cleanName.length < 2) {
        setError('Please enter your name (at least 2 characters).');
        return;
      }
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(cleanEmail)) {
        setError('Please enter a valid email address.');
        return;
      }
      if (password.length < 6) {
        setError('Password must be at least 6 characters.');
        return;
      }
    } else {
      if (!cleanEmail) {
        setError('Please enter your email or username.');
        return;
      }
      if (!password) {
        setError('Please enter your password.');
        return;
      }
    }

    setLoading(true);
    try {
      const user =
        mode === 'signup'
          ? await api.register(cleanName, cleanEmail, password)
          : await api.login(cleanEmail, password);
      try {
        if (user.email) localStorage.setItem(LAST_EMAIL_KEY, user.email);
      } catch {
        // ignore
      }
      setPassword('');
      onAuthenticated(user);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reach server. Please try again.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div
      className="min-h-[100dvh] flex items-center justify-center p-4 sm:p-6"
      style={{
        background:
          'linear-gradient(180deg, #00a884 0%, #00a884 26%, var(--tw-gradient-to, #f0f2f5) 26%, var(--tw-gradient-to, #f0f2f5) 100%)',
      }}
    >
      <div className="w-full max-w-[880px] bg-white dark:bg-[#1f2c34] rounded-[22px] overflow-hidden shadow-2xl grid grid-cols-1 md:grid-cols-[1.05fr_1fr]">
        {/* Hero panel */}
        <div className="hidden md:flex flex-col justify-between p-10 text-white relative overflow-hidden bg-gradient-to-br from-[#008069] via-[#005c4b] to-[#063d34]">
          <div className="flex items-center gap-3 z-10">
            <BrandLogo size={44} solid={false} />
            <span className="text-2xl font-extrabold tracking-tight">Java Chat</span>
          </div>
          <div className="z-10 my-8">
            <h1 className="text-3xl font-extrabold leading-tight mb-3">
              Fast, private messaging built for real life.
            </h1>
            <p className="text-sm leading-relaxed text-white/85">
              Connect seamlessly across phones, tablets, browsers, and desktop with real-time delivery, custom chat themes, and private groups.
            </p>
          </div>
          <div className="space-y-3 z-10 text-sm text-white/95">
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/15 grid place-items-center">
                <MessageSquare className="w-4 h-4" />
              </div>
              <span>Swipe to reply, edit, delete &amp; forward</span>
            </div>
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/15 grid place-items-center">
                <Mic className="w-4 h-4" />
              </div>
              <span>Voice notes, photos, videos &amp; documents</span>
            </div>
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/15 grid place-items-center">
                <Shield className="w-4 h-4" />
              </div>
              <span>Persistent secure sessions &amp; read receipts</span>
            </div>
          </div>
          <div className="absolute -right-20 -bottom-20 w-60 h-60 rounded-full bg-white/5" />
        </div>

        {/* Form panel */}
        <div className="p-7 sm:p-10 flex flex-col justify-center">
          <div className="flex md:hidden items-center gap-2.5 mb-5 text-[#008069] font-extrabold text-xl">
            <BrandLogo size={36} />
            <span>Java Chat</span>
          </div>

          <h2 className="text-2xl font-extrabold text-[#111b21] dark:text-[#e9edef] tracking-tight">
            {mode === 'login' ? 'Welcome back' : 'Create your account'}
          </h2>
          <p className="text-sm text-[#667781] dark:text-[#8696a0] mt-1 mb-5">
            {mode === 'login'
              ? 'Sign in to continue your conversations'
              : 'Sign up in seconds — logs you straight in'}
          </p>

          <div className="grid grid-cols-2 gap-1 bg-[#f0f2f5] dark:bg-[#111b21] p-1 rounded-xl mb-4">
            <button
              type="button"
              onClick={() => {
                setMode('login');
                setError('');
              }}
              className={`py-2 rounded-lg text-sm font-bold transition ${
                mode === 'login'
                  ? 'bg-white dark:bg-[#2a3942] text-[#008069] dark:text-[#00a884] shadow-sm'
                  : 'text-[#667781] dark:text-[#8696a0]'
              }`}
            >
              Log In
            </button>
            <button
              type="button"
              onClick={() => {
                setMode('signup');
                setError('');
              }}
              className={`py-2 rounded-lg text-sm font-bold transition ${
                mode === 'signup'
                  ? 'bg-white dark:bg-[#2a3942] text-[#008069] dark:text-[#00a884] shadow-sm'
                  : 'text-[#667781] dark:text-[#8696a0]'
              }`}
            >
              Create Account
            </button>
          </div>

          {error && (
            <div className="mb-4 px-3 py-2.5 rounded-xl bg-red-100 text-red-800 dark:bg-red-900/30 dark:text-red-300 text-xs font-medium">
              {error}
            </div>
          )}

          <form onSubmit={handleSubmit} className="space-y-3.5">
            {mode === 'signup' && (
              <div>
                <label className="block text-xs font-semibold mb-1.5 text-[#111b21] dark:text-[#e9edef]">
                  Full Name
                </label>
                <div className="relative">
                  <User className="w-4 h-4 text-[#667781] absolute left-3 top-1/2 -translate-y-1/2" />
                  <input
                    type="text"
                    required
                    value={name}
                    onChange={(e) => setName(e.target.value)}
                    placeholder="Enter your name"
                    autoComplete="name"
                    className="w-full pl-10 pr-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-base sm:text-sm outline-none focus:border-[#00a884] focus:ring-2 focus:ring-[#00a884]/20"
                  />
                </div>
              </div>
            )}

            <div>
              <label className="block text-xs font-semibold mb-1.5 text-[#111b21] dark:text-[#e9edef]">
                {mode === 'signup' ? 'Email Address' : 'Email (or username)'}
              </label>
              <div className="relative">
                <Mail className="w-4 h-4 text-[#667781] absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type={mode === 'signup' ? 'email' : 'text'}
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="you@example.com"
                  autoComplete="email"
                  className="w-full pl-10 pr-3 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-base sm:text-sm outline-none focus:border-[#00a884] focus:ring-2 focus:ring-[#00a884]/20"
                />
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold mb-1.5 text-[#111b21] dark:text-[#e9edef]">
                Password
              </label>
              <div className="relative">
                <Lock className="w-4 h-4 text-[#667781] absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type={showPass ? 'text' : 'password'}
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="At least 6 characters"
                  autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
                  className="w-full pl-10 pr-11 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-[#2a3942] text-base sm:text-sm outline-none focus:border-[#00a884] focus:ring-2 focus:ring-[#00a884]/20"
                />
                <button
                  type="button"
                  onClick={() => setShowPass((s) => !s)}
                  aria-label="Toggle password visibility"
                  className="absolute right-2 top-1/2 -translate-y-1/2 p-1.5 text-[#667781] hover:text-[#008069]"
                >
                  {showPass ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={loading}
              className="w-full py-3 mt-1 rounded-xl bg-[#00a884] hover:bg-[#008069] disabled:opacity-60 text-white font-bold text-sm transition"
            >
              {loading
                ? mode === 'signup'
                  ? 'Creating account...'
                  : 'Logging in...'
                : mode === 'signup'
                ? 'Create Account'
                : 'Log In'}
            </button>
          </form>
        </div>
      </div>
    </div>
  );
}
