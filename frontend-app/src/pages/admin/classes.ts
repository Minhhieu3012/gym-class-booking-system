import layout from "./class-types.html?raw";
import "./class-types.css";
import { apiClient } from "../../core/api";
import type { PageResponse } from "../../models/admin";
import type { GymClass } from "../../models/booking";
import { initClassAdminShell } from "./class-types";

const root = "/admin/classes";
const statuses: Record<GymClass["status"], string> = {
  SCHEDULED: "Đã lên lịch", FULL: "Đã đầy", CANCELLED: "Đã hủy", COMPLETED: "Đã hoàn tất",
};

type Choice = { id: number; name?: string; fullName?: string };
type Conflict = {
  type: string;
  roomId?: number | null;
  roomName?: string | null;
  trainerId?: number | null;
  trainerName?: string | null;
  firstClassId?: number | null;
  secondClassId?: number | null;
  conflictTime?: string | null;
  trainerTimeSlotId?: number | null;
  ptBookingId?: number | null;
  secondPtBookingId?: number | null;
  memberId?: number | null;
  memberName?: string | null;
};

function formatConflict(item: Conflict): string {
  const timeSuffix = item.conflictTime ? ` (${item.conflictTime})` : "";
  switch (item.type) {
    case "ROOM_OVERLAP": {
      const roomLabel =
        item.roomName || (item.roomId != null ? `#${item.roomId}` : "không xác định");
      return `Trùng phòng ${roomLabel}: lớp #${item.firstClassId ?? "?"} và #${item.secondClassId ?? "?"}${timeSuffix}`;
    }
    case "TRAINER_OVERLAP": {
      const trainerLabel =
        item.trainerName || (item.trainerId != null ? `#${item.trainerId}` : "không xác định");
      return `Trùng huấn luyện viên ${trainerLabel}: lớp #${item.firstClassId ?? "?"} và #${item.secondClassId ?? "?"}${timeSuffix}`;
    }
    case "TRAINER_PT_OVERLAP": {
      const trainerLabel =
        item.trainerName || (item.trainerId != null ? `#${item.trainerId}` : "không xác định");
      const ptBookingPart =
        item.ptBookingId != null ? ` (PT booking #${item.ptBookingId})` : "";
      return `Trùng lịch HLV ${trainerLabel}: lớp #${item.firstClassId ?? "?"} và khung PT #${item.trainerTimeSlotId ?? "?"}${ptBookingPart}${timeSuffix}`;
    }
    case "MEMBER_OVERLAP": {
      const memberLabel =
        item.memberName || (item.memberId != null ? `#${item.memberId}` : "không xác định");
      let pairText = "";
      if (item.firstClassId != null && item.ptBookingId != null) {
        pairText = `lớp #${item.firstClassId} và PT #${item.ptBookingId}`;
      } else if (item.firstClassId != null && item.secondClassId != null) {
        pairText = `lớp #${item.firstClassId} và lớp #${item.secondClassId}`;
      } else if (item.ptBookingId != null && item.secondPtBookingId != null) {
        pairText = `PT #${item.ptBookingId} và PT #${item.secondPtBookingId}`;
      } else {
        const parts: string[] = [];
        if (item.firstClassId != null) parts.push(`lớp #${item.firstClassId}`);
        if (item.secondClassId != null) parts.push(`lớp #${item.secondClassId}`);
        if (item.ptBookingId != null) parts.push(`PT #${item.ptBookingId}`);
        if (item.secondPtBookingId != null) parts.push(`PT #${item.secondPtBookingId}`);
        pairText = parts.join(" và ") || "lịch đặt bị trùng";
      }
      return `Trùng lịch hội viên ${memberLabel}: ${pairText}${timeSuffix}`;
    }
    default: {
      const parts: string[] = [];
      if (item.firstClassId != null) parts.push(`lớp #${item.firstClassId}`);
      if (item.secondClassId != null) parts.push(`lớp #${item.secondClassId}`);
      if (item.trainerTimeSlotId != null) parts.push(`khung PT #${item.trainerTimeSlotId}`);
      if (item.ptBookingId != null) parts.push(`PT #${item.ptBookingId}`);
      if (item.secondPtBookingId != null) parts.push(`PT #${item.secondPtBookingId}`);
      const detail = parts.length ? `: ${parts.join(" và ")}` : "";
      return `Trùng lịch (${item.type || "KHÁC"})${detail}${timeSuffix}`;
    }
  }
}

export function render(): string {
  const shell = layout.slice(0, layout.indexOf("<main"));
  return shell + `
    <main class="admin-content-body flex-grow-1 p-4 p-xl-5" id="class-schedule">
      <div class="d-flex flex-wrap justify-content-between align-items-center gap-3 mb-4">
        <h1 class="h3 mb-0">Lịch lớp tập</h1>
        <div class="d-flex flex-wrap gap-2">
          <button class="btn btn-outline-secondary" id="schedule-conflicts">Kiểm tra trùng lịch</button>
          <button class="btn btn-primary" id="schedule-create">Thêm lớp tập</button>
        </div>
      </div>
      <div id="schedule-alert" role="status" class="mb-3" aria-live="polite"></div>
      <section id="schedule-conflict-result" aria-live="polite" class="mb-3" hidden></section>
      <form id="schedule-filter" class="d-flex flex-wrap align-items-end gap-2 mb-3">
        <label>Tên lớp<input name="keyword" class="form-control" type="search"></label>
        <label>Trạng thái<select name="status" class="form-select"><option value="">Tất cả</option>
          ${Object.entries(statuses).map(([value,label]) => `<option value="${value}">${label}</option>`).join("")}
        </select></label>
        <button class="btn btn-outline-secondary">Lọc</button>
      </form>
      <div class="table-responsive border rounded-3 bg-white">
        <table class="table align-middle mb-0"><thead><tr><th>Lớp tập</th><th>Ngày giờ</th><th>Huấn luyện viên</th>
          <th>Phòng</th><th>Số chỗ</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
          <tbody id="schedule-rows"></tbody></table>
      </div>
      <nav aria-label="Phân trang lịch lớp" class="d-flex gap-3 align-items-center justify-content-end mt-3">
        <button class="btn btn-sm btn-outline-secondary" id="schedule-prev" disabled>Trang trước</button>
        <span id="schedule-page"></span>
        <button class="btn btn-sm btn-outline-secondary" id="schedule-next" disabled>Trang sau</button>
      </nav>
      <dialog id="schedule-editor" class="border rounded-4 p-4 shadow" aria-labelledby="schedule-editor-title" style="width:min(32rem, 95vw)">
        <form id="schedule-form" class="d-grid gap-3">
          <h2 class="h5 mb-0" id="schedule-editor-title"></h2>
          <div id="schedule-error" class="text-danger" role="alert"></div>
          <label>Tên lớp<input name="title" class="form-control" required maxlength="255"></label>
          <label>Thể loại lớp<select name="classTypeId" class="form-select" required></select></label>
          <label>Huấn luyện viên<select name="trainerId" class="form-select" required></select></label>
          <label>Phòng tập<select name="roomId" class="form-select" required></select></label>
          <label>Số chỗ<input name="maxCapacity" class="form-control" type="number" min="1" required></label>
          <label>Bắt đầu<input name="startTime" class="form-control" type="datetime-local" step="1" required></label>
          <label>Kết thúc<input name="endTime" class="form-control" type="datetime-local" step="1" required></label>
          <div class="d-flex justify-content-end gap-2">
            <button type="button" class="btn btn-outline-secondary" id="schedule-close">Đóng</button>
            <button class="btn btn-primary" id="schedule-save">Lưu lớp</button>
          </div>
        </form>
      </dialog>
    </main></div></div>`;
}

function message(error: unknown, fallback: string): string {
  return (error as { response?: { data?: { message?: string } } })?.response?.data?.message || fallback;
}

async function choices(url: string, params: Record<string, string>): Promise<Choice[]> {
  const results: Choice[] = [];
  for (let page = 0; ; page++) {
    const data = (await apiClient.get<PageResponse<Choice>>(url, { params: { ...params, page, size: 100 } })).data;
    results.push(...data.content);
    if (page + 1 >= data.totalPages) return results;
  }
}

export async function init(): Promise<void> {
  initClassAdminShell();
  const rootElement = document.querySelector<HTMLElement>("#class-schedule");
  if (!rootElement) return;
  const view = rootElement;
  const find = <T extends HTMLElement>(id: string) => view.querySelector<T>("#" + id)!;
  const rows = find<HTMLTableSectionElement>("schedule-rows");
  const filter = find<HTMLFormElement>("schedule-filter");
  const editor = find<HTMLDialogElement>("schedule-editor");
  const form = find<HTMLFormElement>("schedule-form");
  const alert = find("schedule-alert");
  const error = find("schedule-error");
  const prev = find<HTMLButtonElement>("schedule-prev");
  const next = find<HTMLButtonElement>("schedule-next");
  const save = find<HTMLButtonElement>("schedule-save");
  const close = find<HTMLButtonElement>("schedule-close");
  let page = 0;
  let version = 0;
  let editing: GymClass | undefined;
  let classes: GymClass[] = [];
  let opening = false;

  function status(text: string): void {
    rows.innerHTML = '<tr><td colspan="7"></td></tr>';
    rows.rows[0].cells[0].textContent = text;
  }

  async function load(target = 0): Promise<void> {
    const request = ++version;
    classes = [];
    prev.disabled = next.disabled = true;
    status("Đang tải lịch lớp…");
    try {
      const filters = new FormData(filter);
      const { data } = await apiClient.get<PageResponse<GymClass>>(root, { params: {
        page: target, keyword: filters.get("keyword") || undefined, status: filters.get("status") || undefined,
      } });
      if (!view.isConnected || request !== version) return;
      page = data.number;
      classes = data.content;
      prev.disabled = page === 0;
      next.disabled = page + 1 >= data.totalPages;
      find("schedule-page").textContent = data.totalPages ? `Trang ${page + 1} / ${data.totalPages}` : "";
      rows.replaceChildren();
      for (const item of classes) {
        const row = rows.insertRow();
        const time = (value: string) => new Date(value).toLocaleString("vi-VN");
        for (const cell of [item.title, `${time(item.startTime)} – ${time(item.endTime)}`, item.trainerName,
            item.roomName, `${item.currentCount}/${item.maxCapacity}`, statuses[item.status]]) {
          row.insertCell().textContent = cell ?? "—";
        }
        const actions = row.insertCell();
        actions.className = "text-nowrap";
        const add = (label: string, action: string) => {
          const button = document.createElement("button");
          button.type = "button";
          button.className = "btn btn-sm btn-outline-secondary me-1";
          button.textContent = label;
          button.dataset.action = action;
          button.dataset.classId = String(item.id);
          actions.append(button);
        };
        if (item.status === "SCHEDULED" || item.status === "FULL") {
          add("Sửa", "edit");
          add("Hủy lớp", "cancel");
        }
        if (item.status === "CANCELLED" && new Date(item.startTime) > new Date()) add("Mở lại", "restore");
      }
      if (!classes.length) status("Không có lớp phù hợp.");
    } catch (err) {
      if (request === version) status(message(err, "Không thể tải lịch lớp."));
    }
  }

  async function open(item?: GymClass): Promise<void> {
    if (opening || editor.open) return;
    opening = true;
    alert.textContent = "";
    try {
      const [types, trainers, rooms] = await Promise.all([
        choices("/admin/class-types", { active: "true" }),
        choices("/trainers", { status: "ACTIVE" }),
        choices("/rooms", { status: "ACTIVE" }),
      ]);
      if (!view.isConnected) return;
      form.reset();
      error.textContent = "";
      editing = item;
      const fill = (field: string, values: Choice[], existing?: number, label?: string) => {
        const select = form.elements.namedItem(field) as HTMLSelectElement;
        select.replaceChildren(new Option("Chọn…", ""));
        for (const entry of values) select.add(new Option(entry.name || entry.fullName || String(entry.id), String(entry.id)));
        if (existing !== undefined && !values.some((entry) => entry.id === existing)) {
          select.add(new Option(label || String(existing), String(existing)));
        }
        select.value = existing === undefined ? "" : String(existing);
      };
      fill("classTypeId", types, item?.classTypeId, item?.classTypeName);
      fill("trainerId", trainers, item?.trainerId, item?.trainerName);
      fill("roomId", rooms, item?.roomId, item?.roomName);
      for (const field of ["title", "maxCapacity", "startTime", "endTime"] as const) {
        (form.elements.namedItem(field) as HTMLInputElement).value = String(item?.[field] ?? "").slice(0, field.endsWith("Time") ? 19 : undefined);
      }
      find("schedule-editor-title").textContent = item ? "Sửa lớp tập" : "Thêm lớp tập";
      editor.showModal();
    } catch (err) {
      alert.textContent = message(err, "Không thể tải thể loại, huấn luyện viên hoặc phòng.");
    } finally {
      opening = false;
    }
  }

  find("schedule-create").addEventListener("click", () => void open());
  close.addEventListener("click", () => editor.close());
  filter.addEventListener("submit", (event) => { event.preventDefault(); void load(); });
  prev.addEventListener("click", () => void load(page - 1));
  next.addEventListener("click", () => void load(page + 1));
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (save.disabled) return;
    const values = new FormData(form);
    const payload = {
      title: String(values.get("title")).trim(),
      classTypeId: Number(values.get("classTypeId")), trainerId: Number(values.get("trainerId")),
      roomId: Number(values.get("roomId")), maxCapacity: Number(values.get("maxCapacity")),
      startTime: String(values.get("startTime")), endTime: String(values.get("endTime")),
    };
    save.disabled = close.disabled = true;
    error.textContent = "";
    try {
      if (editing === undefined) await apiClient.post(root, payload);
      else {
        const original = editing;
        const changes = Object.fromEntries(Object.entries(payload).filter(([field, value]) => {
          const previous = original[field as keyof typeof payload];
          if (field.endsWith("Time")) return new Date(value).getTime() !== new Date(previous).getTime();
          return previous !== value;
        }));
        if (Object.keys(changes).length) await apiClient.patch(root + "/" + original.id, changes);
      }
      editor.close();
      alert.textContent = "Đã lưu lớp tập.";
      await load(page);
    } catch (err) {
      error.textContent = message(err, "Không thể lưu lớp tập.");
    } finally {
      save.disabled = close.disabled = false;
    }
  });
  editor.addEventListener("cancel", (event) => { if (save.disabled) event.preventDefault(); });
  rows.addEventListener("click", async (event) => {
    const button = (event.target as Element).closest<HTMLButtonElement>("button[data-action]");
    const item = classes.find((entry) => entry.id === Number(button?.dataset.classId));
    if (!button || !item) return;
    const action = button.dataset.action;
    if (action === "edit") { await open(item); return; }
    const reason = action === "cancel" ? window.prompt("Hủy lớp và hoàn buổi cho hội viên. Nhập lý do hủy:") : undefined;
    if (reason === null) return;
    button.disabled = true;
    try {
      await apiClient.patch(root + "/" + item.id + "/" + action, action === "cancel" ? { reason } : undefined);
      alert.textContent = action === "cancel" ? "Đã hủy lớp." : "Đã mở lại lớp.";
      await load(page);
    } catch (err) {
      alert.textContent = message(err, "Không thể cập nhật lớp.");
    } finally {
      button.disabled = false;
    }
  });
  find<HTMLButtonElement>("schedule-conflicts").addEventListener("click", async ({ currentTarget }) => {
    const button = currentTarget as HTMLButtonElement;
    const result = find("schedule-conflict-result");
    button.disabled = true;
    result.hidden = false;
    result.textContent = "Đang kiểm tra trùng lịch…";
    try {
      const { data } = await apiClient.get<{ conflicts: Conflict[] }>(root + "/conflicts");
      if (!data.conflicts.length) { result.textContent = "Không phát hiện lịch bị trùng."; return; }
      const list = document.createElement("ul");
      for (const item of data.conflicts) {
        const li = document.createElement("li");
        li.textContent = formatConflict(item);
        list.append(li);
      }
      result.replaceChildren(list);
    } catch (err) {
      result.textContent = message(err, "Không thể kiểm tra trùng lịch.");
    } finally {
      button.disabled = false;
    }
  });
  await load();
}
