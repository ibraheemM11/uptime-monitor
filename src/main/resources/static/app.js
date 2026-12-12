// Status page for the Uptime Monitor API. Plain JavaScript: it only calls the REST endpoints and draws the answers.

const REFRESH_SECONDS = 15;
const BAR_COUNT = 40;

const state = { period: '24h', open: new Set(), timer: null };

// ---- API ----------------------------------------------------------------------------------------------------

async function api(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
  });
  if (!response.ok) {
    let body = null;
    try { body = await response.json(); } catch { /* not JSON */ }
    const error = new Error(body?.detail || `Request failed (${response.status})`);
    error.body = body;
    throw error;
  }
  return response.status === 204 ? null : response.json();
}

// ---- Small helpers ------------------------------------------------------------------------------------------

/** Creates an element. Text is always inserted as text, never as HTML, so names from users cannot inject code. */
function el(tag, attributes = {}, ...children) {
  const element = document.createElement(tag);
  for (const [key, value] of Object.entries(attributes)) {
    if (value === null || value === undefined || value === false) continue;
    if (key === 'class') element.className = value;
    else if (key.startsWith('on')) element.addEventListener(key.slice(2), value);
    else element.setAttribute(key, value);
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    element.append(child instanceof Node ? child : String(child));
  }
  return element;
}

function formatDuration(seconds) {
  if (seconds < 60) return `${seconds} s`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  if (hours < 48) return `${hours} h ${minutes % 60} min`;
  return `${Math.floor(hours / 24)} days`;
}

function timeAgo(iso) {
  if (!iso) return 'never';
  const seconds = Math.max(0, Math.round((Date.now() - new Date(iso)) / 1000));
  return seconds < 5 ? 'just now' : `${formatDuration(seconds)} ago`;
}

function formatTime(iso) {
  return new Date(iso).toLocaleString([], { dateStyle: 'short', timeStyle: 'medium' });
}

const percent = value => (value === null ? '–' : `${value.toFixed(2)} %`);
const millis = value => (value === null ? '–' : `${value} ms`);

// ---- Drawing ------------------------------------------------------------------------------------------------

function drawBanner(targets) {
  const banner = document.getElementById('banner');
  const active = targets.filter(t => t.enabled);
  const down = active.filter(t => t.currentStatus === 'DOWN');
  let kind;
  let text;
  if (active.length === 0) {
    kind = 'unknown';
    text = 'No services are monitored yet. Add one to get started.';
  } else if (down.length > 0) {
    kind = 'down';
    text = down.length === 1 ? `${down[0].name} is down` : `${down.length} services are down`;
  } else if (active.some(t => t.currentStatus === 'UP')) {
    kind = 'up';
    text = 'All services are operational';
  } else {
    kind = 'unknown';
    text = 'Waiting for the first checks…';
  }
  banner.className = `banner banner-${kind}`;
  banner.replaceChildren(el('span', { class: 'banner-text' }, text));
}

function drawBars(checks) {
  // The API returns newest first; draw oldest on the left like other status pages.
  const ordered = [...checks].reverse();
  const empty = Array.from({ length: Math.max(0, BAR_COUNT - ordered.length) }, () => el('span', { class: 'bar' }));
  const bars = ordered.map(check => el('span', {
    class: `bar ${check.status.toLowerCase()}`,
    title: `${formatTime(check.checkedAt)}\n${check.status}${check.httpStatus ? ` · HTTP ${check.httpStatus}` : ''}`
      + ` · ${check.responseTimeMs} ms${check.error ? `\n${check.error}` : ''}`,
  }));
  return el('div', { class: 'bars col-bars', 'aria-hidden': 'true' }, empty, bars);
}

function statusLabel(target) {
  if (!target.enabled) return 'Paused';
  if (target.currentStatus === 'UP') return 'Up';
  if (target.currentStatus === 'DOWN') return 'Down';
  return 'Waiting for first check';
}

async function drawDetails(target) {
  const [stats, incidents] = await Promise.all([
    api(`/api/targets/${target.id}/stats?period=${state.period}`),
    api(`/api/targets/${target.id}/incidents?period=${state.period}&limit=10`),
  ]);
  const stat = (label, value) => el('div', { class: 'stat' }, el('span', {}, label), el('strong', {}, value));

  const incidentList = incidents.length === 0
    ? el('p', { class: 'empty' }, 'No outages in this period.')
    : el('ul', { class: 'incidents' }, incidents.map(incident => el('li',
      { class: `incident ${incident.ongoing ? '' : 'resolved'}` },
      el('strong', {}, incident.ongoing
        ? `Down for ${formatDuration(incident.durationSeconds)} (ongoing)`
        : `Down for ${formatDuration(incident.durationSeconds)}`),
      el('small', {}, `${formatTime(incident.startedAt)}`
        + `${incident.endedAt ? ` – ${formatTime(incident.endedAt)}` : ''}`
        + ` · ${incident.failedChecks} failed check(s) · ${incident.firstError ?? ''}`),
    )));

  return el('div', { class: 'details' },
    el('div', { class: 'stats' },
      stat('Uptime', percent(stats.uptimePercent)),
      stat('Checks', `${stats.upChecks} / ${stats.totalChecks} up`),
      stat('Average', millis(stats.avgResponseMs)),
      stat('95th percentile', millis(stats.p95ResponseMs)),
      stat('Fastest', millis(stats.minResponseMs)),
      stat('Slowest', millis(stats.maxResponseMs)),
    ),
    el('div', {}, el('h3', {}, 'Outages'), incidentList),
    el('div', { class: 'detail-actions' },
      el('span', {}, `Last checked ${timeAgo(target.lastCheckedAt)}`),
      el('button', { type: 'button', class: 'danger', onclick: () => removeTarget(target) }, 'Delete service'),
    ),
  );
}

async function drawTarget(target) {
  const checks = await api(`/api/targets/${target.id}/checks?limit=${BAR_COUNT}`);
  const open = state.open.has(target.id);
  const status = target.enabled ? (target.currentStatus || 'unknown').toLowerCase() : 'unknown';
  const lowUptime = target.uptimePercent !== null && target.uptimePercent < 99;

  const item = el('li', { class: `target ${open ? 'open' : ''}` },
    el('div', {
      class: 'row-main',
      role: 'button',
      tabindex: '0',
      'aria-expanded': String(open),
      onclick: () => toggle(target.id),
      onkeydown: event => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); toggle(target.id); } },
    },
      el('div', { class: 'name' },
        el('span', { class: `dot ${status}`, title: statusLabel(target) }),
        el('div', { class: 'name-text' },
          el('strong', {}, target.name),
          el('small', {}, `${statusLabel(target)} · ${target.url}`),
        ),
      ),
      drawBars(checks),
      el('span', { class: `num ${lowUptime ? 'bad' : ''}` }, percent(target.uptimePercent)),
      el('span', { class: 'num avg' }, millis(target.avgResponseMs)),
      el('span', { class: 'chevron', 'aria-hidden': 'true' }, '›'),
    ),
  );
  if (open) item.append(await drawDetails(target));
  return item;
}

const DEMO_URL = `${location.origin}/demo/health`;

/** The demo service is a pretend website inside this app that can be switched off to show an outage. */
async function drawDemo(targets) {
  const section = document.getElementById('demo');
  let demo;
  try {
    demo = await api('/demo/state');
  } catch {
    section.hidden = true; // demo turned off on this server
    return;
  }
  const monitored = targets.some(t => t.url === DEMO_URL);
  section.hidden = false;
  if (!monitored) {
    section.replaceChildren(
      el('p', {}, el('strong', {}, 'Try an outage'),
        el('small', {}, 'Add a demo service that you can switch off, and watch the alert arrive.')),
      el('button', { type: 'button', class: 'primary', onclick: addDemo }, 'Add demo service'),
    );
    return;
  }
  section.replaceChildren(
    el('p', {}, el('strong', {}, `Demo service is ${demo.healthy ? 'running' : 'switched off'}`),
      el('small', {}, demo.healthy
        ? 'Switch it off: it fails from the next check, and an alert follows after a few failed checks.'
        : 'It answers 503 now. Switch it on again to see the recovery alert.')),
    el('button', { type: 'button', class: demo.healthy ? 'danger' : 'primary', onclick: toggleDemo },
      demo.healthy ? 'Switch off' : 'Switch on'),
  );
}

async function drawAlerts() {
  const [alerts, settings] = await Promise.all([api('/api/alerts?limit=10'), api('/api/alerts/settings')]);
  const status = document.getElementById('discord-status');
  status.className = `discord-status ${settings.discordConfigured ? 'on' : ''}`;
  status.textContent = settings.discordConfigured
    ? `Sent to Discord · after ${settings.failureThreshold} failed checks`
    : 'Discord is not connected: alerts are only shown here';

  const list = document.getElementById('alerts');
  if (alerts.length === 0) {
    list.replaceChildren(el('li', { class: 'empty' }, 'No alerts yet. They appear when a service goes down or recovers.'));
    return;
  }
  list.replaceChildren(...alerts.map(alert => {
    const down = alert.type === 'DOWN';
    const delivery = alert.delivered
      ? el('span', { class: 'delivery ok' }, 'Sent to Discord')
      : el('span', { class: `delivery ${settings.discordConfigured ? 'failed' : ''}`, title: alert.deliveryError || '' },
        settings.discordConfigured ? 'Not delivered' : 'Not sent');
    return el('li', { class: 'alert' },
      el('span', { class: `dot ${down ? 'down' : 'up'}` }),
      el('div', {},
        el('strong', {}, `${alert.targetName} ${down ? 'went down' : 'is back up'}`),
        el('small', {}, `${formatTime(alert.createdAt)} · ${alert.message}`)),
      delivery,
    );
  }));
}

async function refresh() {
  try {
    const targets = await api(`/api/overview?period=${state.period}`);
    drawBanner(targets);
    await Promise.all([drawDemo(targets), drawAlerts()]);
    const list = document.getElementById('targets');
    const items = await Promise.all(targets.map(drawTarget));
    list.replaceChildren(...(items.length ? items : [el('li', { class: 'empty' }, 'Nothing here yet.')]));
    document.getElementById('updated').textContent =
      `Updated ${new Date().toLocaleTimeString()} · refreshes every ${REFRESH_SECONDS} seconds`;
  } catch (error) {
    const banner = document.getElementById('banner');
    banner.className = 'banner banner-down';
    banner.replaceChildren(el('span', { class: 'banner-text' }, `Cannot reach the API: ${error.message}`));
  }
}

function scheduleRefresh() {
  clearInterval(state.timer);
  state.timer = setInterval(refresh, REFRESH_SECONDS * 1000);
}

// ---- Actions ------------------------------------------------------------------------------------------------

function toggle(id) {
  if (state.open.has(id)) state.open.delete(id);
  else state.open.add(id);
  refresh();
}

async function removeTarget(target) {
  if (!confirm(`Stop monitoring "${target.name}" and delete its history?`)) return;
  try {
    await api(`/api/targets/${target.id}`, { method: 'DELETE' });
    state.open.delete(target.id);
    refresh();
  } catch (error) {
    alert(error.message);
  }
}

async function addDemo() {
  try {
    await api('/api/targets', {
      method: 'POST',
      body: JSON.stringify({ name: 'Demo service', url: DEMO_URL, intervalSeconds: 60 }),
    });
    refresh();
  } catch (error) {
    alert(error.message);
  }
}

async function toggleDemo() {
  await api('/demo/toggle', { method: 'POST' });
  refresh();
}

function setupPeriods() {
  for (const button of document.querySelectorAll('[data-period]')) {
    button.addEventListener('click', () => {
      state.period = button.dataset.period;
      document.querySelectorAll('[data-period]').forEach(b => b.classList.toggle('active', b === button));
      refresh();
    });
  }
}

function setupForm() {
  const form = document.getElementById('add-form');
  const toggleButton = document.getElementById('add-toggle');
  const formError = document.getElementById('form-error');
  const clearErrors = () => {
    form.querySelectorAll('.field-error').forEach(span => { span.textContent = ''; });
    formError.textContent = '';
  };
  const close = () => { form.hidden = true; form.reset(); clearErrors(); };

  toggleButton.addEventListener('click', () => {
    form.hidden = !form.hidden;
    if (!form.hidden) form.elements.name.focus();
  });
  document.getElementById('add-cancel').addEventListener('click', close);

  form.addEventListener('submit', async event => {
    event.preventDefault();
    clearErrors();
    const data = Object.fromEntries(new FormData(form));
    data.intervalSeconds = Number(data.intervalSeconds);
    try {
      await api('/api/targets', { method: 'POST', body: JSON.stringify(data) });
      close();
      refresh();
    } catch (error) {
      // Show the API's validation messages next to the fields they belong to.
      const fieldErrors = error.body?.errors || {};
      for (const [field, message] of Object.entries(fieldErrors)) {
        const span = form.querySelector(`.field-error[data-for="${field}"]`);
        if (span) span.textContent = message;
      }
      if (Object.keys(fieldErrors).length === 0) formError.textContent = error.message;
    }
  });
}

setupPeriods();
setupForm();
refresh();
scheduleRefresh();
