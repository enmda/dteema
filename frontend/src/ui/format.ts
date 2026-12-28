const time = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });
const day = new Intl.DateTimeFormat(undefined, { weekday: 'long', day: 'numeric', month: 'long' });
const dateTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });

export const formatTime = (timestamp: number) => time.format(timestamp);
export const formatDateTime = (value: string) => dateTime.format(new Date(value));

export function formatDay(timestamp: number): string {
  return new Date(timestamp).toDateString() === new Date().toDateString() ? 'Today' : day.format(timestamp);
}
