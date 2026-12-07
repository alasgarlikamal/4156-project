import { addDays, localDateOf } from '../dates.js';

const CRLF = '\r\n';
const MAX_LINE = 75;

/** Escapes text per RFC 5545. */
export function escapeText(text) {
  return String(text)
    .replaceAll('\\', '\\\\')
    .replaceAll(';', '\\;')
    .replaceAll(',', '\\,')
    .replace(/\r?\n/g, '\\n');
}

/** Folds a content line at 75 characters, continuing with a leading space. */
export function foldLine(text) {
  let out = '';
  let start = 0;
  let width = MAX_LINE;
  while (text.length - start > width) {
    out += text.slice(start, start + width) + CRLF + ' ';
    start += width;
    width = MAX_LINE - 1;
  }
  return out + text.slice(start) + CRLF;
}

const compactDate = (iso) => iso.replaceAll('-', '');

function stamp(now) {
  return new Date(now).toISOString().replace(/[-:]/g, '').replace(/\.\d{3}/, '');
}

function event(uid, dtstamp, day, summary, description) {
  return [
    'BEGIN:VEVENT',
    `UID:${uid}@perihelion-client`,
    `DTSTAMP:${dtstamp}`,
    `DTSTART;VALUE=DATE:${compactDate(day)}`,
    `DTEND;VALUE=DATE:${compactDate(addDays(day, 1))}`,
    `SUMMARY:${escapeText(summary)}`,
    `DESCRIPTION:${escapeText(description)}`,
    'END:VEVENT',
  ].map(foldLine).join('');
}

/**
 * Builds an iCalendar file with deadlines and planned tasks as all-day
 * events, for a learner's study plan or a course's deadlines.
 */
export function buildCalendar({
  name = 'Study plan', coursework = [], tasks = [], courseTitles = new Map(), now = new Date(), timeZone,
}) {
  const dtstamp = stamp(now);
  let out = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Perihelion//Academic Planning Client//EN',
    'CALSCALE:GREGORIAN', `X-WR-CALNAME:${escapeText(name)}`].map(foldLine).join('');
  for (const item of coursework) {
    const course = courseTitles.get(item.courseId);
    out += event(`coursework-${item.id}`, dtstamp, localDateOf(item.deadline, timeZone),
      `Due: ${item.title}`,
      `${item.kind}${course ? ` for ${course}` : ''}, estimated ${item.estimatedEffortHours}h`);
  }
  for (const task of tasks) {
    out += event(`task-${task.id}`, dtstamp, task.targetDate, task.title,
      `Planned ${task.estimatedWorkHours}h`);
  }
  return out + foldLine('END:VCALENDAR');
}
