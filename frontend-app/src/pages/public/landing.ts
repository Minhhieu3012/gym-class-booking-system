import { isAuthenticated, hasRole } from "../../core/api";
import { trainerService } from "../../services/trainer.service";
import { reviewService } from "../../services/review.service";
import { classTypeService } from "../../services/admin-core.service";
import type { Trainer } from "../../models/trainer";
import type { Review } from "../../models/review";
import defaultAvatar from "../../assets/img/avatar-user-default.jpg";
import template from "./landing.html?raw";
import "./landing.css";

export function render(): string {
  return template;
}

export function init(): void {
  setupNavbarNavigation();
  setupCtaContainer();
  loadLandingClassTypes();
  loadLandingTrainers();
  loadLandingreview();
}

/**
 * Xử lý cuộn trang mượt mà cho thanh Navbar và tự động thu gọn menu trên mobile
 */
function setupNavbarNavigation(): void {
  const navCollapse = document.querySelector<HTMLDivElement>("#landingNavbar");
  const navLinks = document.querySelectorAll<HTMLAnchorElement>(
    ".landing-nav-link, #logo-link",
  );

  navLinks.forEach((link) => {
    link.addEventListener("click", (e: MouseEvent) => {
      const href = link.getAttribute("href");
      if (href && href.startsWith("#")) {
        e.preventDefault();
        const targetId = href.substring(1);
        const targetElement = document.getElementById(targetId);

        if (targetElement) {
          // Cuộn mượt với tính năng offset của CSS scroll-padding-top
          targetElement.scrollIntoView({ behavior: "smooth" });
          history.pushState(null, "", href);
        }

        // Tự động đóng navbar collapse trên di động
        if (navCollapse && navCollapse.classList.contains("show")) {
          if (
            typeof (window as any).bootstrap !== "undefined" &&
            (window as any).bootstrap.Collapse
          ) {
            const bsCollapse = (window as any).bootstrap.Collapse.getInstance(
              navCollapse,
            );
            if (bsCollapse) {
              bsCollapse.hide();
            } else {
              navCollapse.classList.remove("show");
            }
          } else {
            navCollapse.classList.remove("show");
          }
        }
      }
    });
  });
}

/**
 * Tải danh sách Bộ môn lớp nhóm từ Database và hiển thị lên giao diện
 */
async function loadLandingClassTypes(): Promise<void> {
  const container = document.querySelector<HTMLDivElement>(
    "#landing-programs-container",
  );
  if (!container) return;

  try {
    const res: any = await classTypeService.getPublicClassTypes({ size: 8 });
    const classTypes = Array.isArray(res) ? res : (res?.content ?? []);

    if (classTypes.length === 0) {
      container.innerHTML = `
        <div class="col-12 text-center py-4 text-neutral">
          <p class="mb-0">Danh sách bộ môn đang được cập nhật. Vui lòng quay lại sau!</p>
        </div>
      `;
      return;
    }

    const badges = [
      {
        badge: "bg-danger-subtle text-danger",
        tag: "NĂNG LƯỢNG CAO",
        icon: "bi-fire text-danger",
      },
      {
        badge: "bg-success-subtle text-success",
        tag: "SỨC MẠNH",
        icon: "bi-trophy text-success",
      },
      {
        badge: "bg-warning-subtle text-warning-emphasis",
        tag: "ĐỐI KHÁNG",
        icon: "bi-shield-shaded text-warning-emphasis",
      },
      {
        badge: "bg-info-subtle text-info-emphasis",
        tag: "DẺO DAI",
        icon: "bi-heart-pulse text-info-emphasis",
      },
    ];

    container.innerHTML = classTypes
      .map((ct: any, idx: number) => {
        const style = badges[idx % badges.length];
        const desc = ct.description
          ? escapeHtml(ct.description)
          : "Lộ trình tập luyện chuyên sâu cùng huấn luyện viên đạt chuẩn.";

        return `
          <div class="col-12 col-md-6 col-lg-3">
            <div class="card-theme h-100 p-4 d-flex flex-column justify-content-between shadow-theme-sm">
              <div>
                <div class="d-flex justify-content-between align-items-center mb-3">
                  <span class="badge ${style.badge} fw-bold px-2 py-1 fs-8">${style.tag}</span>
                  <i class="bi ${style.icon} fs-5"></i>
                </div>
                <h3 class="fw-bold text-secondary-theme fs-5 mb-2">
                  ${escapeHtml(ct.name)}
                </h3>
                <p class="text-neutral fs-7 mb-4">
                  ${desc}
                </p>
              </div>
              <div class="d-flex justify-content-between align-items-center pt-3 border-top border-theme">
                <span class="text-neutral fs-8 fw-semibold">LỚP NHÓM</span>
                <span class="badge bg-light text-secondary border border-theme">HOẠT ĐỘNG</span>
              </div>
            </div>
          </div>
        `;
      })
      .join("");
  } catch (error) {
    console.error("Lỗi khi tải danh sách bộ môn cho landing page:", error);
    container.innerHTML = `
      <div class="col-12 text-center py-4 text-neutral">
        <p class="mb-0">Chưa thể tải danh sách bộ môn lúc này. Vui lòng thử lại sau.</p>
      </div>
    `;
  }
}

/**
 * Tải danh sách Huấn luyện viên từ Database và hiển thị lên giao diện
 */
async function loadLandingTrainers(): Promise<void> {
  const container = document.querySelector<HTMLDivElement>(
    "#landing-trainers-container",
  );
  if (!container) return;

  try {
    const res: any = await trainerService.getTrainers({
      status: "ACTIVE",
      size: 6,
    });

    let trainers: Trainer[] = [];
    if (res && Array.isArray(res.content)) {
      trainers = res.content;
    } else if (Array.isArray(res)) {
      trainers = res;
    }

    if (trainers.length === 0) {
      container.innerHTML = `
        <div class="col-12 text-center py-4 text-neutral">
          <p class="mb-0">Đội ngũ Huấn luyện viên đang cập nhật thông tin mới. Vui lòng quay lại sau!</p>
        </div>
      `;
      return;
    }

    container.innerHTML = trainers
      .map((trainer) => {
        const avatar = escapeHtml(landingAvatarUrl(trainer.avatarUrl) ?? defaultAvatar);

        const specialization =
          trainer.specialization && trainer.specialization.trim() !== ""
            ? escapeHtml(trainer.specialization)
            : "Chuyên gia Thể hình & Thể lực";

        const bio =
          trainer.bio && trainer.bio.trim() !== ""
            ? escapeHtml(trainer.bio)
            : "HLV chuyên nghiệp với lộ trình đào tạo bài bản, đồng hành cùng bạn đạt được thể hình mơ ước.";

        const exp = trainer.experienceYears
          ? `${trainer.experienceYears}+ năm kinh nghiệm`
          : "HLV Chuyên nghiệp";

        const fee =
          trainer.hourlyFee !== undefined && trainer.hourlyFee !== null
            ? new Intl.NumberFormat("vi-VN").format(Number(trainer.hourlyFee)) +
              " đ/h"
            : "Theo gói tập";

        return `
          <div class="col-12 col-md-6 col-lg-3">
            <div class="card-theme p-4 h-100 d-flex flex-column justify-content-between shadow-theme-sm">
              <div>
                <div class="d-flex align-items-center gap-3 mb-3">
                  <div
                    class="landing-trainer-avatar rounded-circle overflow-hidden flex-shrink-0"
                    style="width: 64px; height: 64px"
                  >
                    <img
                      src="${avatar}"
                      alt="${escapeHtml(trainer.fullName)}"
                      class="w-100 h-100 object-fit-cover"
                    />
                  </div>
                  <div>
                    <h3 class="fw-bold text-secondary-theme fs-5 mb-0">
                      ${escapeHtml(trainer.fullName)}
                    </h3>
                    <span class="text-danger fw-semibold fs-8 text-uppercase">
                      ${specialization}
                    </span>
                  </div>
                </div>
                <p class="text-neutral fs-7 mb-4">
                  ${bio}
                </p>
              </div>
              <div class="d-flex justify-content-between align-items-center pt-3 border-top border-theme">
                <div class="d-flex align-items-center gap-1 text-warning fs-7">
                  <i class="bi bi-star-fill"></i>
                  <strong class="text-secondary-theme">5.0</strong>
                  <span class="text-neutral fs-8">(${exp})</span>
                </div>
                <span class="badge bg-success-subtle text-success">${fee}</span>
              </div>
            </div>
          </div>
        `;
      })
      .join("");
    addLandingAvatarFallbacks(container, ".landing-trainer-avatar img");
  } catch (error) {
    console.error("Lỗi khi tải danh sách HLV cho landing page:", error);
    container.innerHTML = `
      <div class="col-12 text-center py-4 text-neutral">
        <p class="mb-0">Chưa thể tải dữ liệu huấn luyện viên lúc này. Vui lòng thử lại sau.</p>
      </div>
    `;
  }
}

/**
 * Tải 3 đánh giá 5 sao từ Database và hiển thị trên 1 hàng ngang theo ảnh mẫu
 */
async function loadLandingreview(): Promise<void> {
  const container = document.querySelector<HTMLDivElement>(
    "#landing-review-container",
  );
  if (!container) return;

  try {
    const res: any = await reviewService.getAllReviews({
      rating: 5,
      hidden: false,
      size: 3,
    });

    let reviews: Review[] = [];
    if (res && Array.isArray(res.content)) {
      reviews = res.content;
    } else if (Array.isArray(res)) {
      reviews = res;
    }

    if (reviews.length === 0) {
      container.innerHTML = `
        <div class="col-12 text-center py-4 text-neutral">
          <p class="mb-0">Chưa có đánh giá nào từ hội viên.</p>
        </div>
      `;
      return;
    }

    // Lấy đúng tối đa 3 review 5 sao để hiển thị trên 1 hàng ngang
    const topThreeReviews = reviews.slice(0, 3);

    container.innerHTML = topThreeReviews
      .map((review) => {
        const avatar = escapeHtml(
          landingAvatarUrl(review.memberAvatar) ??
            landingAvatarUrl(review.member?.avatarUrl) ??
            defaultAvatar,
        );

        const memberName = review.memberName
          ? escapeHtml(review.memberName)
          : "Hội viên GYM HUB";

        const role =
          review.targetName && review.targetName !== "--"
            ? `Học viên ${escapeHtml(review.targetName)}`
            : "Hội viên thân thiết";

        const comment = review.comment
          ? escapeHtml(review.comment)
          : "Dịch vụ phòng tập rất tuyệt vời!";

        return `
          <div class="col-12 col-md-4">
            <div class="landing-testimonial-card shadow-theme-sm">
              <div class="landing-testimonial-avatar">
                <img
                  src="${avatar}"
                  alt="${memberName}"
                  loading="lazy"
                />
              </div>
              <h3 class="landing-testimonial-name">${memberName}</h3>
              <p class="landing-testimonial-role">${review.demo ? "Đánh giá mẫu" : role}</p>
              <div class="landing-testimonial-quote-wrap">
                <p class="landing-testimonial-quote">
                  <span class="landing-testimonial-quote-mark">“</span>${comment}
                </p>
              </div>
              <div class="landing-testimonial-stars">
                <i class="bi bi-star-fill"></i>
                <i class="bi bi-star-fill"></i>
                <i class="bi bi-star-fill"></i>
                <i class="bi bi-star-fill"></i>
                <i class="bi bi-star-fill"></i>
              </div>
            </div>
          </div>
        `;
      })
      .join("");
    addLandingAvatarFallbacks(container, ".landing-testimonial-avatar img");
  } catch (error) {
    console.error("Lỗi khi tải đánh giá review:", error);
    container.innerHTML = `
      <div class="col-12 text-center py-4 text-neutral">
        <p class="mb-0">Chưa thể tải đánh giá lúc này. Vui lòng thử lại sau.</p>
      </div>
    `;
  }
}

/**
 * Xử lý trạng thái nút kêu gọi hành động (CTA) và Đăng nhập / Profile
 */
function setupCtaContainer(): void {
  const ctaContainer = document.querySelector<HTMLDivElement>("#cta-container");
  if (!ctaContainer) return;

  const loginLink = document.querySelector<HTMLAnchorElement>(
    "#landing-login-link",
  );

  if (!isAuthenticated()) {
    // Guest: show Sign Up + Login buttons
    if (loginLink) {
      loginLink.href = "/auth/login.html";
      loginLink.textContent = "Đăng nhập";
    }
    ctaContainer.innerHTML = `
      <div class="d-flex flex-column flex-sm-row gap-3 w-100 mt-2">
        <a href="/auth/register.html" data-link class="btn-brand flex-fill justify-content-center py-3 px-4 shadow-lg text-center text-nowrap fw-bold" style="font-size: 1rem; letter-spacing: 0.04em">
          <i class="bi bi-lightning-charge-fill me-1 text-warning"></i> ĐĂNG KÝ NGAY →
        </a>
        <a href="/auth/login.html" data-link class="btn-brand-outline flex-fill justify-content-center py-3 px-4 text-center text-nowrap fw-bold" style="font-size: 1rem">
          <i class="bi bi-box-arrow-in-right me-1"></i> ĐĂNG NHẬP
        </a>
      </div>
    `;
    return;
  }

  // Authenticated: role-based CTA and navbar destination
  if (hasRole("ADMIN")) {
    if (loginLink) {
      loginLink.href = "/admin/dashboard.html";
      loginLink.textContent = "Trang Quản Trị";
    }
    ctaContainer.innerHTML = `
      <a href="/admin/dashboard.html" data-link class="btn-brand w-100 justify-content-center py-3" style="font-size: 1rem; letter-spacing: 0.05em">
        <svg width="16" height="16" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24">
          <rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/>
          <rect x="14" y="14" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/>
        </svg>
        TRANG QUẢN TRỊ VIÊN
      </a>
    `;
  } else if (hasRole("TRAINER")) {
    if (loginLink) {
      loginLink.href = "/trainer/time-slots.html";
      loginLink.textContent = "Cổng Huấn Luyện Viên";
    }
    ctaContainer.innerHTML = `
      <a href="/trainer/time-slots.html" data-link class="btn-brand w-100 justify-content-center py-3" style="font-size: 1rem; letter-spacing: 0.05em">
        <svg width="16" height="16" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24">
          <rect x="3" y="4" width="18" height="18" rx="2" ry="2" />
          <line x1="16" y1="2" x2="16" y2="6" />
          <line x1="8" y1="2" x2="8" y2="6" />
          <line x1="3" y1="10" x2="21" y2="10" />
        </svg>
        CỔNG HUẤN LUYỆN VIÊN
      </a>
    `;
  } else {
    if (loginLink) {
      loginLink.href = "/profile";
      loginLink.textContent = "Hồ sơ của tôi";
    }
    ctaContainer.innerHTML = `
      <a href="/member/class-list.html" data-link class="btn-brand w-100 justify-content-center py-3" style="font-size: 1rem; letter-spacing: 0.05em">
        <svg width="16" height="16" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24">
          <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/>
          <circle cx="12" cy="7" r="4"/>
        </svg>
        LỊCH LỚP HỌC CỦA TÔI
      </a>
    `;
  }
}

function landingAvatarUrl(value?: string | null): string | undefined {
  if (typeof value !== "string" || !value.trim()) return;

  try {
    const url = new URL(value, document.baseURI);
    if (url.protocol === "http:" || url.protocol === "https:") return url.href;
  } catch {
    return;
  }
}

function addLandingAvatarFallbacks(container: HTMLElement, selector: string): void {
  container.querySelectorAll<HTMLImageElement>(selector).forEach((avatar) => {
    if (avatar.getAttribute("src") === defaultAvatar) return;

    avatar.addEventListener("error", () => {
      avatar.src = defaultAvatar;
    }, { once: true });
  });
}

/**
 * Hàm chống XSS khi render dữ liệu động
 */
function escapeHtml(str: string): string {
  if (!str) return "";
  return str
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#039;");
}
