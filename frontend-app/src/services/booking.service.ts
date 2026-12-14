import { apiClient } from "../core/api";
import type { PageResponse } from "../models/admin";
import type {
  GymClass,
  TrainerTimeSlot,
  ClassBooking,
  PTBooking,
  ClassBookingRequest,
  PTBookingRequest,
  CancelBookingRequest,
  RejectPTRequest,
  CreateTimeSlotRequest,
  UpdateTimeSlotRequest,
  AttendanceStatus,
  ClassQueryParams,
  ClassBookingQueryParams,
  PTBookingQueryParams,
  TrainerTimeSlotQueryParams,
} from "../models/booking";

async function collectPages<T>(
  fetchPage: (page: number) => Promise<Pick<PageResponse<T>, "content" | "totalPages"> | T[]>,
): Promise<T[]> {
  const items: T[] = [];
  for (let page = 0; ; page++) {
    const result = await fetchPage(page);
    if (Array.isArray(result)) return items.concat(result);

    items.push(...result.content);
    if (page + 1 >= (result.totalPages ?? 1)) return items;
  }
}

export class BookingService {
  // =============
  // LUỒNG CLASS
  // ============

  async getClasses(params?: ClassQueryParams): Promise<PageResponse<GymClass>> {
    const { data } = await apiClient.get<PageResponse<GymClass>>("/classes", {
      params,
    });
    return data;
  }

  async bookClass(payload: ClassBookingRequest): Promise<ClassBooking> {
    const { data } = await apiClient.post<ClassBooking>(
      "/class-bookings",
      payload,
    );
    return data;
  }

  async getMyClassBookings(
    params?: ClassBookingQueryParams,
  ): Promise<PageResponse<ClassBooking>> {
    const { data } = await apiClient.get<PageResponse<ClassBooking>>(
      "/class-bookings/me",
      { params, paramsSerializer: { indexes: null } },
    );
    return data;
  }

  getAllMyClassBookings(
    params: Omit<ClassBookingQueryParams, "page">,
  ): Promise<ClassBooking[]> {
    return collectPages((page) => this.getMyClassBookings({ ...params, page }));
  }

  async cancelClassBooking(
    id: number,
    payload: CancelBookingRequest,
  ): Promise<ClassBooking> {
    const { data } = await apiClient.patch<ClassBooking>(
      `/class-bookings/${id}/cancel`,
      payload,
    );
    return data;
  }

  async markClassAttendance(
    id: number,
    attendanceStatus: AttendanceStatus,
  ): Promise<ClassBooking> {
    const { data } = await apiClient.patch<ClassBooking>(
      `/class-bookings/${id}/attendance`,
      { attendanceStatus },
    );
    return data;
  }

  // ==========
  // LUỒNG PT
  // ===========

  async getTrainerTimeSlots(
    trainerId: number,
    params?: TrainerTimeSlotQueryParams,
  ): Promise<TrainerTimeSlot[]> {
    const data = await this.getTrainerTimeSlotPage(trainerId, params);
    return Array.isArray(data) ? data : data.content ?? [];
  }

  getAllTrainerTimeSlots(
    trainerId: number,
    params: Omit<TrainerTimeSlotQueryParams, "page">,
  ): Promise<TrainerTimeSlot[]> {
    return collectPages((page) => this.getTrainerTimeSlotPage(trainerId, { ...params, page }));
  }

  private async getTrainerTimeSlotPage(
    trainerId: number,
    params?: TrainerTimeSlotQueryParams,
  ): Promise<PageResponse<TrainerTimeSlot> | TrainerTimeSlot[]> {
    const { data } = await apiClient.get<PageResponse<TrainerTimeSlot> | TrainerTimeSlot[]>(
      `/trainers/${trainerId}/time-slots`, { params },
    );
    return data;
  }

  async createTimeSlot(
    payload: CreateTimeSlotRequest,
  ): Promise<TrainerTimeSlot> {
    const { data } = await apiClient.post<TrainerTimeSlot>(
      "/trainers/time-slots",
      payload,
    );
    return data;
  }

  async updateTimeSlot(
    id: number,
    payload: UpdateTimeSlotRequest,
  ): Promise<TrainerTimeSlot> {
    const { data } = await apiClient.patch<TrainerTimeSlot>(
      `/trainers/time-slots/${id}`,
      payload,
    );
    return data;
  }

  async activateTimeSlot(id: number): Promise<TrainerTimeSlot> {
    const { data } = await apiClient.patch<TrainerTimeSlot>(
      `/trainers/time-slots/${id}/activate`,
    );
    return data;
  }

  async deactivateTimeSlot(id: number): Promise<TrainerTimeSlot> {
    const { data } = await apiClient.patch<TrainerTimeSlot>(
      `/trainers/time-slots/${id}/deactivate`,
    );
    return data;
  }

  async bookPT(payload: PTBookingRequest): Promise<PTBooking> {
    const { data } = await apiClient.post<PTBooking>("/pt-bookings", payload);
    return data;
  }

  async getMyPTBookings(
    params?: PTBookingQueryParams,
  ): Promise<PageResponse<PTBooking>> {
    const { data } = await apiClient.get<PageResponse<PTBooking>>(
      "/pt-bookings/me",
      { params, paramsSerializer: { indexes: null } },
    );
    return data;
  }

  getAllMyPTBookings(
    params: Omit<PTBookingQueryParams, "page">,
  ): Promise<PTBooking[]> {
    return collectPages((page) => this.getMyPTBookings({ ...params, page }));
  }

  async cancelPTBooking(
    id: number,
    payload: CancelBookingRequest,
  ): Promise<PTBooking> {
    const { data } = await apiClient.patch<PTBooking>(
      `/pt-bookings/${id}/cancel`,
      payload,
    );
    return data;
  }

  async reschedulePTBooking(
    id: number,
    newTimeSlotId: number,
  ): Promise<PTBooking> {
    const { data } = await apiClient.patch<PTBooking>(
      `/pt-bookings/${id}/reschedule`,
      { newTimeSlotId },
    );
    return data;
  }

  async getPTRequestsForTrainer(
    params?: PTBookingQueryParams,
  ): Promise<PageResponse<PTBooking>> {
    const { data } = await apiClient.get<PageResponse<PTBooking>>(
      "/pt-bookings/trainer/me",
      { params, paramsSerializer: { indexes: null } },
    );
    return data;
  }

  getAllPTRequestsForTrainer(
    params: Omit<PTBookingQueryParams, "page"> = {},
  ): Promise<PTBooking[]> {
    return collectPages((page) => this.getPTRequestsForTrainer({
      size: 50,
      sort: ["bookedAt,desc", "id,desc"],
      ...params,
      page,
    }));
  }

  async confirmPTBooking(id: number): Promise<PTBooking> {
    const { data } = await apiClient.patch<PTBooking>(
      `/pt-bookings/${id}/approve`,
    );
    return data;
  }

  async rejectPTBooking(
    id: number,
    payload: RejectPTRequest,
  ): Promise<PTBooking> {
    const { data } = await apiClient.patch<PTBooking>(
      `/pt-bookings/${id}/reject`,
      payload,
    );
    return data;
  }

  async markPTAttendance(
    id: number,
    attendanceStatus: AttendanceStatus,
  ): Promise<PTBooking> {
    const { data } = await apiClient.patch<PTBooking>(
      `/pt-bookings/${id}/attendance`,
      { attendanceStatus },
    );
    return data;
  }
}

export const bookingService = new BookingService();
export default bookingService;
