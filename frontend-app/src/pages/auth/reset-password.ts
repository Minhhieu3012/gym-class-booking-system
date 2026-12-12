import template from "./reset-password.html?raw";
import { authService } from "../../services/auth.service";
import { clearAuthAndRedirect } from "../../core/api";
import { navigate } from "../../core/router";
import { showToast } from "../../utils/toast";
import "./reset-password.css";


export function render(): string {
  return template;
}

export function init(): void {
  const form = document.querySelector<HTMLFormElement>("#reset-form");
  const tokenInput = document.querySelector<HTMLInputElement>("#reset-token");
  const newPasswordInput = document.querySelector<HTMLInputElement>(
    "#reset-new-password",
  );
  const confirmPasswordInput = document.querySelector<HTMLInputElement>(
    "#reset-confirm-password",
  );
  const errorEl = document.querySelector<HTMLDivElement>("#reset-error");
  const submitBtn = document.querySelector<HTMLButtonElement>("#reset-submit");

  if (
    !form ||
    !tokenInput ||
    !newPasswordInput ||
    !confirmPasswordInput ||
    !errorEl ||
    !submitBtn
  ) {
    console.error("Reset password form elements not found");
    return;
  }

  const linkToken = new URLSearchParams(window.location.hash.slice(1)).get("token");
  if (linkToken) {
    tokenInput.value = linkToken;
    history.replaceState(history.state, "", window.location.pathname + window.location.search);
  }

  form.addEventListener("submit", async (e: Event) => {
    e.preventDefault();

    if (submitBtn.disabled) return;
    const token = tokenInput.value.trim();
    const newPassword = newPasswordInput.value;
    const confirmPassword = confirmPasswordInput.value;

    if (!token || !newPassword || !confirmPassword) {
      errorEl.textContent = "Vui lòng điền đầy đủ các trường.";
      return;
    }

    if (newPassword !== confirmPassword) {
      errorEl.textContent = "Mật khẩu xác nhận không khớp.";
      return;
    }

    // Reset error
    errorEl.textContent = "";

    if (!/^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[@$!%*?&]).{8,}$/.test(newPassword) || new TextEncoder().encode(newPassword).length > 72) {
      errorEl.textContent = "Mật khẩu cần từ 8 ký tự, gồm chữ hoa, chữ thường, số và ký tự đặc biệt (tối đa 72 byte).";
      return;
    }

    submitBtn.disabled = true;
    try {
      await authService.resetPassword({ token, newPassword });
      showToast("Đã đổi mật khẩu. Hãy đăng nhập bằng mật khẩu mới.", "success");
      clearAuthAndRedirect();
      navigate("/login");
    } catch (error) {
      const status = (error as { response?: { status?: number } })?.response?.status;
      errorEl.textContent = status === 400 ? "Liên kết không hợp lệ hoặc đã hết hạn." : "Không thể đổi mật khẩu. Vui lòng thử lại.";
    } finally {
      submitBtn.disabled = false;
    }
  });
}
