/*
  AI usage: Cursor / Opus, ~8k tokens
  write a fetch helper that always sends X-Client-Id
 */
export const CLIENT_ID_HEADER = 'X-Client-Id';
export const UNREACHABLE = 0;

export class ApiError extends Error {
  constructor(status, message, fieldErrors = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors ?? {};
  }

  describe() {
    const head = this.status === UNREACHABLE ? this.message : `${this.status}: ${this.message}`;
    const fields = Object.entries(this.fieldErrors).map(([field, msg]) => `${field}: ${msg}`);
    return fields.length ? `${head} (${fields.join('; ')})` : head;
  }
}

/** Builds "?a=1&b=x" from an object, skipping null, undefined and blank values. */
export function query(params) {
  const search = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) {
    if (value !== null && value !== undefined && String(value).trim() !== '') {
      search.append(name, String(value).trim());
    }
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

async function toError(response) {
  const text = await response.text();
  try {
    const body = JSON.parse(text);
    if (body && typeof body.message === 'string') {
      return new ApiError(response.status, body.message, body.fieldErrors);
    }
  } catch {
    // Not the service's JSON error shape.
  }
  return new ApiError(response.status, `Request failed with HTTP ${response.status}`);
}

/**
 * Typed wrapper over the Perihelion HTTP API. Every request carries this
 * instance's id in the X-Client-Id header.
 */
export function createApi({ baseUrl, clientId, fetchImpl = globalThis.fetch.bind(globalThis) }) {
  async function request(method, path, { body } = {}) {
    const headers = { [CLIENT_ID_HEADER]: clientId, Accept: 'application/json' };
    const init = { method, headers };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(body);
    }
    let response;
    try {
      response = await fetchImpl(baseUrl + path, init);
    } catch (cause) {
      throw new ApiError(UNREACHABLE,
        `Cannot reach the service at ${baseUrl} (${cause?.message ?? cause})`);
    }
    if (!response.ok) {
      throw await toError(response);
    }
    const text = await response.text();
    try {
      return text ? JSON.parse(text) : null;
    } catch {
      throw new ApiError(UNREACHABLE, `Unexpected response from ${baseUrl}${path}`);
    }
  }

  return {
    baseUrl,
    clientId,

    listCourses: () => request('GET', '/api/courses'),
    createCourse: (course) => request('POST', '/api/courses', { body: course }),

    listEnrollments: (filters = {}) => request('GET', `/api/enrollments${query(filters)}`),
    enroll: (courseId, learnerRef) => request('POST', '/api/enrollments',
      { body: { courseId, learnerRef } }),
    getWorkload: (enrollmentId, from, to) => request('GET',
      `/api/enrollments/${enrollmentId}/workload${query({ from, to })}`),

    listCoursework: (filters = {}) => request('GET', `/api/coursework${query(filters)}`),
    createCoursework: (item) => request('POST', '/api/coursework', { body: item }),

    listWorkPlans: (filters = {}) => request('GET', `/api/workplans${query(filters)}`),
    createWorkPlan: (plan) => request('POST', '/api/workplans', { body: plan }),
    /** Plans and stores preparation tasks for the enrollment's coursework. */
    generateWorkPlan: (enrollmentId, range) => request('POST',
      `/api/enrollments/${enrollmentId}/work-plan`, { body: range }),

    listTasks: (filters = {}) => request('GET', `/api/tasks${query(filters)}`),
    createTask: (task) => request('POST', '/api/tasks', { body: task }),

    mySummary: () => request('GET', '/api/clients/me/summary'),
    myRequests: (limit) => request('GET', `/api/clients/me/requests${query({ limit })}`),
  };
}
