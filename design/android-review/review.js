const app = document.getElementById('app');
const phone = document.getElementById('phone');
const picker = document.getElementById('state');
let model;
let view = 'home';
let connectionState = 'verified';
let holdTimer;
let draft = null;
const names = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
function fresh() {
  return {
    enabled: true,
    active: false,
    access: true,
    sound: true,
    connected: true,
    once: false,
    complete: false,
    hour: '07',
    minute: '00',
    days: [true, true, true, true, true, false, false],
  };
}
function ready() {
  return model.access && model.sound && model.connected;
}
function repeatText() {
  if (model.once) return 'One night · Tuesday 20 October';
  const selected = names.filter((_, i) => model.days[i]);
  if (selected.length === 7) return 'Every day';
  if (selected.join(',') === names.slice(0, 5).join(',')) return 'Monday–Friday';
  return selected.map((s) => s.slice(0, 3)).join(', ');
}
function icon(name) {
  return materialSymbols[name] || materialSymbols.link;
}
function bar(title, back = 'home') {
  return title
    ? `<header class="bar"><button class="icon" aria-label="Back" data-go="${back}">${icon('back')}</button><div class="bar-title">${title}</div></header>`
    : `<header class="bar"><div class="brand"><span class="horizon" aria-hidden="true"></span>Curfew</div><button class="icon" aria-label="Settings" data-go="settings">${icon('settings')}</button></header>`;
}
function row(label, value, target, symbol = '') {
  return `<button class="row" data-go="${target}">${symbol ? `<span class="symbol" aria-hidden="true">${icon(symbol)}</span>` : ''}<span class="copy"><strong>${label}</strong>${value ? `<span class="small">${value}</span>` : ''}</span><span class="chevron" aria-hidden="true">${icon('chevron')}</span></button>`;
}
function hero() {
  return `<section class="hero" aria-label="Alarm schedule">${model.complete ? '<p class="label">One-night alarm complete</p>' : ''}<div class="alarm-time-row"><button class="time-button" data-go="edit" aria-label="Change wake time ${model.hour}:${model.minute}"><span class="time">${model.hour}:${model.minute}</span></button>${model.complete ? '' : `<button class="switch" role="switch" aria-label="${model.active ? 'Enable future alarms' : 'Enable alarm'}" aria-checked="${model.enabled}" id="armed"><span></span></button>`}</div>${model.once ? `<p class="next">${repeatText()}</p>` : `<div class="alarm-days" aria-label="Repeats ${repeatText()}">${names.map((day, i) => `<span class="alarm-day ${model.days[i] ? 'selected' : ''}" aria-label="${day}${model.days[i] ? ', on' : ', off'}">${day.slice(0, 1)}</span>`).join('')}</div>`}</section>`;
}
function go(state) {
  clearTimeout(holdTimer);
  if (state === 'edit' && view !== 'edit') draft = { ...model, days: [...model.days] };
  if (view === 'edit' && state !== 'edit') draft = null;
  render(state);
}
function render(state) {
  view = state;
  picker.value = [...picker.options].some((o) => o.value === state) ? state : 'home';
  document.getElementById('clock').textContent = model.active ? '7:00' : '9:41';
  document.getElementById('screen-label').textContent = [
    'checking',
    'rejected',
    'unavailable',
    'review',
  ].includes(state)
    ? 'Proposed verifier-issued setup · The service shown is a sample.'
    : state === 'recovery-auth'
      ? 'Proposed Android credential handoff · No authorization occurs in this preview.'
      : state === 'connect' || state === 'no-provider'
        ? 'Enrollment proposal · A supported verifier still needs implementation.'
        : 'Design proposal · This preview does not arm or release an alarm.';
  if (['home', 'unconfigured', 'off', 'active', 'complete'].includes(state)) {
    app.innerHTML =
      bar() +
      `<main class="screen daily">${model.active ? `<div class="notice"><p><strong>Waiting for Morning check-in</strong>Changing future alarms will not release this alarm.</p></div><button class="primary" data-go="ringing">Return to alarm</button>` : ''}${hero()}<div class="wake-summary">${row(model.connected ? 'Morning check-in' : 'Connect a check-in', '', model.connected ? 'review' : 'connect', 'link')}</div>${!ready() ? `<div class="space"></div><button class="primary" data-go="setup">Finish setup</button>` : !model.enabled && !model.active && !model.complete ? `<div class="space"></div><button class="primary" id="enable">Turn on alarm</button>` : '<div class="space"></div>'}</main>`;
  } else if (state === 'edit') {
    draft ??= { ...model, days: [...model.days] };
    app.innerHTML =
      bar('Edit alarm', model.active ? 'active' : 'home') +
      `<main class="screen editor"><aside class="editor-overview"><p class="eyebrow">Current alarm</p><h2>${model.hour}:${model.minute}</h2><p class="muted">${repeatText()}</p></aside><section class="editor-fields" aria-label="Alarm editor"><div class="time-editor"><input aria-label="Hour" type="text" inputmode="numeric" value="${draft.hour}" maxlength="2"><span aria-hidden="true">:</span><input aria-label="Minute" type="text" inputmode="numeric" value="${draft.minute}" maxlength="2"></div><p id="time-error" class="small danger-copy" role="status" hidden></p><fieldset><legend>Repeat</legend><div class="segmented"><button id="once" aria-pressed="${draft.once}">One night</button><button id="weekly" aria-pressed="${!draft.once}">Weekly</button></div></fieldset>${draft.once ? `<div class="group">${row('Date', 'Tuesday 20 October', 'edit')}</div>` : `<div class="chips" aria-label="Repeating days">${names.map((d, i) => `<button class="chip" aria-label="${d}" aria-pressed="${draft.days[i]}">${d[0]}</button>`).join('')}</div>`}${model.active ? '<p class="small muted">This does not release the current alarm.</p>' : ''}<div class="space"></div><button class="primary" id="save">Save</button></section></main>`;
  } else if (state === 'setup') {
    const label = !model.access
      ? 'Allow alarm access'
      : !model.sound
        ? 'Check the sound'
        : !model.connected
          ? 'Connect a wake check'
          : 'Review alarm';
    const target = !model.access
      ? 'grant'
      : !model.sound
        ? 'sound'
        : !model.connected
          ? 'connect'
          : 'home';
    app.innerHTML =
      bar('Set up alarm') +
      `<main class="screen"><div class="progress-check">${[
        ['Alarm access', 'Exact alarms and notifications', model.access],
        ['Alarm sound', 'Confirm you can hear it', model.sound],
        [
          'Wake check',
          model.connected ? 'Morning check-in' : 'Choose what can release the alarm',
          model.connected,
        ],
      ]
        .map(
          ([title, sub, done], i) =>
            `<div class="step-row"><span class="${done ? 'check' : 'number'}" aria-label="${done ? 'Complete' : 'Not complete'}">${done ? icon('check') : i + 1}</span><span class="copy"><strong>${title}</strong><span class="small muted">${sub}</span></span></div>`,
        )
        .join(
          '',
        )}</div><details><summary>Android limits</summary><p class="details">Powering off or force-stopping Curfew can prevent the alarm. Keep alarm access enabled.</p></details><div class="space"></div><button class="primary" ${target === 'grant' ? 'id="grant"' : `data-go="${target}"`}>${label}</button></main>`;
  } else if (state === 'sound') {
    app.innerHTML =
      bar('Alarm sound', 'setup') +
      `<main class="screen"><div class="stack"><h2>Can you hear it?</h2><p class="muted">Play the alarm at the volume you plan to use.</p></div><div class="authority"><label class="label" for="volume">Alarm volume</label><input id="volume" type="range" min="0" max="100" value="70" aria-valuetext="70 percent"></div><p id="sound-feedback" role="status" class="small muted"></p><div class="space"></div><button class="secondary" id="play">Play alarm</button><button class="primary" id="heard" disabled>Yes, I heard it</button><button class="text-action" id="no-sound">I can’t hear it</button></main>`;
  } else if (state === 'connect') {
    app.innerHTML =
      bar('Wake check') +
      `<main class="screen"><div class="group">${row('Scan QR code', '', 'checking', 'qr')}${row('Choose setup file', '', 'checking', 'file')}</div><button class="text-action" data-go="no-provider">Where do I get this?</button><details><summary>Who can turn it off?</summary><p class="details">Your check-in tells Curfew when you are up. Only connect one you recognize and trust.</p></details><div class="space"></div></main>`;
  } else if (state === 'no-provider') {
    app.innerHTML =
      bar('Wake check', 'connect') +
      `<main class="screen"><div class="stack"><p class="muted">Ask the person or service running your check-in for a Curfew QR code or setup file. This version does not include a built-in check.</p></div><div class="notice"><p>Connect and test your check-in before turning on the alarm.</p></div><div class="space"></div><button class="primary" data-go="connect">I have a code or file</button><button class="text-action" data-go="home">Back to alarm</button></main>`;
  } else if (['review', 'checking', 'rejected', 'unavailable'].includes(state)) {
    connectionState = {
      review: 'verified',
      checking: 'checking',
      rejected: 'rejected',
      unavailable: 'unavailable',
    }[state];
    app.innerHTML =
      bar('Wake check', 'connect') +
      `<main class="screen"><div class="connection-mark" aria-hidden="true">M</div><div class="stack"><h2>Morning check-in</h2><p class="muted">wake.example.test</p></div><div class="${connectionState === 'rejected' ? 'notice error' : 'status-line'}" role="status">${connectionState === 'verified' ? `<span class="check" aria-hidden="true">${icon('check')}</span>Connection confirmed` : connectionState === 'checking' ? 'Checking the connection…' : connectionState === 'unavailable' ? 'We couldn’t reach your check-in.' : 'We couldn’t confirm this setup.'}</div><section class="authority"><p class="label">This check-in can stop your alarm.</p><p class="muted">It works each morning until you remove it. Each check-in stops one alarm.</p></section><details><summary>Connection details</summary><p class="details">Replace or remove it in Settings. Changing it will not release an alarm already in progress.</p>${model.connected ? '<button class="text-action" id="remove">Remove from future alarms</button>' : ''}</details><div class="space"></div>${connectionState === 'verified' ? (model.connected ? '' : `<button class="primary" id="use">Connect check-in</button>`) : connectionState === 'checking' ? '<button class="primary" disabled>Connect check-in</button>' : '<button class="primary" id="retry">Try again</button>'}<button class="text-action" data-go="connect">Choose another</button></main>`;
  } else if (['ringing', 'quiet', 'offline'].includes(state)) {
    model.active = true;
    app.innerHTML =
      bar('Alarm', 'active') +
      `<main class="screen ringing"><div class="ring-copy"><div class="pulse"><span class="horizon" aria-hidden="true"></span></div><h2>Time to get up.</h2><div class="time">07:00</div><p class="muted">${state === 'quiet' ? 'Next ring in 00:45' : 'Waiting for Morning check-in'}</p></div><div class="space"></div><div class="ring-bottom">${state === 'offline' ? '<div class="notice"><p class="small">No connection. The alarm keeps ringing while it retries.</p></div>' : ''}<button class="primary" id="wake-action">Open check-in</button><button class="text-action" data-go="recovery">Emergency recovery</button><p id="ring-feedback" class="small muted" role="status"></p></div></main>`;
  } else if (state === 'recovery') {
    app.innerHTML =
      bar('Emergency recovery', 'ringing') +
      `<main class="screen"><p class="muted">This stops the alarm without completing your check-in. Curfew records the recovery.</p><label class="label" for="reason">What happened?</label><textarea id="reason" minlength="50"></textarea><p id="reason-count" class="small muted">At least 50 characters</p><div class="space"></div><button class="primary hold" id="hold" disabled>Hold for 3 seconds</button></main>`;
  } else if (state === 'recovery-auth') {
    app.innerHTML =
      bar('Confirm recovery', 'recovery') +
      `<main class="screen"><div class="platform"><span class="symbol" style="width:32px;height:32px">${icon('lock')}</span><p class="label">Android screen lock</p><p class="small muted">If you cancel or cannot confirm, the alarm keeps ringing.</p></div><div class="space"></div><button class="primary" id="system-lock">Continue to screen lock</button><p id="recovery-feedback" class="small muted" role="status"></p></main>`;
  } else if (state === 'settings') {
    app.innerHTML =
      bar('Settings', model.active ? 'active' : 'home') +
      `<main class="screen"><div class="group">${row('Wake check', model.connected ? 'Morning check-in' : 'Not connected', model.connected ? 'review' : 'connect')}${row('Alarm access and sound', '', 'setup')}</div><div class="group">${row('Account', 'Not signed in', 'account')}${row('Appearance', 'Curfew theme', 'appearance')}</div><p class="small muted">Alarms work without a Curfew account.</p><div class="space"></div></main>`;
  }
  if (state === 'account') {
    app.innerHTML =
      bar('Account', 'settings') +
      '<main class="screen"><p class="muted">Sign in to connect your devices. Alarms work without an account.</p><div class="space"></div><button class="text-action" data-go="settings">Not now</button></main>';
  }
  if (state === 'appearance') {
    app.innerHTML =
      bar('Appearance', 'settings') +
      '<main class="screen"><div class="group">' +
      row('Light', '', 'appearance-light') +
      row('Dark', '', 'appearance-dark') +
      '</div></main>';
  }
  if (state === 'appearance-light' || state === 'appearance-dark') {
    phone.dataset.theme = state === 'appearance-light' ? 'light' : 'dark';
    go('appearance');
    return;
  }
  app.querySelectorAll('[data-go]').forEach(
    (b) =>
      (b.onclick = () => {
        go(b.dataset.go);
      }),
  );
  const arm = document.getElementById('armed');
  if (arm)
    arm.onclick = () => {
      if (!ready()) {
        go('setup');
        return;
      }
      model.enabled = !model.enabled;
      model.complete = false;
      go(model.active ? 'active' : 'home');
    };
  const enable = document.getElementById('enable');
  if (enable)
    enable.onclick = () => {
      if (ready()) {
        model.enabled = true;
        go('home');
      }
    };
  const save = document.getElementById('save');
  if (save)
    save.onclick = () => {
      const f = app.querySelectorAll('.editor-fields input'),
        raw = [f[0].value, f[1].value],
        h = Number(raw[0]),
        m = Number(raw[1]);
      const error = document.getElementById('time-error');
      if (
        raw.some((v) => !/^\d{1,2}$/.test(v)) ||
        h > 23 ||
        m > 59 ||
        (!draft.once && !draft.days.some(Boolean))
      ) {
        error.hidden = false;
        error.textContent = 'Choose a valid time and at least one repeating day.';
        f[0].setAttribute('aria-invalid', 'true');
        return;
      }
      model.once = draft.once;
      model.days = [...draft.days];
      model.hour = String(h).padStart(2, '0');
      model.minute = String(m).padStart(2, '0');
      model.complete = false;
      go(model.active ? 'active' : 'home');
    };
  const once = document.getElementById('once');
  if (once)
    once.onclick = () => {
      draft.hour = app.querySelector('[aria-label=Hour]').value;
      draft.minute = app.querySelector('[aria-label=Minute]').value;
      draft.once = true;
      render('edit');
    };
  const weekly = document.getElementById('weekly');
  if (weekly)
    weekly.onclick = () => {
      draft.hour = app.querySelector('[aria-label=Hour]').value;
      draft.minute = app.querySelector('[aria-label=Minute]').value;
      draft.once = false;
      render('edit');
    };
  app.querySelectorAll('.chip').forEach(
    (b, i) =>
      (b.onclick = () => {
        draft.days[i] = !draft.days[i];
        b.setAttribute('aria-pressed', draft.days[i]);
      }),
  );
  const grant = document.getElementById('grant');
  if (grant)
    grant.onclick = () => {
      model.access = true;
      go('setup');
    };
  const volume = document.getElementById('volume');
  if (volume)
    volume.oninput = () => volume.setAttribute('aria-valuetext', volume.value + ' percent');
  const play = document.getElementById('play');
  if (play)
    play.onclick = () => {
      document.getElementById('sound-feedback').textContent = 'Did you hear the alarm?';
      document.getElementById('heard').disabled = false;
    };
  const heard = document.getElementById('heard');
  if (heard)
    heard.onclick = () => {
      model.sound = true;
      go('setup');
    };
  const noSound = document.getElementById('no-sound');
  if (noSound)
    noSound.onclick = () => {
      document.getElementById('sound-feedback').textContent =
        'Check alarm volume and audio output in Android settings, then play again.';
      document.getElementById('heard').disabled = true;
    };
  const use = document.getElementById('use');
  if (use)
    use.onclick = () => {
      if (connectionState === 'verified') {
        model.connected = true;
        go('home');
      }
    };
  const retry = document.getElementById('retry');
  if (retry) retry.onclick = () => go('checking');
  const remove = document.getElementById('remove');
  if (remove)
    remove.onclick = () => {
      model.connected = false;
      model.enabled = false;
      go(model.active ? 'active' : 'home');
    };
  const wake = document.getElementById('wake-action');
  if (wake)
    wake.onclick = () =>
      (document.getElementById('ring-feedback').textContent =
        'Your check-in hasn’t confirmed yet. The alarm keeps ringing.');
  const reason = document.getElementById('reason');
  if (reason)
    reason.oninput = () => {
      const valid = reason.value.trim().length >= 50;
      document.getElementById('hold').disabled = !valid;
      document.getElementById('reason-count').textContent = valid
        ? 'Reason added'
        : `${50 - reason.value.trim().length} more characters`;
    };
  const hold = document.getElementById('hold');
  if (hold) {
    const start = () => {
      if (!hold.disabled) {
        hold.textContent = 'Keep holding…';
        holdTimer = setTimeout(() => go('recovery-auth'), 3000);
      }
    };
    const cancel = () => {
      clearTimeout(holdTimer);
      hold.textContent = 'Hold for 3 seconds';
    };
    hold.onpointerdown = start;
    hold.onpointerup = cancel;
    hold.onpointerleave = cancel;
    hold.onpointercancel = cancel;
    hold.onkeydown = (e) => {
      if ((e.key === ' ' || e.key === 'Enter') && !e.repeat) {
        e.preventDefault();
        start();
      }
    };
    hold.onkeyup = cancel;
    hold.onblur = cancel;
  }
  const systemLock = document.getElementById('system-lock');
  if (systemLock)
    systemLock.onclick = () =>
      (document.getElementById('recovery-feedback').textContent =
        'The alarm keeps ringing until you confirm with your screen lock.');
}
function scenario(state) {
  draft = null;
  model = fresh();
  if (
    [
      'unconfigured',
      'setup',
      'connect',
      'no-provider',
      'checking',
      'rejected',
      'unavailable',
      'sound',
    ].includes(state)
  )
    model = { ...model, enabled: false, access: false, sound: false, connected: false };
  if (state === 'off') model.enabled = false;
  if (state === 'complete') model = { ...model, enabled: false, once: true, complete: true };
  if (['active', 'ringing', 'quiet', 'offline', 'recovery', 'recovery-auth'].includes(state))
    model.active = true;
  render(state);
}
picker.onchange = () => scenario(picker.value);
document.getElementById('theme').onclick = (e) => {
  phone.dataset.theme = phone.dataset.theme === 'light' ? 'dark' : 'light';
  e.currentTarget.textContent = phone.dataset.theme === 'light' ? 'Dark theme' : 'Light theme';
};
document.getElementById('scale').onclick = (e) => {
  const large = phone.dataset.scale !== 'large';
  phone.dataset.scale = large ? 'large' : 'normal';
  e.currentTarget.setAttribute('aria-pressed', large);
  e.currentTarget.textContent = large ? 'Normal text' : 'Large text';
};
document.getElementById('window-size').onchange = (e) => {
  const wide = e.target.value === '840';
  phone.classList.toggle('wide', wide);
  phone.style.width = e.target.value + 'px';
  document.querySelector('.workspace').classList.toggle('wide', wide);
  if (wide) scenario('edit');
};
scenario('home');
