export function formatLocalDateTimeParam(date: Date): string {
  const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 19);
}

const sessionClock = new Intl.DateTimeFormat("vi-VN", { hour: "2-digit", minute: "2-digit", hourCycle: "h23" });
const sessionCalendar = new Intl.DateTimeFormat("vi-VN", { day: "2-digit", month: "2-digit", year: "numeric" });

export function formatSessionRange(startValue?: string, endValue?: string) {
  const start = new Date(startValue ?? "");
  if (Number.isNaN(start.getTime())) return { time: "—", date: "—" };

  const end = new Date(endValue ?? "");
  const startTime = sessionClock.format(start);
  return {
    time: Number.isNaN(end.getTime()) ? startTime : `${startTime} - ${sessionClock.format(end)}`,
    date: sessionCalendar.format(start),
  };
}
