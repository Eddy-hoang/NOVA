import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { Navigate, useLocation } from "react-router-dom";
import { authApi, configureApiTokenBridge, usersApi } from "./api";
import type {
  AuthTokensResponse,
  LoginRequest,
  RegisterRequest,
  UserProfileResponse,
} from "./types";

const REFRESH_STORAGE_KEY = "nova.studio.refreshToken";

interface AuthContextValue {
  user: UserProfileResponse | null;
  accessToken: string | null;
  isAuthenticated: boolean;
  isBootstrapping: boolean;
  tokenExpiresInSeconds: number | null;
  login: (payload: LoginRequest) => Promise<void>;
  register: (payload: RegisterRequest) => Promise<void>;
  logout: () => Promise<void>;
  refreshProfile: () => Promise<void>;
  clearLocalSession: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function readStoredRefreshToken(): string | null {
  try {
    return window.sessionStorage.getItem(REFRESH_STORAGE_KEY);
  } catch {
    return null;
  }
}

function writeStoredRefreshToken(token: string | null): void {
  try {
    if (token) {
      window.sessionStorage.setItem(REFRESH_STORAGE_KEY, token);
    } else {
      window.sessionStorage.removeItem(REFRESH_STORAGE_KEY);
    }
  } catch {
    // ignore storage errors in restricted environments
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfileResponse | null>(null);
  const [accessToken, setAccessToken] = useState<string | null>(null);
  const [tokenExpiresInSeconds, setTokenExpiresInSeconds] = useState<
    number | null
  >(null);
  const [isBootstrapping, setIsBootstrapping] = useState(true);

  const accessTokenRef = useRef<string | null>(null);
  const refreshTokenRef = useRef<string | null>(readStoredRefreshToken());

  const applyTokens = useCallback((tokens: AuthTokensResponse) => {
    accessTokenRef.current = tokens.accessToken;
    refreshTokenRef.current = tokens.refreshToken;
    writeStoredRefreshToken(tokens.refreshToken);
    setAccessToken(tokens.accessToken);
    setTokenExpiresInSeconds(tokens.expiresInSeconds);
  }, []);

  const clearLocalSession = useCallback(() => {
    accessTokenRef.current = null;
    refreshTokenRef.current = null;
    writeStoredRefreshToken(null);
    setAccessToken(null);
    setTokenExpiresInSeconds(null);
    setUser(null);
  }, []);

  useEffect(() => {
    configureApiTokenBridge({
      getAccessToken: () => accessTokenRef.current,
      getRefreshToken: () => refreshTokenRef.current,
      onTokensRefreshed: applyTokens,
      onAuthFailure: clearLocalSession,
    });
    return () => configureApiTokenBridge(null);
  }, [applyTokens, clearLocalSession]);

  const refreshProfile = useCallback(async () => {
    const profile = await usersApi.me();
    setUser(profile);
  }, []);

  useEffect(() => {
    let active = true;
    async function restoreSession() {
      const storedRefresh = refreshTokenRef.current;
      if (!storedRefresh) {
        if (active) setIsBootstrapping(false);
        return;
      }
      try {
        const tokens = await authApi.refresh({ refreshToken: storedRefresh });
        if (!active) return;
        applyTokens(tokens);
        const profile = await usersApi.me();
        if (!active) return;
        setUser(profile);
      } catch {
        if (active) clearLocalSession();
      } finally {
        if (active) setIsBootstrapping(false);
      }
    }
    void restoreSession();
    return () => {
      active = false;
    };
  }, [applyTokens, clearLocalSession]);

  const login = useCallback(
    async (payload: LoginRequest) => {
      const tokens = await authApi.login(payload);
      applyTokens(tokens);
      try {
        const profile = await usersApi.me();
        setUser(profile);
      } catch (err) {
        clearLocalSession();
        throw err;
      }
    },
    [applyTokens, clearLocalSession]
  );

  const register = useCallback(
    async (payload: RegisterRequest) => {
      const tokens = await authApi.register(payload);
      applyTokens(tokens);
      try {
        const profile = await usersApi.me();
        setUser(profile);
      } catch (err) {
        clearLocalSession();
        throw err;
      }
    },
    [applyTokens, clearLocalSession]
  );

  const logout = useCallback(async () => {
    const rt = refreshTokenRef.current;
    try {
      if (rt && accessTokenRef.current) {
        await authApi.logout({ refreshToken: rt });
      }
    } catch {
      // always clear local state even if backend logout fails
    } finally {
      clearLocalSession();
    }
  }, [clearLocalSession]);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      accessToken,
      isAuthenticated: Boolean(accessToken && user),
      isBootstrapping,
      tokenExpiresInSeconds,
      login,
      register,
      logout,
      refreshProfile,
      clearLocalSession,
    }),
    [
      user,
      accessToken,
      isBootstrapping,
      tokenExpiresInSeconds,
      login,
      register,
      logout,
      refreshProfile,
      clearLocalSession,
    ]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth must be used within AuthProvider");
  }
  return ctx;
}

export function RequireAuth({ children }: { children: ReactNode }) {
  const { isAuthenticated, isBootstrapping } = useAuth();
  const location = useLocation();

  if (isBootstrapping) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background">
        <div className="flex flex-col items-center gap-3 text-sm text-muted-foreground">
          <div className="h-7 w-7 animate-spin rounded-full border-2 border-primary border-t-transparent" />
          <span>Restoring NOVA Studio session...</span>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  return <>{children}</>;
}
