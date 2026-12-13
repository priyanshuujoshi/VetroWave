import { useEffect, useState } from "react";
import { invoke } from "@tauri-apps/api/core";

interface AppInfo {
  name: string;
  version: string;
  backend: string;
}

export default function App() {
  const [info, setInfo] = useState<AppInfo | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    invoke<AppInfo>("app_info")
      .then(setInfo)
      .catch((err) => setError(String(err)));
  }, []);

  return (
    <main className="shell">
      <div className="card">
        <h1>ytms for Windows</h1>
        <p className="subtitle">Milestone 1 — Empty Tauri 2 + Rust + React shell</p>
        {info && (
          <dl className="meta">
            <div>
              <dt>App</dt>
              <dd>{info.name}</dd>
            </div>
            <div>
              <dt>Version</dt>
              <dd>{info.version}</dd>
            </div>
            <div>
              <dt>Backend</dt>
              <dd>{info.backend}</dd>
            </div>
          </dl>
        )}
        {error && <p className="error">Backend error: {error}</p>}
      </div>
    </main>
  );
}
