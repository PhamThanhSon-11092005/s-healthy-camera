import { useCallback, useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import type { AuthSession } from "./api/api";
import { AuthPage } from "../features/auth/AuthPage";
import { Dashboard } from "./Dashboard";
import "./styles.css";
import "./design.css";

function App() {
  const [session, setSession] = useState<AuthSession>();
  const [ended, setEnded] = useState(false);

  const expire = useCallback(() => {
    setSession((current) => current?.accessToken === session?.accessToken ? undefined : current);
    setEnded(true);
  }, [session?.accessToken]);

  useEffect(() => {
    if (!session) return;
    const deadline = Date.parse(session.expiresAt);
    const timer = window.setTimeout(expire, Math.max(0, deadline - Date.now()));
    return () => window.clearTimeout(timer);
  }, [session, expire]);

  return session ? <Dashboard session={session} expire={expire} /> : <AuthPage ended={ended} onLogin={(next) => { setEnded(false); setSession(next); }} />;
}

createRoot(document.getElementById("root")!).render(<App />);
