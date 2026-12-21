import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { setUnauthorizedHandler } from '../api/client';
import { authApi, userApi } from '../api/endpoints';
import { useTheme } from '../hooks/useTheme';
import type {
  LoginRequest,
  RegisterRequest,
  UpdateProfileRequest,
  UserProfile,
} from '../types/api';

interface AuthContextValue {
  user: UserProfile | null;
  loading: boolean;
  login: (data: LoginRequest) => Promise<UserProfile>;
  register: (data: RegisterRequest) => Promise<UserProfile>;
  logout: () => Promise<void>;
  refreshUser: () => Promise<UserProfile | null>;
  updateProfile: (data: UpdateProfileRequest) => Promise<UserProfile>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

const PUBLIC_PATHS = new Set(['/login', '/register', '/auth/callback']);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const { syncFromUser } = useTheme();
  const navigate = useNavigate();
  const location = useLocation();

  const applyUser = useCallback(
    (profile: UserProfile | null) => {
      setUser(profile);
      if (profile) {
        syncFromUser(profile.themePreference);
      }
    },
    [syncFromUser]
  );

  const refreshUser = useCallback(async (): Promise<UserProfile | null> => {
    try {
      const profile = await userApi.getMe(true);
      applyUser(profile);
      return profile;
    } catch {
      applyUser(null);
      return null;
    }
  }, [applyUser]);

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const profile = await userApi.getMe(true);
        if (active) {
          applyUser(profile);
        }
      } catch {
        if (active) {
          applyUser(null);
        }
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    })();
    return () => {
      active = false;
    };
  }, [applyUser]);

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setUser(null);
      if (!PUBLIC_PATHS.has(location.pathname)) {
        navigate('/login', { replace: true });
      }
    });
    return () => {
      setUnauthorizedHandler(null);
    };
  }, [location.pathname, navigate]);

  const login = useCallback(
    async (data: LoginRequest): Promise<UserProfile> => {
      const profile = await authApi.login(data);
      applyUser(profile);
      return profile;
    },
    [applyUser]
  );

  const register = useCallback(
    async (data: RegisterRequest): Promise<UserProfile> => {
      const profile = await authApi.register(data);
      applyUser(profile);
      return profile;
    },
    [applyUser]
  );

  const logout = useCallback(async (): Promise<void> => {
    try {
      await authApi.logout();
    } finally {
      setUser(null);
      navigate('/login', { replace: true });
    }
  }, [navigate]);

  const updateProfile = useCallback(
    async (data: UpdateProfileRequest): Promise<UserProfile> => {
      const updated = await userApi.updateMe(data);
      applyUser(updated);
      return updated;
    },
    [applyUser]
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      loading,
      login,
      register,
      logout,
      refreshUser,
      updateProfile,
    }),
    [user, loading, login, register, logout, refreshUser, updateProfile]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth debe usarse dentro de AuthProvider.');
  }
  return ctx;
}
