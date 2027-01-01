// 곧내림 홈페이지. 움직임은 모두 "이동"을 설명하는 데만 쓴다. 스크립트가 없어도 내용은 다 보인다.
(() => {
  const $ = (s, el = document) => el.querySelector(s);
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
  document.documentElement.classList.add('js');

  // ---- 첫 화면: 노선과 앱 화면이 같은 이동을 보여 준다 ----
  const STOPS = ['강남', '역삼', '선릉', '삼성', '종합운동장', '잠실새내', '잠실'];
  const END = STOPS.length - 1;
  const hero = $('.hero'), map = $('.map'), live = $('#live'), replay = $('.replay');
  const ui = {
    kicker: $('.p-kicker', live), main: $('.p-main', live), sub: $('.p-sub', live), eta: $('.p-eta', live),
    band: $('.p-band i', live), line: $('.p-line', live), train: $('.p-train', live), stops: [...live.querySelectorAll('.p-line li')],
  };
  let route = null, now = 1.3, shown = '';

  // 노선도처럼 45도로만 꺾는다. 역은 꺾인 길 위에 x 간격으로 놓는다
  function draw() {
    const box = hero.getBoundingClientRect(), slot = $('.slot').getBoundingClientRect(), phone = live.getBoundingClientRect();
    const wide = phone.left >= slot.right;
    const w = box.width, x0 = slot.left - box.left + 9, x1 = wide ? phone.left - box.left - 56 : w - x0;
    const step = (x1 - x0) / END, top = slot.top - box.top + slot.height * .34, drop = wide ? 44 : 26;
    const bend = x0 + step * 3.5 - drop / 2;
    const yAt = x => top + drop - clamp(x - bend, 0, drop);
    route = t => { const x = x0 + step * t; return [x, yAt(x)]; };
    const names = STOPS.map((s, i) => {
      const [x, y] = route(i);
      if (!wide && i && i < END) return '';
      return `<text x="${x}" y="${y + 34}" text-anchor="${i ? (wide ? 'middle' : 'end') : 'start'}" ${i ? '' : 'dx="-9"'} ${!wide && i ? 'dx="9"' : ''}>${s}</text>`;
    }).join('');
    const path = `M0 ${top + drop}H${bend}L${bend + drop} ${top}H${w}`;
    map.setAttribute('viewBox', `0 0 ${w} ${box.height}`);
    map.innerHTML = `<path class="rail" d="${path}"/><path class="gone" d="${path}" pathLength="1"/>` +
      STOPS.map((_, i) => { const [x, y] = route(i); return `<circle class="st" cx="${x}" cy="${y}" r="${i === END ? 9 : 6}"/>`; }).join('') +
      names + '<circle class="me" r="11"/>';
    const full = w + drop * (Math.SQRT2 - 1);
    route.gone = t => { const x = route(t)[0]; return (x + clamp(x - bend, 0, drop) * (Math.SQRT2 - 1)) / full; };
    show(now, true);
  }

  function show(t, force) {
    now = t;
    const [x, y] = route(t);
    $('.me', map).setAttribute('transform', `translate(${x} ${y})`);
    $('.gone', map).style.strokeDashoffset = 1 - route.gone(t);
    ui.band.style.transform = `scaleX(${t / END})`;
    const i = Math.floor(t + .001), a = ui.stops[i], b = ui.stops[Math.min(i + 1, END)];
    ui.train.style.transform = `translateY(${a.offsetTop + (b.offsetTop - a.offsetTop) * (t - i) + a.offsetHeight / 2}px)`;
    const state = t >= END - .72 ? 'ring' : i >= END - 1 ? 'ready' : 'go';
    if (!force && shown === state + i) return;
    shown = state + i;
    live.dataset.state = state;
    map.querySelectorAll('.st').forEach((c, k) => c.classList.toggle('past', k <= i));
    ui.stops.forEach((li, k) => { li.classList.toggle('past', k < i); li.classList.toggle('goal', k === END); });
    const left = END - i;
    if (state === 'go') {
      ui.kicker.textContent = '잠실까지';
      ui.main.innerHTML = `<b>${left}</b><small>역</small>`;
      ui.sub.textContent = `다음 역 ${STOPS[i + 1]}`;
      ui.eta.textContent = `약 ${left * 2 + 1}분`;
    } else if (state === 'ready') {
      ui.kicker.textContent = '다음 역';
      ui.main.innerHTML = '<b class="name">잠실</b>';
      ui.sub.textContent = '여기서 내려요';
      ui.eta.textContent = '약 2분';
    }
  }

  let run = 0;
  function play() {
    const id = ++run;
    let leg = 0, clock = 0, last = 0;
    replay.hidden = true;
    show(0, true);
    // 역 사이는 부드럽게 달리고 역에서 잠깐 선다. 내리기 직전, 알람이 울리는 화면에서 끝난다
    const frame = ts => {
      if (id !== run) return;
      const seen = hero.getBoundingClientRect().bottom > 120;
      if (last && seen) clock += Math.min(ts - last, 50);
      last = ts;
      const ride = leg === END - 1 ? 1500 : 950, wait = 420, far = leg === END - 1 ? .7 : 1;
      if (clock >= wait) {
        const k = clamp((clock - wait) / ride, 0, 1);
        show(leg + far * k * k * (3 - 2 * k));
        if (k === 1) { leg++; clock = 0; }
      }
      if (leg < END) requestAnimationFrame(frame); else replay.hidden = false;
    };
    requestAnimationFrame(frame);
  }
  replay.addEventListener('click', play);

  // ---- 이용 방법: 스크롤이 곧 이동이다 ----
  const journey = $('.journey'), here = $('.here'), marks = [...document.querySelectorAll('.when')];
  let from = 0, to = 0;
  function measure() {
    // 등장 효과로 옮겨진 만큼은 빼고 재려고 offsetTop을 쓴다
    const topOf = el => { let y = 0; while (el && el !== journey) { y += el.offsetTop; el = el.offsetParent; } return y; };
    const mid = m => topOf(m) + m.offsetHeight / 2;
    from = mid(marks[0]); to = mid(marks[marks.length - 1]);
    const ring = $('.ring');
    ring.style.setProperty('--end', `${to - topOf(ring)}px`);
    $('.set').style.setProperty('--start', `${from}px`);
  }
  let queued = false;
  function follow() {
    queued = false;
    const y = clamp(innerHeight * .46 - journey.getBoundingClientRect().top, from, to);
    here.style.transform = `translateY(${y}px)`;
  }
  addEventListener('scroll', () => { if (!queued) { queued = true; requestAnimationFrame(follow); } }, { passive: true });

  const relayout = () => { draw(); measure(); follow(); };
  let width = 0;
  new ResizeObserver(() => { if (innerWidth !== width) { width = innerWidth; relayout(); } }).observe(document.body);
  document.fonts?.ready.then(relayout);
  addEventListener('load', relayout);

  // ---- 화면에 들어올 때 한 번 ----
  const once = (el, fn, at = .35) => new IntersectionObserver((e, o) => {
    if (e.some(x => x.isIntersecting)) { o.disconnect(); fn(el); }
  }, { threshold: at }).observe(el);
  document.querySelectorAll('.rv, .days, .signal, .last').forEach(el => once(el, () => el.classList.add('in'), .2));

  const count = $('.count b'), push = $('.push');
  if (!calm) {
    count.textContent = '3';
    once($('.count'), () => setTimeout(() => {
      count.textContent = '2';
      count.parentNode.classList.add('tick');
      push.classList.add('buzz');
    }, 650), .6);
  }

  // ---- 알람을 직접 밀어서 끄기 ----
  const ring = $('.ring'), phone = $('.phone', ring), range = $('input', ring), hint = $('.try', ring), again = $('.again', ring);
  const setRange = v => { range.value = v; range.parentNode.style.setProperty('--v', v / 100); };
  function silence() {
    phone.dataset.state = 'done';
    ring.classList.add('off');
    hint.textContent = '알람이 꺼졌어요';
    range.disabled = true;
    again.focus({ preventScroll: true });
  }
  range.addEventListener('input', () => { setRange(range.value); if (range.value >= 96) silence(); });
  // 끝까지 밀지 않으면 앱처럼 제자리로 돌아간다. 키보드로는 조금씩 밀 수 있다
  range.addEventListener('pointerup', () => { if (range.value < 96) setRange(0); });
  again.addEventListener('click', () => {
    range.disabled = false;
    setRange(0);
    phone.dataset.state = 'ring';
    ring.classList.remove('off');
    hint.textContent = '화면을 직접 밀어서 꺼 보세요';
    range.focus({ preventScroll: true });
    shake();
  });
  const shake = () => { if (calm) return; phone.classList.remove('buzz'); void phone.offsetWidth; phone.classList.add('buzz'); };
  once(phone, shake, .6);

  relayout();
  if (!calm) { show(0, true); setTimeout(play, 700); }

  // ---- 먼저 써 보기 신청: Firestore에 넣기만 한다(읽기는 firestore.rules가 막는다) ----
  const join = $('.join'), msg = $('.msg', join), email = join.elements.email, agree = join.elements.agree;
  const DOCS = 'projects/gonnaerim/databases/(default)/documents';
  const say = (text, field) => {
    msg.textContent = text;
    email.setAttribute('aria-invalid', field === email);
    if (field) field.focus();
  };
  document.querySelectorAll('a[href="#join"]').forEach(a => a.addEventListener('click', e => {
    e.preventDefault(); // 기본 이동은 입력칸의 초점을 빼앗는다
    join.scrollIntoView({ block: 'center' });
    email.focus({ preventScroll: true });
  }));
  join.addEventListener('submit', async e => {
    e.preventDefault();
    const value = email.value.trim(), send = $('button', join);
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(value)) return say('메일 주소를 확인해 주세요.', email);
    if (!agree.checked) return say('메일 주소를 받는 데 동의해 주세요.', agree);
    send.disabled = true;
    say('보내는 중이에요.');
    try {
      const id = [...crypto.getRandomValues(new Uint8Array(15))].map(b => b.toString(16).padStart(2, '0')).join('');
      const res = await fetch(`https://firestore.googleapis.com/v1/${DOCS}:commit`, {
        method: 'POST', signal: AbortSignal.timeout(15000),
        body: JSON.stringify({ writes: [{
          update: { name: `${DOCS}/testers/${id}`, fields: { email: { stringValue: value } } },
          updateTransforms: [{ fieldPath: 'at', setToServerValue: 'REQUEST_TIME' }], currentDocument: { exists: false },
        }] }),
      });
      if (!res.ok) throw new Error(res.status);
      join.classList.add('sent');
      say('신청했어요. 테스트가 열리면 적어 주신 주소로 초대할게요.');
    } catch {
      say('보내지 못했어요. 잠시 뒤 다시 누르거나 ');
      msg.insertAdjacentHTML('beforeend', '<a href="mailto:gimyongjun796@gmail.com">메일로 신청</a>해 주세요.');
    }
    send.disabled = false;
  });
})();
