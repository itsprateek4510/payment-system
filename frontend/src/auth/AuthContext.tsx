import { createContext, useContext, useMemo, useState } from "react";
import type { Auth } from "../api/admin";

type Ctx = {
  auth: Auth | null;
  login: (a: Auth) => void;
  logout: () => void;
};

const AuthContext = createContext<Ctx | null>(null);
const KEY = "upi_demo_auth";

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [auth, setAuth] = useState<Auth | null>(() => {
    try {
      const raw = sessionStorage.getItem(KEY);
      return raw ? (JSON.parse(raw) as Auth) : null;
    } catch {
      return null;
    }
  });

  const value = useMemo<Ctx>(() => ({
    auth,
    login: (a) => { sessionStorage.setItem(KEY, JSON.stringify(a)); setAuth(a); },
    logout: () => { sessionStorage.removeItem(KEY); setAuth(null); },
  }), [auth]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside AuthProvider");
  return ctx;
}
