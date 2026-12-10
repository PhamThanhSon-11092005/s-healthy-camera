import { useState } from "react";
import type { FormEvent } from "react";
import { errorMessage, login, register } from "../../app/api/api";
import type { AuthSession } from "../../app/api/api";
import { Icon } from "../../shared/ui/DesignIcons";
import "./auth.css";

type AuthMode = "login" | "register";

export function AuthPage({ onLogin, ended }: { onLogin: (session: AuthSession) => void; ended: boolean }) {
  const [mode, setMode] = useState<AuthMode>("login");
  const [email, setEmail] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [status, setStatus] = useState(ended ? "Phiên đăng nhập đã kết thúc." : "");
  const isRegister = mode === "register";

  function changeMode(next: AuthMode) {
    if (next === mode || busy) return;
    setMode(next);
    setError("");
    setStatus("");
    setShowPassword(false);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const form = new FormData(event.currentTarget);
    const address = String(form.get("email")).trim();
    const password = String(form.get("password"));
    const fullName = String(form.get("fullName") ?? "").trim();
    setStatus("");
    setError("");
    if ((isRegister && !fullName) || !password.trim()) {
      setError(isRegister ? "Nhập họ tên và mật khẩu hợp lệ." : "Nhập mật khẩu của bạn.");
      return;
    }
    if (new TextEncoder().encode(password).length > 72) {
      setError("Mật khẩu tối đa 72 byte UTF-8. Ký tự có dấu có thể chiếm nhiều hơn một byte.");
      return;
    }

    setBusy(true);
    try {
      if (isRegister) {
        const user = await register(fullName, address, password);
        setEmail(user.email);
        setShowPassword(false);
        setMode("login");
        setStatus("Đã tạo tài khoản. Nhập mật khẩu để đăng nhập.");
      } else {
        onLogin(await login(address, password));
      }
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-shell">
      <section className="auth-story" aria-label="Giới thiệu S-Healthy">
        <div className="story-glow story-glow-one" /><div className="story-glow story-glow-two" />
        <div className="auth-brand">
          <span className="auth-brand-mark"><Icon name="heart" size={22} /></span>
          <span className="auth-brand-name">S-Healthy<span>.</span><small>CHĂM SÓC AN TÂM</small></span>
        </div>
        <div className="story-content">
          <div className="camera-emblem" aria-hidden="true">
            <span className="camera-ring camera-ring-outer" /><span className="camera-ring camera-ring-inner" />
            <span className="camera-core"><Icon name="camera" size={35} /></span>
            <span className="emblem-spark spark-one" /><span className="emblem-spark spark-two" />
          </div>
          <span className="story-kicker"><span /> ĐỒNG HÀNH MỖI NGÀY</span>
          <h1>{isRegister ? <>An tâm hơn,<br />dù bạn ở đâu<span>.</span></> : <>Giám sát<br />tại nhà<span>.</span></>}</h1>
          <p>{isRegister ? "Tạo tài khoản để cùng gia đình chăm sóc và theo dõi người thân."
            : "Xem camera và quản lý liên hệ khẩn cấp của người thân trong cùng một ứng dụng."}</p>
          <div className="story-points">
            <span><span className="point-check"><Icon name="check" size={12} /></span> Kết nối gia đình</span>
            <span><span className="point-check"><Icon name="check" size={12} /></span> Bảo mật riêng tư</span>
          </div>
        </div>
        <div className="story-footer"><Icon name="shield" size={15} /><span>Riêng tư và an toàn cho gia đình bạn</span><span className="story-footer-line" /><span>© 2026 S-Healthy</span></div>
      </section>

      <section className="auth-panel" aria-labelledby="auth-heading">
        <div className="auth-card-wrap">
          <div className="auth-card">
            <div className="auth-card-heading">
              <span className="auth-overline">KHÔNG GIAN GIA ĐÌNH</span>
              <h2 id="auth-heading">{isRegister ? "Tạo tài khoản" : "Chào mừng trở lại"}</h2>
              <p>{isRegister ? "Đăng ký tài khoản S-Healthy bằng email." : "Đăng nhập để tiếp tục chăm sóc người thân."}</p>
            </div>
            <div className="auth-tabs" role="group" aria-label="Chọn hình thức xác thực">
              <button type="button" aria-pressed={!isRegister} className={`auth-tab${isRegister ? "" : " active"}`}
                disabled={busy} onClick={() => changeMode("login")}>Đăng nhập</button>
              <button type="button" aria-pressed={isRegister} className={`auth-tab${isRegister ? " active" : ""}`}
                disabled={busy} onClick={() => changeMode("register")}>Đăng ký</button>
            </div>
            {error && <div className="auth-status" role="alert"><Icon name="info" size={16} /><span>{error}</span></div>}
            {status && !error && <div className="auth-status auth-status-info" role="status"><Icon name="info" size={16} /><span>{status}</span></div>}

            <form className="auth-form" key={mode} aria-busy={busy} onSubmit={(event) => void submit(event)}>
              {isRegister && <label className="auth-field">
                <span>Họ và tên</span>
                <span className="field-control"><Icon name="user" size={17} />
                  <input autoComplete="name" name="fullName" placeholder="Nguyễn Minh Anh" maxLength={120} disabled={busy} required />
                </span>
              </label>}
              <label className="auth-field">
                <span>Email</span>
                <span className="field-control"><Icon name="mail" size={17} />
                  <input type="email" autoComplete="username" name="email" placeholder="ten@email.com" value={email}
                    onChange={(event) => setEmail(event.target.value)} maxLength={254} disabled={busy} required />
                </span>
              </label>
              <div className="auth-field">
                <label htmlFor="auth-password">Mật khẩu</label>
                <div className="field-control"><Icon name="lock" size={17} />
                  <input id="auth-password" type={showPassword ? "text" : "password"} autoComplete={isRegister ? "new-password" : "current-password"}
                    name="password" placeholder={isRegister ? "Tối thiểu 8 ký tự" : "Nhập mật khẩu của bạn"}
                    minLength={isRegister ? 8 : undefined} maxLength={72} disabled={busy} required />
                  <button type="button" className="password-toggle" onClick={() => setShowPassword(!showPassword)}
                    aria-label={showPassword ? "Ẩn mật khẩu" : "Hiện mật khẩu"} disabled={busy}>
                    <Icon name={showPassword ? "eyeOff" : "eye"} size={17} />
                  </button>
                </div>
              </div>
              <button className="submit-button" type="submit" disabled={busy}>
                {isRegister ? busy ? "Đang tạo tài khoản…" : "Tạo tài khoản" : busy ? "Đang đăng nhập…" : "Đăng nhập"}
                <Icon name="arrow" size={17} />
              </button>
            </form>
            <div className="auth-switch">
              {isRegister ? "Đã có tài khoản?" : "Chưa có tài khoản?"}{" "}
              <button type="button" disabled={busy} onClick={() => changeMode(isRegister ? "login" : "register")}>
                {isRegister ? "Đăng nhập" : "Đăng ký ngay"}
              </button>
            </div>
            <div className="auth-assurance"><span><Icon name="shield" size={15} /></span><p>Chỉ tài khoản được cấp quyền mới có thể xem dữ liệu người thân.</p></div>
          </div>
        </div>
        <div className="auth-mobile-footer">© 2026 S-Healthy · Chăm sóc bằng sự an tâm</div>
      </section>
    </main>
  );
}
