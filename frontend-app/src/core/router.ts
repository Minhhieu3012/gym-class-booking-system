// SPA Router — History API, Auth Guard, Theme Switcher
import { isAuthenticated, hasRole, getStoredUser } from "./api";
import type { UserRole } from "../models/auth";

// Lazy page loaders — route-level code splitting
const loadMemberSchedulePage = () => import("../pages/member/schedule");
const loadLoginPage = () => import("../pages/auth/login");
const loadRegisterPage = () => import("../pages/auth/register");
const loadRegisterTrainerPage = () => import("../pages/auth/register-trainer");
const loadForgotPasswordPage = () => import("../pages/auth/forgot-password");
const loadResetPasswordPage = () => import("../pages/auth/reset-password");
const loadLandingPage = () => import("../pages/public/landing");
const loadProfilePage = () => import("../pages/account/profile");
const loadChangePasswordPage = () => import("../pages/account/change-password");
const loadRoomsPage = () => import("../pages/admin/rooms");
const loadClassSchedulePage = () => import("../pages/admin/classes");
const loadClassTypesPage = () => import("../pages/admin/class-types");
const loadPackagesPage = () => import("../pages/admin/packages");
const loadDashboardPage = () => import("../pages/admin/dashboard");
const loadUsersPage = () => import("../pages/admin/users");
const loadTrainersPage = () => import("../pages/admin/trainers");
const loadReviewsPage = () => import("../pages/admin/reviews");
const loadTransactionsPage = () => import("../pages/admin/transactions");
const loadMemberPackagesPage = () => import("../pages/member/packages");
const loadMemberClassesPage = () => import("../pages/member/class-list");
const loadMemberPTBookingPage = () => import("../pages/member/pt-booking");
const loadMemberMyBookingsPage = () => import("../pages/member/my-bookings");
const loadChatPage = () => import("../pages/shared/chat");
const loadTrainerPTRequestsPage = () => import("../pages/trainer/pt-requests");
const loadTrainerTimeSlotsPage = () => import("../pages/trainer/time-slots");
const loadTrainerAttendancePage = () => import("../pages/trainer/attendance");
const loadTrainerProgressNotesPage = () =>
  import("../pages/trainer/progress-notes");
import { initNotification } from "../components/notification-popover";

// Types
export interface PageModule {
  render: () => string | Promise<string>;
  init?: () => void | Promise<void>;
}

export interface Route {
  path: string;
  load: () => Promise<PageModule>;
  requiresAuth: boolean;
  roles?: UserRole[];
}

// Route definitions
const routes: Route[] = [
  {
    path: "/forgot-password",
    requiresAuth: false,
    load: loadForgotPasswordPage,
  },
  {
    path: "/reset-password",
    requiresAuth: false,
    load: loadResetPasswordPage,
  },
  {
    path: "/",
    requiresAuth: false,
    load: loadLandingPage,
  },
  {
    path: "/login",
    requiresAuth: false,
    load: loadLoginPage,
  },
  {
    path: "/auth/login.html",
    requiresAuth: false,
    load: loadLoginPage,
  },
  {
    path: "/auth/login",
    requiresAuth: false,
    load: loadLoginPage,
  },
  {
    path: "/register",
    requiresAuth: false,
    load: loadRegisterPage,
  },
  {
    path: "/auth/register",
    requiresAuth: false,
    load: loadRegisterPage,
  },
  {
    path: "/auth/register.html",
    requiresAuth: false,
    load: loadRegisterPage,
  },
  {
    path: "/register-trainer",
    requiresAuth: false,
    load: loadRegisterTrainerPage,
  },
  {
    path: "/profile",
    requiresAuth: true,
    load: loadProfilePage,
  },
  {
    path: "/profile.html",
    requiresAuth: true,
    load: loadProfilePage,
  },
  {
    path: "/public/profile.html",
    requiresAuth: true,
    load: loadProfilePage,
  },
  {
    path: "/change-password",
    requiresAuth: true,
    load: loadChangePasswordPage,
  },
  {
    path: "/member/packages",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberPackagesPage,
  },
  {
    path: "/member/packages.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberPackagesPage,
  },
  {
    path: "/member/classes",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberClassesPage,
  },
  {
    path: "/member/classes.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberClassesPage,
  },
  {
    path: "/member/class-list",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberClassesPage,
  },
  {
    path: "/member/class-list.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberClassesPage,
  },
  {
    path: "/member/pt-booking",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberPTBookingPage,
  },
  {
    path: "/member/pt-booking.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberPTBookingPage,
  },
  {
    path: "/member/my-bookings",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberMyBookingsPage,
  },
  {
    path: "/member/my-bookings.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberMyBookingsPage,
  },
  {
    path: "/my-bookings.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberMyBookingsPage,
  },
  {
    path: "/member/schedule",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberSchedulePage,
  },
  {
    path: "/member/schedule.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN"],
    load: loadMemberSchedulePage,
  },
  {
    path: "/member/chat",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN", "TRAINER"],
    load: loadChatPage,
  },
  {
    path: "/member/chat.html",
    requiresAuth: true,
    roles: ["MEMBER", "ADMIN", "TRAINER"],
    load: loadChatPage,
  },
  {
    path: "/trainer/pt-requests",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerPTRequestsPage,
  },
  {
    path: "/trainer/pt-requests.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerPTRequestsPage,
  },
  {
    path: "/trainer",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerTimeSlotsPage,
  },
  {
    path: "/trainer/dashboard",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerTimeSlotsPage,
  },
  {
    path: "/trainer/dashboard.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerTimeSlotsPage,
  },
  {
    path: "/trainer/time-slots",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerTimeSlotsPage,
  },
  {
    path: "/trainer/time-slots.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerTimeSlotsPage,
  },
  {
    path: "/trainer/attendance",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerAttendancePage,
  },
  {
    path: "/trainer/attendance.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerAttendancePage,
  },
  {
    path: "/attendance.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerAttendancePage,
  },
  {
    path: "/trainer/progress-notes",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerProgressNotesPage,
  },
  {
    path: "/trainer/progress-notes.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerProgressNotesPage,
  },
  {
    path: "/progress-notes.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadTrainerProgressNotesPage,
  },
  {
    path: "/trainer/chat",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadChatPage,
  },
  {
    path: "/trainer/chat.html",
    requiresAuth: true,
    roles: ["TRAINER"],
    load: loadChatPage,
  },
  {
    path: "/admin/dashboard",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadDashboardPage,
  },
  {
    path: "/admin/dashboard.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadDashboardPage,
  },
  {
    path: "/admin/users",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadUsersPage,
  },
  {
    path: "/admin/users.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadUsersPage,
  },
  {
    path: "/admin/trainers",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadTrainersPage,
  },
  {
    path: "/admin/trainers.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadTrainersPage,
  },
  {
    path: "/admin/reviews",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadReviewsPage,
  },
  {
    path: "/admin/reviews.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadReviewsPage,
  },
  {
    path: "/admin/rooms",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadRoomsPage,
  },
  {
    path: "/admin/rooms.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadRoomsPage,
  },
  {
    path: "/admin/class-types",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadClassTypesPage,
  },
  {
    path: "/admin/class-types.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadClassTypesPage,
  },
  {
    path: "/admin/classes",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadClassSchedulePage,
  },
  {
    path: "/admin/packages",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadPackagesPage,
  },
  {
    path: "/admin/packages.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadPackagesPage,
  },
  {
    path: "/admin/transactions",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadTransactionsPage,
  },
  {
    path: "/admin/transactions.html",
    requiresAuth: true,
    roles: ["ADMIN"],
    load: loadTransactionsPage,
  },
];

// Monotonic navigation counter to prevent stale async route chunks from overwriting newer navigations
let navigationVersion = 0;

// 404 view
function view404(): string {
  return `
    <section class="container py-5 text-center">
      <h1 style="font-size:6rem;font-weight:800;color:var(--color-primary)">404</h1>
      <p class="fs-5 text-neutral mb-4">Không tìm thấy trang bạn yêu cầu.</p>
      <a href="/" data-link class="btn-brand">Về trang chủ</a>
    </section>`;
}

// Route chunk load error fallback view
function renderLoadError(appRoot: HTMLDivElement): void {
  applyTheme("");
  appRoot.innerHTML = `
    <section class="container py-5 text-center">
      <h2 class="fw-bold mb-3" style="color:var(--color-primary)">Không thể tải trang</h2>
      <p class="fs-6 text-neutral mb-4">Đã xảy ra lỗi khi tải nội dung. Vui lòng kiểm tra kết nối mạng và thử lại.</p>
      <div class="d-flex justify-content-center gap-2">
        <button type="button" id="btn-route-reload" class="btn-brand">Tải lại trang</button>
        <a href="/" data-link class="btn-brand-outline">Về trang chủ</a>
      </div>
    </section>`;
  appRoot
    .querySelector<HTMLButtonElement>("#btn-route-reload")
    ?.addEventListener("click", () => window.location.reload());
}

const guestOnlyPaths = [
  "/login",
  "/auth/login",
  "/auth/login.html",
  "/register",
  "/auth/register",
  "/auth/register.html",
  "/register-trainer",
];

const landingByRole: Record<UserRole, string> = {
  ADMIN: "/admin/dashboard.html",
  TRAINER: "/trainer/time-slots.html",
  MEMBER: "/member/class-list.html",
};

export function getPostLoginPath(role: UserRole | undefined, redirect: string | null): string {
  const fallback = role ? landingByRole[role] ?? "/" : "/";
  if (!redirect?.startsWith("/")) return fallback;

  try {
    const target = new URL(redirect, window.location.origin);
    if (target.origin !== window.location.origin || guestOnlyPaths.includes(target.pathname)) {
      return fallback;
    }

    const route = routes.find((item) => item.path === target.pathname);
    if (!route || (route.roles?.length && (!role || !route.roles.includes(role)))) {
      return fallback;
    }

    return target.pathname + target.search + target.hash;
  } catch {
    return fallback;
  }
}

export function checkAdminRouteGuard(
  pathname: string = window.location.pathname,
): boolean {
  if (pathname.includes("/admin/")) {
    const user = getStoredUser();
    if (!user || user.role !== "ADMIN") {
      window.location.href = "/auth/login.html";
      return false;
    }
  }
  return true;
}

export function checkTrainerRouteGuard(
  pathname: string = window.location.pathname,
): boolean {
  if (
    pathname.includes("/trainer/") ||
    pathname === "/attendance.html" ||
    pathname === "/progress-notes.html"
  ) {
    const user = getStoredUser();
    if (!user || user.role !== "TRAINER") {
      window.location.href = "/auth/login.html";
      return false;
    }
  }
  return true;
}

// Theme Switcher — gắn / gỡ class .admin-theme và .gym-chat-app trên <body>
function applyTheme(path: string): void {
  if (path.startsWith("/admin")) {
    document.body.classList.add("admin-theme");
  } else {
    document.body.classList.remove("admin-theme");
  }

  if (path.includes("/chat")) {
    document.body.classList.add("gym-chat-app");
  } else {
    document.body.classList.remove("gym-chat-app");
  }
}

// navigate — thay đổi URL không reload trang
export function navigate(path: string): void {
  const pathname = new URL(path, window.location.href).pathname;
  if (!checkAdminRouteGuard(pathname) || !checkTrainerRouteGuard(pathname)) {
    return;
  }
  window.history.pushState({}, "", path);
  handleRoute();
}

// Core route matching & rendering
async function handleRoute(): Promise<void> {
  const navId = ++navigationVersion;
  const pathname = window.location.pathname;

  // --- Chặn ngay các trang /admin/ nếu không phải ADMIN ---
  if (!checkAdminRouteGuard(pathname)) {
    return;
  }

  // --- Chặn ngay các trang /trainer/ nếu không phải TRAINER ---
  if (!checkTrainerRouteGuard(pathname)) {
    return;
  }

  const appRoot = document.querySelector<HTMLDivElement>("#app");
  if (!appRoot) return;

  // Tìm route khớp
  const route = routes.find((r) => r.path === pathname);

  // --- 404 ---
  if (!route) {
    applyTheme("");
    appRoot.innerHTML = view404();
    return;
  }

  // --- Chặn user đã đăng nhập vào /login hoặc /register ---
  if (guestOnlyPaths.includes(pathname) && isAuthenticated()) {
    navigate("/");
    return;
  }

  // --- Auth Guard ---
  if (route.requiresAuth && !isAuthenticated()) {
    // Lưu lại đích đến để redirect-back sau khi đăng nhập
    navigate(`/login?redirect=${encodeURIComponent(pathname)}`);
    return;
  }

  // --- Role Guard ---
  if (route.roles && route.roles.length > 0) {
    if (!isAuthenticated() || !hasRole(...route.roles)) {
      navigate("/");
      return;
    }
  }

  // --- Lazy load route module ---
  let pageModule: PageModule;
  try {
    pageModule = await route.load();
  } catch (error) {
    console.error(`Lỗi tải trang "${pathname}":`, error);
    if (navId !== navigationVersion) return;
    renderLoadError(appRoot);
    return;
  }

  if (navId !== navigationVersion) return;

  // --- Render ---
  let html: string;
  try {
    html = await pageModule.render();
  } catch (error) {
    console.error(`Lỗi hiển thị trang "${pathname}":`, error);
    if (navId !== navigationVersion) return;
    renderLoadError(appRoot);
    return;
  }

  if (navId !== navigationVersion) return;

  applyTheme(pathname);
  appRoot.innerHTML = html;

  // --- Dynamic Scripts: Kích hoạt thẻ script nhúng trong HTML (nếu có) ---
  const scripts = appRoot.querySelectorAll<HTMLScriptElement>("script");
  scripts.forEach((oldScript) => {
    const newScript = document.createElement("script");
    Array.from(oldScript.attributes).forEach((attr) =>
      newScript.setAttribute(attr.name, attr.value),
    );
    if (oldScript.src) {
      newScript.src = oldScript.src;
    } else {
      newScript.textContent = oldScript.textContent;
    }
    oldScript.parentNode?.replaceChild(newScript, oldScript);
  });

  // Khởi tạo notification bell & popover ngay sau khi mount DOM
  initNotification();

  // --- Init (gắn event, khởi tạo component sau khi DOM sẵn) ---
  if (pageModule.init) {
    try {
      await pageModule.init();
    } catch (error) {
      console.error(`Lỗi khởi tạo trang "${pathname}":`, error);
    }
    if (navId !== navigationVersion) return;
  }
}

export function initRouter(): void {
  window.addEventListener("popstate", handleRoute);
  if (!checkAdminRouteGuard() || !checkTrainerRouteGuard()) {
    return;
  }
  handleRoute();
}

// Kiểm tra ngay khi khởi động
if (typeof window !== "undefined") {
  checkAdminRouteGuard();
  checkTrainerRouteGuard();
}
