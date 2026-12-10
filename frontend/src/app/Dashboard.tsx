import { useEffect, useMemo, useRef, useState } from "react";
import type { KeyboardEvent } from "react";
import { createApi } from "./api/api";
import type { AuthSession, Camera, Profile } from "./api/api";
import { CameraManagement } from "../features/camera/CameraManagement";
import { Contacts } from "../features/contacts/Contacts";
import { DashboardOverview } from "../pages/DashboardOverview";
import { Icon } from "../shared/ui/DesignIcons";
import { AiAlerts } from "../features/alerts/AiAlerts";
import { ProfileCare } from "../pages/ProfileCare";
import { BrowserPushSettings, disableLocalPush } from "../features/notifications/BrowserPushSettings";
import { careHash, careLabels, readCareRoute } from "./careNavigation";
import type { CareArea, CareRoute } from "./careNavigation";
import { EmptyState, LoadError, PanelHeading } from "../shared/ui/ManagementUi";
import { Notifications } from "../features/notifications/Notifications";
import { ProfileDetails, ProfileForm, ProfileList } from "../features/profiles/Profiles";
import { formatDate, useResource } from "../shared/ui/ui";

const navigation = [
  { id: "overview", label: "Tổng quan", icon: "home" },
  { id: "camera", label: "Camera", icon: "camera" },
  { id: "alerts", label: "Cảnh báo AI", icon: "bell" },
  { id: "profiles", label: "Hồ sơ người thân", icon: "users" },
  { id: "contacts", label: "Liên hệ khẩn cấp", icon: "help" },
  { id: "account", label: "Tài khoản", icon: "settings" },
] as const;

type Screen = typeof navigation[number]["id"] | "camera-live" | "notifications" | "care";
const descriptions: Record<Screen, string> = {
  overview: "Theo dõi hồ sơ, camera và cảnh báo của gia đình.",
  camera: "Chọn camera để xem trực tiếp hoặc kiểm tra kết nối.",
  "camera-live": "Xem video và trạng thái giám sát.",
  alerts: "Tiếp nhận cảnh báo và ghi kết quả kiểm tra người thân.",
  profiles: "Quản lý thông tin và theo dõi việc chăm sóc từng người thân.",
  contacts: "Quản lý người được liên hệ và thứ tự gọi khi có cảnh báo.",
  account: "Quản lý phiên đăng nhập và thông báo trên thiết bị.",
  notifications: "Thông báo chăm sóc được gửi đến tài khoản của bạn.",
  care: "Theo dõi và cập nhật dữ liệu chăm sóc của hồ sơ.",
};

const today = new Intl.DateTimeFormat("vi-VN", { weekday: "long", day: "2-digit", month: "2-digit", year: "numeric" });

type CameraPreference = { cameraId: string; playing: boolean };

function readCameraPreference(key: string): CameraPreference | undefined {
  try {
    const saved = window.localStorage.getItem(key);
    if (!saved) return;
    const value: Partial<CameraPreference> | null = JSON.parse(saved);
    if (typeof value?.cameraId === "string" && value.cameraId && typeof value.playing === "boolean") {
      return { cameraId: value.cameraId, playing: value.playing };
    }
  } catch {
    // Camera playback still works when browser storage is unavailable.
  }
}

function searchable(text: string) {
  return text.toLocaleLowerCase("vi-VN").normalize("NFD").replace(/\p{M}/gu, "").replaceAll("đ", "d");
}

function Brand() {
  return <div className="brand">
    <span className="brand-mark"><Icon name="heart" size={20} /></span>
    <span>S-Healthy</span>
  </div>;
}

export function Dashboard({ session, expire }: { session: AuthSession; expire: () => void }) {
  const api = useMemo(() => createApi(session, expire), [session, expire]);
  const preferenceKey = "shealthy.camera." + session.user.id;
  const [cameraPreference, setCameraPreference] = useState(() => readCameraPreference(preferenceKey));
  const [careRoute, setCareRoute] = useState(readCareRoute);
  const [screen, setScreen] = useState<Screen>(() => careRoute ? "care" : location.hash === "#notifications" ? "notifications"
    : cameraPreference?.playing ? "camera-live" : "overview");
  const [cameraView, setCameraView] = useState(0);
  const [selectedProfile, setSelectedProfile] = useState(careRoute?.profileId ?? "");
  const [draft, setDraft] = useState<"new" | Profile>();
  const [mobileNav, setMobileNav] = useState(false);
  const [mobileSearch, setMobileSearch] = useState(false);
  const [search, setSearch] = useState("");
  const [showAccount, setShowAccount] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const [feedback, setFeedback] = useState<{ text: string; success: boolean }>();
  const searchInput = useRef<HTMLInputElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const mobileMenu = useRef<HTMLButtonElement>(null);
  const closeNavButton = useRef<HTMLButtonElement>(null);
  const sidebar = useRef<HTMLElement>(null);
  const mobileSearchButton = useRef<HTMLButtonElement>(null);
  const accountButton = useRef<HTMLButtonElement>(null);
  const previousScreen = useRef(screen);

  const profiles = useResource(api.profiles, [api], 15_000);
  const cameras = useResource(api.cameras, [api], 15_000);
  const unread = useResource(api.unreadNotifications, [api], 30_000);
  const features = useResource(api.features, [api], 30_000);
  const profileList = profiles.error ? undefined : profiles.data;
  const profile = profileList?.find((item) => item.id === selectedProfile) ?? profileList?.[0];
  const careProfile = profileList?.find((item) => item.id === careRoute?.profileId);
  const cameraList = cameras.data;
  const preferredCamera = cameraList?.find((item) => item.id === cameraPreference?.cameraId);
  const overviewCamera = preferredCamera ?? cameraList?.find((item) => item.enabled) ?? cameraList?.[0];
  const onCameraList = screen === "camera";
  const onCameraLive = screen === "camera-live";
  const inCameraSection = onCameraList || onCameraLive;
  const owner = profile?.ownerAccountId === session.user.id;
  const pageTitle = onCameraList ? "Danh sách camera" : onCameraLive ? "Camera trực tiếp"
    : navigation.find((item) => item.id === screen)?.label ?? (careRoute ? careLabels[careRoute.area] : "Thông báo");

  const query = searchable(search.trim());
  const profileResults = query ? profileList?.filter((item) => searchable(item.fullName).includes(query)).slice(0, 5) ?? [] : [];
  const cameraResults = query ? cameraList?.filter((item) => searchable(item.name).includes(query)).slice(0, 5) ?? [] : [];

  useEffect(() => {
    if (previousScreen.current !== screen) heading.current?.focus({ preventScroll: true });
    previousScreen.current = screen;
  }, [screen]);
  useEffect(() => {
    if (mobileNav) closeNavButton.current?.focus();
  }, [mobileNav]);
  useEffect(() => {
    const mobile = window.matchMedia("(max-width: 900px)");
    function closeOnDesktop() {
      if (mobile.matches) return;
      if (mobileNav) (sidebar.current?.querySelector<HTMLButtonElement>("[aria-current='page']")
        ?? sidebar.current?.querySelector<HTMLButtonElement>(".nav-link"))?.focus();
      setMobileNav(false);
      setMobileSearch(false);
    }
    mobile.addEventListener("change", closeOnDesktop);
    return () => mobile.removeEventListener("change", closeOnDesktop);
  }, [mobileNav]);
  useEffect(() => {
    function followCareLink() {
      const route = readCareRoute();
      setCareRoute(route);
      if (route) { setSelectedProfile(route.profileId); setScreen("care"); }
      else if (location.hash === "#notifications") setScreen("notifications");
      else setScreen((current) => current === "care" ? "profiles" : current);
    }
    window.addEventListener("hashchange", followCareLink);
    return () => window.removeEventListener("hashchange", followCareLink);
  }, []);

  useEffect(() => {
    try {
      if (cameraPreference) window.localStorage.setItem(preferenceKey, JSON.stringify(cameraPreference));
      else window.localStorage.removeItem(preferenceKey);
    } catch {
      // The current tab retains the selection even without browser storage.
    }
  }, [preferenceKey, cameraPreference]);

  function closeMenus() {
    setMobileNav(false);
    setMobileSearch(false);
    setShowAccount(false);
    setSearch("");
  }

  function dismissNav() {
    setMobileNav(false);
    window.requestAnimationFrame(() => mobileMenu.current?.focus());
  }

  function handleKeys(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key === "Escape" && (mobileNav || mobileSearch || showAccount || search)) {
      event.preventDefault();
      if (mobileNav) dismissNav();
      else if (showAccount) accountButton.current?.focus();
      else if (mobileSearch) mobileSearchButton.current?.focus();
      else searchInput.current?.focus();
      closeMenus();
    }
    if (mobileNav && event.key === "Tab") {
      const first = closeNavButton.current;
      const last = sidebar.current?.querySelector<HTMLButtonElement>(".nav-link:last-child");
      if (event.shiftKey && document.activeElement === first && last) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first?.focus();
      }
    }
  }

  function navigate(next: Screen) {
    if (next === screen && mobileNav) {
      window.requestAnimationFrame(() => heading.current?.focus({ preventScroll: true }));
    }
    setScreen(next);
    if (next !== "care") {
      setCareRoute(undefined);
      if (readCareRoute() || (location.hash === "#notifications" && next !== "notifications")) {
        window.history.replaceState(null, "", location.pathname + location.search);
      }
    }
    setDraft(undefined);
    setFeedback(undefined);
    closeMenus();
    window.scrollTo(0, 0);
  }
  function openCare(route: CareRoute) {
    setSelectedProfile(route.profileId);
    setCareRoute(route);
    window.history.replaceState(null, "", careHash(route));
    navigate("care");
  }
  function careFor(area: CareArea) {
    if (profile) openCare({ area, profileId: profile.id });
    else openProfiles();
  }

  function openCamera(id: string) {
    setCameraView((current) => current + 1);
    setCameraPreference({ cameraId: id, playing: true });
    navigate("camera-live");
  }

  function selectProfile(id: string) {
    setSelectedProfile(id);
    setDraft(undefined);
    setFeedback(undefined);
  }

  function openProfiles(id?: string) {
    if (id) selectProfile(id);
    navigate("profiles");
  }

  function addProfile() {
    navigate("profiles");
    setDraft("new");
  }

  function profileSaved(saved: Profile) {
    selectProfile(saved.id);
    profiles.update((items) => {
      const list = items ?? [];
      return list.some((item) => item.id === saved.id) ? list.map((item) => item.id === saved.id ? saved : item) : [saved, ...list];
    });
  }

  async function deleteProfile(target: Profile) {
    await api.deleteProfile(target.id);
    profiles.update((items) => (items ?? []).filter((item) => item.id !== target.id));
    cameras.update((items) => (items ?? []).filter((item) => item.profileId !== target.id));
    selectProfile("");
    unread.refresh();
    setFeedback({ text: `Đã xóa hồ sơ ${target.fullName}.`, success: true });
  }

  function cameraSaved(saved: Camera, editing: boolean) {
    cameras.update((items) => {
      const list = items ?? [];
      return list.some((item) => item.id === saved.id) ? list.map((item) => item.id === saved.id ? saved : item) : [saved, ...list];
    });
    setFeedback({ text: editing ? "Đã cập nhật cấu hình camera." : "Đã thêm camera.", success: true });
  }

  function cameraRemoved(target: Camera, deleted: boolean) {
    cameras.update((items) => (items ?? []).filter((item) => item.id !== target.id));
    setCameraPreference((current) => current?.cameraId === target.id ? undefined : current);
    navigate("camera");
    setFeedback({ text: deleted ? "Đã xóa camera." : "Camera không còn tồn tại hoặc không còn quyền quản lý.", success: deleted });
  }

  function logout() {
    setSigningOut(true);
    void disableLocalPush().catch(() => {}).then(() => api.logout()).catch(() => {});
  }

  return (
    <div className="app-shell" onKeyDown={handleKeys}>
      <a className="skip-link" inert={mobileNav} href="#main-content" onClick={(event) => { event.preventDefault(); heading.current?.focus(); }}>Đến nội dung chính</a>
      {mobileNav && <div aria-hidden="true" className="mobile-scrim" onClick={dismissNav} />}
      <aside id="main-sidebar" ref={sidebar} className={`sidebar${mobileNav ? " sidebar-open" : ""}`}
        role={mobileNav ? "dialog" : undefined} aria-modal={mobileNav || undefined} aria-label={mobileNav ? "Menu chính" : undefined}>
        <div className="sidebar-top">
          <Brand />
          <button ref={closeNavButton} className="icon-button close-nav" aria-label="Đóng menu" onClick={dismissNav}><Icon name="close" /></button>
        </div>
        <nav className="main-nav" aria-label="Menu chính">
          {navigation.map(({ id, label, icon }) => {
            const current = id === "camera" ? inCameraSection : screen === id;
            return <button key={id} onClick={() => navigate(id)}
              className={`nav-link${current ? " nav-link-active" : ""}`} aria-current={current ? "page" : undefined}>
              <Icon name={icon} /><span>{label}</span>
            </button>;
          })}
        </nav>
        <div className="sidebar-foot" role="status">
          <span className={`online-dot${profileList ? " is-online" : profiles.error ? " is-offline" : ""}`} />
          {profiles.error ? "Kết nối bị gián đoạn" : profileList ? "Đã kết nối" : "Đang kết nối…"}
        </div>
      </aside>

      <div className="main-area" inert={mobileNav}>
        <header className="topbar">
          <div className="topbar-leading">
            <button ref={mobileMenu} className="icon-button mobile-menu" aria-label="Mở menu" aria-controls="main-sidebar" aria-expanded={mobileNav}
              onClick={() => { closeMenus(); setMobileNav(true); }}><Icon name="menu" size={20} /> Menu</button>
            <span className="mobile-brand">S-Healthy</span>
            <div className="breadcrumb">Gia đình <span aria-hidden="true">/</span> <strong>{pageTitle}</strong></div>
          </div>
          <div className="topbar-actions">
            <button ref={mobileSearchButton} className="icon-button mobile-search-button" aria-label={mobileSearch ? "Đóng tìm kiếm" : "Mở tìm kiếm"}
              aria-controls="header-search" aria-expanded={mobileSearch}
              onClick={() => {
                setMobileSearch(!mobileSearch);
                if (mobileSearch) setSearch("");
                else { setShowAccount(false); window.requestAnimationFrame(() => searchInput.current?.focus()); }
              }}><Icon name="search" size={17} /></button>
            <div id="header-search" className={`search-wrap${mobileSearch ? " mobile-search-open" : ""}`}>
              <label className="search-box"><Icon name="search" size={17} /><input type="search" ref={searchInput} aria-label="Tìm kiếm hồ sơ hoặc camera"
                placeholder="Tìm hồ sơ, camera…" value={search} onChange={(event) => { setSearch(event.target.value); setShowAccount(false); }} /></label>
              {query && <div className="search-results" aria-label="Kết quả tìm kiếm">
                {profileResults.map((item) => <button key={item.id} onClick={() => openProfiles(item.id)}><Icon name="users" />{item.fullName}</button>)}
                {cameraResults.map((item) => <button key={item.id} onClick={() => openCamera(item.id)}><Icon name="camera" />{item.name}</button>)}
                {!profileResults.length && !cameraResults.length && <p role="status">Không tìm thấy hồ sơ hoặc camera.</p>}
              </div>}
            </div>
            <button className="icon-button notification-button" aria-label={!unread.error && unread.data?.totalElements ? "Thông báo, có mục chưa đọc" : "Thông báo"}
              aria-current={screen === "notifications" ? "page" : undefined}
              onClick={() => { unread.refresh(); navigate("notifications"); }}>
              <Icon name="bell" size={19} />{!unread.error && !!unread.data?.totalElements && <i aria-hidden="true" />}
            </button>
            <div className="profile-wrap">
              <button ref={accountButton} className="profile-button" aria-label="Menu tài khoản" aria-expanded={showAccount}
                onClick={() => { setShowAccount(!showAccount); setMobileSearch(false); setSearch(""); }}>
                <span className="user-avatar"><Icon name="user" /></span><span className="profile-name">{session.user.fullName}</span><Icon name="chevron" size={15} />
              </button>
              {showAccount && <div className="profile-menu">
                <p>{session.user.email}</p>
                <button onClick={() => navigate("account")}><Icon name="user" size={15} /> Tài khoản</button>
                <button disabled={signingOut} onClick={logout}><Icon name="logout" size={15} /> {signingOut ? "Đang đăng xuất…" : "Đăng xuất"}</button>
              </div>}
            </div>
          </div>
        </header>

        <main id="main-content" className="page-content">
          <div className="page-heading">
            <div><h1 ref={heading} tabIndex={-1}>{pageTitle}</h1><p>{descriptions[screen]}</p></div>
            {screen === "overview" && <div className="overview-date"><Icon name="clock" size={16} />{today.format(new Date())}</div>}
          </div>
          {profiles.error && <LoadError title="Không tải được hồ sơ" message={profiles.error} retry={profiles.refresh} />}
          {feedback && <p className={feedback.success ? "success-text page-feedback" : "field-note page-feedback"} role="status">{feedback.text}</p>}
          {screen === "overview" && <DashboardOverview key={profile?.id} api={api} profile={profile} profiles={profileList} profileError={profiles.error}
            camera={overviewCamera} cameras={cameraList} cameraError={cameras.error} accountId={session.user.id} addProfile={addProfile}
            openProfiles={openProfiles} openCameraList={() => navigate("camera")} openCamera={openCamera} openAlerts={() => navigate("alerts")}
            openContacts={() => navigate("contacts")} openAccount={() => navigate("account")} />}

          {screen === "profiles" && <div className="profile-layout">
            <section className="panel">
              <PanelHeading title="Danh sách hồ sơ" action={<button className="primary-button" onClick={addProfile}><Icon name="plus" size={16} /> Thêm hồ sơ</button>} />
              {profileList?.length === 0 && <EmptyState icon="users" title="Chưa có hồ sơ người thân">Thêm hồ sơ để bắt đầu lưu thông tin chăm sóc.</EmptyState>}
              {!profileList && !profiles.error && <p className="field-note" role="status">Đang tải hồ sơ…</p>}
              {!!profileList?.length && <ProfileList profiles={profileList} selectedId={profile?.id} accountId={session.user.id} select={selectProfile} />}
            </section>
            {draft ? <ProfileForm key={draft === "new" ? draft : draft.id} api={api} profile={draft === "new" ? undefined : draft}
              cancel={() => setDraft(undefined)} onSave={profileSaved} /> : profile && <ProfileDetails key={profile.id} api={api} profile={profile} owner={owner}
              edit={() => setDraft(profile)} remove={() => deleteProfile(profile)} openCare={careFor}
              showShifts={features.data?.institutionalCareEnabled === true && !features.error} />}
          </div>}

          {inCameraSection && <>
            {cameras.error && <LoadError title="Không tải được camera" message={cameras.error} retry={cameras.refresh} />}
            {!cameras.error && !cameraList && <p className="field-note" role="status">Đang tải camera…</p>}
          </>}
          {onCameraLive && cameraList && !preferredCamera && <section className="panel">
            <EmptyState icon="camera" title="Camera không còn khả dụng" action={
              <button className="outline-button" onClick={() => navigate("camera")}>Quay lại danh sách camera</button>} />
          </section>}
          {cameraList && !signingOut && <CameraManagement api={api}
            token={session.accessToken} accountId={session.user.id} camera={preferredCamera} cameras={cameraList}
            view={onCameraList ? "list" : onCameraLive ? "detail" : "hidden"}
            startRequest={cameraPreference?.playing ? cameraView : undefined}
            backToCameras={() => navigate("camera")}
            playbackChanged={(id, playing) => {
              setCameraPreference((current) => current?.cameraId === id ? { cameraId: id, playing } : current);
            }}
            select={openCamera} saved={cameraSaved} removed={cameraRemoved} />}

          {screen === "contacts" && (profile ? <Contacts key={profile.id} api={api} profile={profile} owner={owner} /> : profileList ? <section className="panel">
            <EmptyState icon="help" title="Chưa có hồ sơ người thân" action={
              <button className="primary-button" onClick={addProfile}><Icon name="plus" size={16} /> Thêm hồ sơ</button>}>
              Thêm hồ sơ để thiết lập liên hệ khẩn cấp.
            </EmptyState>
          </section> : !profiles.error && <p className="field-note" role="status">Đang tải hồ sơ…</p>)}

          {screen === "alerts" && <AiAlerts api={api} profiles={profileList ?? []} accountId={session.user.id}
            openIncidents={() => careFor("incidents")} />}

          {screen === "care" && careRoute && <>
            <div className="record-actions">
              <button className="outline-button" onClick={() => openProfiles(careProfile?.id)}>Quay lại hồ sơ</button>
              {careProfile && <strong>{careProfile.fullName} · {careProfile.ownerAccountId === session.user.id ? "Chủ hồ sơ" : "Được chia sẻ"}</strong>}
            </div>
            {!profileList && !profiles.error && <p role="status">Đang tải hồ sơ…</p>}
            {profileList && !careProfile && <p role="alert" className="notice">Hồ sơ không tồn tại hoặc bạn không còn quyền truy cập.</p>}
            {careProfile && (careRoute.area === "shifts" && (!features.data?.institutionalCareEnabled || features.error)
              ? features.error ? <LoadError message={features.error} retry={features.refresh} />
                : <p role="status">{features.data ? "Tính năng ca chăm sóc đang tắt." : "Đang kiểm tra cấu hình…"}</p>
              : <ProfileCare key={careHash(careRoute)} api={api} profile={careProfile} accountId={session.user.id} route={careRoute} />)}
          </>}

          {screen === "notifications" && <Notifications api={api} profiles={profileList} onRead={unread.refresh} openCare={openCare}
            openAlerts={() => navigate("alerts")} />}

          {screen === "account" && <div className="panel-stack account-layout"><section className="panel account-panel">
            <PanelHeading title="Thông tin tài khoản" action={<span className="pill pill-good">Đang đăng nhập</span>} />
            <dl className="profile-details">
              <div><dt>Họ và tên</dt><dd>{session.user.fullName}</dd></div>
              <div><dt>Email</dt><dd>{session.user.email}</dd></div>
              <div><dt>Phiên hết hạn</dt><dd>{formatDate(session.expiresAt)}</dd></div>
            </dl>
            <button className="outline-button profile-edit" disabled={signingOut} onClick={logout}><Icon name="logout" size={15} /> {signingOut ? "Đang đăng xuất…" : "Đăng xuất"}</button>
          </section><BrowserPushSettings api={api} /></div>}
        </main>
      </div>
    </div>
  );
}
