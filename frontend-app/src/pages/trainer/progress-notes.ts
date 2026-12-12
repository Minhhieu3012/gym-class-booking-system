import template from "./progress-notes.html?raw";
import "./progress-notes.css";
import interactionService, { type ProgressNoteItem } from "../../services/interaction.service";
import { getStoredUser } from "../../core/api";
import { initNotification } from "../../components/notification-popover";
import { showToast as showGlobalToast, translateErrorMessage } from "../../utils/toast";

// Khai báo kiểu Bootstrap toàn cục
declare const bootstrap: {
  Toast: new (el: Element, options?: unknown) => { show(): void; hide(): void };
};

function escapeHtml(str: unknown): string {
  return String(str ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#039;");
}

/**
 * Hiển thị Toast thông báo
 */
function showToast(rawMessage: string, isSuccess = true): void {
  const message = translateErrorMessage(rawMessage);
  const toastEl = document.querySelector<HTMLElement>("#progress-note-toast");
  const msgEl = document.querySelector<HTMLElement>(
    "#progress-note-toast-message",
  );
  const iconEl = document.querySelector<HTMLElement>(
    "#progress-note-toast-icon",
  );

  if (msgEl) {
    msgEl.textContent = message;
  }

  if (toastEl) {
    if (isSuccess) {
      toastEl.classList.remove("bg-danger");
      toastEl.classList.add("bg-success");
      if (iconEl) {
        iconEl.innerHTML = `
          <svg width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24">
            <path stroke-linecap="round" stroke-linejoin="round" d="M5 13l4 4L19 7" />
          </svg>
        `;
      }
    } else {
      toastEl.classList.remove("bg-success");
      toastEl.classList.add("bg-danger");
      if (iconEl) {
        iconEl.innerHTML = `
          <svg width="22" height="22" fill="none" stroke="currentColor" stroke-width="2.5" viewBox="0 0 24 24">
            <circle cx="12" cy="12" r="10" />
            <line x1="12" y1="8" x2="12" y2="12" />
            <line x1="12" y1="16" x2="12.01" y2="16" />
          </svg>
        `;
      }
    }

    if (typeof bootstrap !== "undefined" && bootstrap.Toast) {
      const toast = new bootstrap.Toast(toastEl, { delay: 4000 });
      toast.show();
      return;
    }
  }

  showGlobalToast(message, isSuccess ? "success" : "error");
}


export function render(): string {
  return template;
}

export async function init(): Promise<void> {
  initNotification();

  const form = document.querySelector<HTMLFormElement>("#progressNoteForm");
  const memberSelect = document.querySelector<HTMLSelectElement>("#memberSelect");
  const content = document.querySelector<HTMLTextAreaElement>("#noteContent");
  const save = document.querySelector<HTMLButtonElement>("#saveNoteBtn");
  const saveLabel = document.querySelector<HTMLElement>("#save-note-label");
  const notesList = document.querySelector<HTMLElement>("#recent-notes-list");
  const count = document.querySelector<HTMLElement>("#recent-notes-count");
  const pagination = document.querySelector<HTMLElement>("#notes-pagination");
  const previous = document.querySelector<HTMLButtonElement>("#notes-prev");
  const next = document.querySelector<HTMLButtonElement>("#notes-next");
  const pageLabel = document.querySelector<HTMLElement>("#notes-page-label");
  if (!form || !memberSelect || !content || !save || !saveLabel || !notesList ||
      !count || !pagination || !previous || !next || !pageLabel) {
    return;
  }

  const view = { form, memberSelect, content, save, saveLabel, notesList, count, pagination, previous, next, pageLabel };
  const trainerId = getStoredUser()?.id;
  let currentPage = 0;
  let historyMemberId: number | undefined;
  let requestVersion = 0;
  let visibleNotes: ProgressNoteItem[] = [];
  let editing: ProgressNoteItem | undefined;

  function selectedMember(): number | undefined {
    const selected = Number(view.memberSelect.value);
    return selected > 0 ? selected : undefined;
  }

  function resetEditor(): void {
    editing = undefined;
    view.memberSelect.disabled = false;
    view.memberSelect.value = historyMemberId === undefined ? "" : String(historyMemberId);
    view.content.value = "";
    view.saveLabel.textContent = "Lưu ghi chú";
  }

  async function loadNotes(page = 0): Promise<void> {
    const version = ++requestVersion;
    visibleNotes = [];
    view.count.textContent = "…";
    view.pagination.hidden = true;
    view.notesList.innerHTML = '<p class="p-4 text-center text-muted mb-0">Đang tải ghi chú…</p>';
    try {
      const result = await interactionService.getProgressNotes(historyMemberId, page);
      if (version !== requestVersion || !view.form.isConnected) return;
      if (page > 0 && result.content.length === 0) {
        await loadNotes(page - 1);
        return;
      }

      currentPage = result.number;
      visibleNotes = result.content;
      view.count.textContent = `${result.totalElements} ghi chú`;
      view.pagination.hidden = result.totalPages <= 1;
      view.previous.disabled = currentPage === 0;
      view.next.disabled = currentPage + 1 >= result.totalPages;
      view.pageLabel.textContent = `Trang ${currentPage + 1} / ${result.totalPages}`;
      view.notesList.innerHTML = visibleNotes.length ? visibleNotes.map((note) => {
        const actions = note.trainerId === trainerId ? `
          <div class="d-flex flex-wrap gap-2 mt-2">
            <button type="button" class="btn btn-sm btn-outline-secondary" data-edit-note="${note.id}">Sửa</button>
            <button type="button" class="btn btn-sm btn-outline-danger" data-delete-note="${note.id}">Xóa</button>
          </div>` : "";
        const date = new Date(note.updatedAt).toLocaleString("vi-VN");
        return `
          <div class="list-group-item p-3 border-bottom recent-note-item">
            <div class="d-flex flex-wrap justify-content-between gap-2 mb-1">
              <div class="fw-bold text-secondary-theme">
                Hội viên: <span class="text-primary-theme">${escapeHtml(note.memberName)}</span>
              </div>
              <small class="text-muted">${escapeHtml(date)}</small>
            </div>
            <div class="text-secondary-theme text-break">${escapeHtml(note.content)}</div>
            ${actions}
          </div>`;
      }).join("") : '<p class="p-4 text-center text-muted mb-0">Chưa có ghi chú.</p>';
    } catch (error) {
      if (version !== requestVersion || !view.form.isConnected) return;
      view.count.textContent = "—";
      view.notesList.innerHTML = '<p class="p-4 text-center text-muted mb-0">Không thể tải lịch sử ghi chú.</p>';
      showToast(errorMessage(error, "Không thể tải lịch sử ghi chú."), false);
    }
  }

  async function saveNote(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (view.save.disabled) return;

    const memberId = selectedMember();
    const noteContent = view.content.value.trim();
    if (!editing && !memberId) {
      showToast("Vui lòng chọn hội viên cần ghi chú.", false);
      return;
    }
    if (!noteContent) {
      showToast("Vui lòng nhập nội dung ghi chú.", false);
      view.content.focus();
      return;
    }

    view.save.disabled = true;
    view.saveLabel.textContent = "Đang lưu...";
    const editedNote = editing;
    try {
      if (editedNote) {
        await interactionService.updateProgressNote(editedNote.id, noteContent);
      } else if (memberId) {
        await interactionService.createProgressNote({ memberId, content: noteContent });
      }
      resetEditor();
      showToast(editedNote ? "Đã cập nhật ghi chú." : "Lưu ghi chú thành công!");
      await loadNotes(editedNote ? currentPage : 0);
    } catch (error) {
      showToast(errorMessage(error, "Không thể lưu ghi chú tiến độ."), false);
    } finally {
      view.save.disabled = false;
      view.saveLabel.textContent = editing ? "Lưu thay đổi" : "Lưu ghi chú";
    }
  }

  async function handleNoteAction(event: MouseEvent): Promise<void> {
    const target = (event.target as HTMLElement).closest<HTMLButtonElement>("button[data-edit-note], button[data-delete-note]");
    if (!target || target.disabled || view.save.disabled) return;
    const note = visibleNotes.find((item) => item.id === Number(target.dataset.editNote ?? target.dataset.deleteNote));
    if (!note) return;

    if (target.dataset.editNote) {
      editing = note;
      view.memberSelect.value = String(note.memberId);
      view.memberSelect.disabled = true;
      view.content.value = note.content;
      view.saveLabel.textContent = "Lưu thay đổi";
      view.content.focus();
      return;
    }

    if (!window.confirm("Xóa ghi chú này?")) return;
    target.disabled = true;
    try {
      await interactionService.deleteProgressNote(note.id);
      if (editing?.id === note.id) resetEditor();
      showToast("Đã xóa ghi chú.");
      await loadNotes(currentPage);
    } catch (error) {
      showToast(errorMessage(error, "Không thể xóa ghi chú."), false);
    } finally {
      target.disabled = false;
    }
  }

  view.form.addEventListener("submit", saveNote);
  view.form.addEventListener("reset", (event) => {
    event.preventDefault();
    if (view.save.disabled) return;
    historyMemberId = undefined;
    currentPage = 0;
    resetEditor();
    void loadNotes();
  });
  view.memberSelect.addEventListener("change", () => {
    historyMemberId = selectedMember();
    currentPage = 0;
    void loadNotes();
  });
  view.notesList.addEventListener("click", handleNoteAction);
  view.previous.addEventListener("click", () => void loadNotes(currentPage - 1));
  view.next.addEventListener("click", () => void loadNotes(currentPage + 1));

  await Promise.all([
    loadNotes(),
    interactionService.getProgressNoteMembers().then((members) => {
      for (const member of members) {
        view.memberSelect.add(new Option(member.fullName, String(member.id)));
      }
    }).catch((error: unknown) => showToast(errorMessage(error, "Không thể tải danh sách hội viên."), false)),
  ]);
}

function errorMessage(error: unknown, fallback: string): string {
  const detail = error as { response?: { data?: { message?: string } } };
  return detail?.response?.data?.message || fallback;
}
