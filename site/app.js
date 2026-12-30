/* Progressive enhancement. The HTML contains a direct APK URL even without JS. */
(() => {
  'use strict';
  const one = (q, root = document) => root.querySelector(q);
  const all = (q, root = document) => Array.from(root.querySelectorAll(q));
  const root = document.documentElement;
  const systemDark = matchMedia('(prefers-color-scheme: dark)');
  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const light = () => motion.matches || root.classList.contains('lite');
  const onChange = (query, fn) => {
    if (query.addEventListener) query.addEventListener('change', fn);
    else query.addListener(fn);
  };
  const header = one('#topnav');
  const modes = one('#modes');
  const links = one('#links');
  const themeBtn = one('#modeToggle');
  const menu = one('#menuToggle');
  function apply(mode) {
    root.dataset.mode = mode;
    const dark = mode === 'system' ? systemDark.matches : mode === 'dark';
    root.dataset.theme = dark ? 'dark' : 'light';
    const mainShot = one('.phone.middle');
    mainShot.dataset.zoom = dark ? 'night' : 'course';
    const screen = one('img', mainShot);
    screen.src = dark ? './assets/clean/night.png' : './assets/clean/course.png';
    screen.alt = dark ? '深色主题下实际运行的示例课表' : '实际运行的示例课表';
    one('meta[name="theme-color"]').content = dark ? '#090e18' : '#edf4ff';
    all('[data-mode]', modes).forEach(b => b.setAttribute('aria-pressed', String(mode === b.dataset.mode)));
  }
  apply(root.dataset.mode);
  onChange(systemDark, () => apply(root.dataset.mode));
  function panel(current) {
    links.classList.toggle('open', current === links);
    modes.hidden = current !== modes;
    menu.setAttribute('aria-expanded', String(current === links));
    themeBtn.setAttribute('aria-expanded', String(!modes.hidden));
    one('use', menu).setAttribute('href', current === links ? '#times' : '#bars');
  }
  themeBtn.onclick = () => panel(modes.hidden ? modes : null);
  menu.onclick = () => {
    panel(links.classList.contains('open') ? null : links);
    if (links.classList.contains('open')) one('a', links).focus({preventScroll:true});
  };
  all('button', modes).forEach(b => b.onclick = () => {
    apply(b.dataset.mode);
    try { localStorage.setItem('schedr-theme', b.dataset.mode); } catch {}
    panel(null);
    themeBtn.focus({preventScroll:true});
  });
  document.addEventListener('click', e => {
    if (!header.contains(e.target) || e.target.closest('a')) panel(null);
  });
  document.addEventListener('focusin', e => { if (!header.contains(e.target)) panel(null); });
  document.addEventListener('keydown', e => {
    if (e.key !== 'Escape') return;
    if (!modes.hidden) themeBtn.focus();
    if (links.classList.contains('open')) menu.focus();
    panel(null);
  });

  const sections = all('main > section');
  const anchors = all('a', links);
  const phones = one('.phones');
  const sky = one('.sky');
  let queued = false;
  let active = '';
  function scrollFrame() {
    queued = false;
    const y = window.scrollY;
    const edge = innerHeight * .32;
    let now = 'home';
    for (const section of sections) if (section.getBoundingClientRect().top <= edge) now = section.id;
    if (innerHeight + y >= root.scrollHeight - 2) now = 'guide';
    header.classList.toggle('scrolled', y > 20);
    if (now !== active) {
      anchors.forEach(a => {
        if (a.hash === '#' + now) a.setAttribute('aria-current', 'location');
        else a.removeAttribute('aria-current');
      });
      active = now;
    }
    phones.style.setProperty('--drift', (light() ? 0 : Math.max(-25, y * -.032)) + 'px');
  }
  const scroll = () => { if (!queued) { queued = true; requestAnimationFrame(scrollFrame); } };
  window.addEventListener('scroll', scroll, {passive:true});
  window.addEventListener('resize', scroll, {passive:true});
  onChange(motion, scroll);
  scroll();
  if (matchMedia('(pointer:fine)').matches && !root.classList.contains('lite')) {
    let next, host;
    const update = (el, x, y) => {
      el.style.setProperty('--cx', x + 'px');
      el.style.setProperty('--cy', y + 'px');
    };
    window.addEventListener('pointermove', e => {
      if (light() || e.pointerType === 'touch') return;
      if (next) cancelAnimationFrame(next);
      next = requestAnimationFrame(() => {
        const x = e.clientX, y = e.clientY;
        const surface = e.target.closest('.glass,.primary');
        if (surface !== host && host) {
          host.style.removeProperty('--cx'); host.style.removeProperty('--cy');
        }
        host = surface;
        if (surface) {
          const rect = surface.getBoundingClientRect();
          update(surface, x - rect.left, y - rect.top);
        }
        if (active === 'home') {
          sky.style.setProperty('--ox', (x / innerWidth - .5) * 27 + 'px');
          sky.style.setProperty('--oy', (y / innerHeight - .5) * 18 + 'px');
        }
      });
    }, {passive:true});
  }
  if ('IntersectionObserver' in window && !light()) {
    const appear = new IntersectionObserver(entries => entries.forEach(e => {
      if (!e.isIntersecting) return;
      appear.unobserve(e.target);
      if (!light() && e.target.animate && e.boundingClientRect.top > 50) {
        e.target.animate([{transform:'translateY(13px)',opacity:.52},{transform:'none',opacity:1}],
          {duration:470,easing:'cubic-bezier(.2,.68,.19,1)'});
      }
    }), {threshold:.02});
    all('main>.block').forEach(el => appear.observe(el));
  }

  // Never preload personal data: only the seven local, logged-out captures.
  const choices = all('[data-shot]');
  const caption = [
    '课程、节次和晚自习排在同一条时间轴上。',
    '看今天的安排，从常用应用打开校园服务。',
    '单周、双周分开设置，课前检查与上课时间分开看。',
    '登录对应平台，查看包裹或打开身份码。',
    '洗烘、饮水、淋浴、吹风共用一个扫码入口。',
    '按楼栋找空机。查看剩余分钟和预计完成时间，点「关注」订阅本次提醒。',
    '跟随系统或指定浅色、深色，单独切换液态玻璃。',
    '夜间查看时间和教室，课程仍按颜色区分。'
  ];
  const viewer = one('#lightbox');
  const frame = one('#frame');
  const full = one('#enlarged');
  const fullLabel = one('#enlargedTitle');
  let index = 0;
  let lastTrigger;
  const num = n => String(n).padStart(2, '0');
  function showImage(el, item, dir) {
    const changed = el.getAttribute('src') !== item.dataset.shot;
    el.src = item.dataset.shot;
    el.alt = 'SchedR · ' + item.textContent;
    if (!changed || light() || !el.animate) return;
    el.onload = () => {
      el.getAnimations?.().forEach(a => a.cancel());
      el.animate([{opacity:.3,transform:'translateX(' + 12 * dir + 'px) scale(.985)'},{opacity:1,transform:'none'}],
        {duration:260,easing:'cubic-bezier(.18,.68,.25,1)'});
    };
  }
  function select(id, dir = 1) {
    const n = typeof id === 'string' ? choices.findIndex(el => el.dataset.key === id) : id;
    index = (n + choices.length) % choices.length;
    const item = choices[index];
    choices.forEach(el => el.setAttribute('aria-pressed', String(el === item)));
    const count = num(index + 1) + ' / ' + num(choices.length);
    one('#count').textContent = count;
    one('#frame-title').textContent = item.textContent;
    one('#frame-copy').textContent = caption[index];
    showImage(frame, item, dir);
    if (viewer.open) {
      showImage(full, item, dir);
      fullLabel.textContent = count + '　' + item.textContent;
    }
  }
  function openImage(k, trigger) {
    lastTrigger = trigger;
    if (typeof viewer.showModal !== 'function') {
      const item = choices.find(el => el.dataset.key === k) || choices[index];
      location.href = item.dataset.shot;
      return;
    }
    viewer.showModal(); select(k); one('#closeShot').focus();
  }
  choices.forEach((item,i) => item.onclick = () => select(i, i > index ? 1 : -1));
  all('[data-zoom]').forEach(btn => btn.onclick = () => openImage(btn.dataset.zoom, btn));
  all('[data-select]').forEach(a => a.onclick = () => select(a.dataset.select));
  all('#openShot,#zoomBtn').forEach(btn => btn.onclick = () => openImage(index, btn));
  all('[data-step]').forEach(btn => btn.onclick = () => {
    const delta = Number(btn.dataset.step);
    select(index + delta, delta);
  });
  one('#closeShot').onclick = () => viewer.close();
  viewer.onclick = e => { if (e.target === viewer) viewer.close(); };
  viewer.onclose = () => lastTrigger?.focus({preventScroll:true});
  [viewer, one('.viewer')].forEach(el => {
    el.addEventListener('keydown', e => {
      if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
      e.preventDefault();
      const dir = e.key === 'ArrowLeft' ? -1 : 1;
      select(index + dir, dir);
      if (e.target.hasAttribute('data-shot')) choices[index].focus({preventScroll:true});
    });
    let start = null;
    el.addEventListener('touchstart', e => {
      start = e.touches.length === 1 ? e.touches[0] : null;
    }, {passive:true});
    el.addEventListener('touchend', e => {
      if (!start || !e.changedTouches[0] || e.touches.length) return;
      const dx = e.changedTouches[0].clientX - start.clientX;
      const dy = e.changedTouches[0].clientY - start.clientY;
      start = null;
      if (Math.abs(dx) > 46 && Math.abs(dx) > Math.abs(dy) * 1.48) {
        const dir = dx < 0 ? 1 : -1;
        // Cancel only this swipe’s synthesized click; the next tap must work.
        if (e.cancelable) e.preventDefault();
        select(index + dir, dir);
      }
    }, {passive:false});
    el.addEventListener('touchcancel', () => { start = null; }, {passive:true});
  });
  select(0);

  // Treat API responses as data only. All links are built from this repository,
  // a stable numeric tag and an asset name checked against an allow-list.
  const repo = 'moyy001/SchedR';
  const github = 'https://github.com/' + repo;
  const api = 'https://api.github.com/repos/' + repo + '/releases';
  const download = (tag,name) => github + '/releases/download/' + tag + '/' + encodeURIComponent(name);
  const formatSize = n => n < 1024 ? n + ' B' : n < 1048576 ?
    (n / 1024).toFixed(1) + ' KiB' : (n / 1048576).toFixed(1) + ' MiB';
  function normalize(list) {
    if (!Array.isArray(list)) return [];
    const tags = new Set();
    return list.flatMap(r => {
      if (!r || r.prerelease || r.draft || !/^v\d+\.\d+\.\d+$/.test(r.tag_name) ||
          !/^\d{4}-\d\d-\d\d/.test(r.published_at) || !Array.isArray(r.assets) || tags.has(r.tag_name)) return [];
      tags.add(r.tag_name);
      const assets = r.assets.filter(a => a && /^(?:SchedR[\w.-]+\.(?:apk|zip)|SHA256SUMS\.txt|INSTALL\.md)$/.test(a.name) &&
        (!a.state || a.state === 'uploaded') && Number.isSafeInteger(a.size) && a.size > 0);
      const apk = assets.find(a => /arm64-v8a\.apk$/i.test(a.name)) || assets.find(a => /\.apk$/.test(a.name));
      return [{tag:r.tag_name, date:r.published_at.slice(0,10), notes:String(r.body || '').slice(0,24000), apk, assets}];
    });
  }
  const node = (tag,text,cls) => {
    const el = document.createElement(tag);
    if (text) el.textContent = text;
    if (cls) el.className = cls;
    return el;
  };
  const anchor = (label,link) => {
    const a = node('a', label); a.href = link; return a;
  };
  function icon(id) {
    const svg = document.createElementNS('http://www.w3.org/2000/svg','svg');
    const use = document.createElementNS(svg.namespaceURI,'use');
    svg.setAttribute('aria-hidden','true'); use.setAttribute('href','#' + id); svg.append(use);
    return svg;
  }
  function releaseNotes(text) {
    const wrap = node('div','', 'notes');
    let stack;
    let category = '';
    const lines = text.split(/\r?\n/);
    const byType = lines.some(s => /^###\s+.*(新增功能|界面优化|功能改进|问题修复|性能优化|部署与兼容性|重要变更)/.test(s));
    let inside = !byType;
    for (const line of lines) {
      if (/^#{2,3}\s+(?:下载与核验|安装与校验|下载地址|附件)/.test(line)) break;
      const heading = line.match(/^###\s+(.+)/);
      if (heading) {
        inside = true;
        category = heading[1].replace(/^[^A-Za-z\u4E00-\u9FFF]+/u,'');
        wrap.append(node('h4', category, /修复/.test(category) ? 'fix' : /重要/.test(category) ? 'change' : ''));
        stack = null;
        continue;
      }
      if (!inside || !line.trim() || /^(?:#|!\[|\||\*{2}\[|<|\[)/.test(line)) continue;
      const plain = line.replace(/\[([^\]]+)\]\([^)]+\)/g,'$1').replace(/[*_\x60]{1,2}/g,'').trim();
      if (/^[-+] /.test(plain)) {
        if (!stack) { stack = node('ul'); wrap.append(stack); }
        stack.append(node('li',plain.slice(2)));
      } else {
        stack = null;
        wrap.append(node('p',plain));
      }
    }
    if (!wrap.children.length) wrap.append(node('p','详见 GitHub 上的完整发布说明。'));
    return wrap;
  }
  function timeline(list) {
    const el = one('#timeline');
    const open = all('details[open]', el).map(row => row.dataset.tag);
    const fragment = document.createDocumentFragment();
    list.forEach((r,i) => {
      const entry = node('details');
      entry.open = i === 0 || open.includes(r.tag); entry.dataset.tag = r.tag;
      const label = node('summary',r.tag);
      if (!i) label.append(node('span','最新正式版','tag'));
      const date = node('time',r.date); date.dateTime = r.date; label.append(date);
      const actions = node('div','','actions');
      if (r.apk) actions.append(anchor('下载此版本', download(r.tag,r.apk.name)));
      actions.append(anchor('完整发布说明 ↗', github + '/releases/tag/' + r.tag));
      entry.append(label,releaseNotes(r.notes),actions);
      fragment.append(entry);
    });
    el.replaceChildren(fragment);
  }

  const os = navigator.userAgentData?.platform || navigator.userAgent;
  const android = /Android/i.test(os);
  function recommendation() {
    if (!android) return /iPhone|iPad|macOS|Macintosh/i.test(os)
      ? '仅提供 Android 安装包。请在 Android 8.0+ 的 64 位 ARM 手机上打开本页。'
      : '可先下载到电脑，再传到 Android 8.0+ 的 64 位 ARM 手机安装。';
    const version = navigator.userAgent.match(/Android (\d+)/i);
    if (version && Number(version[1]) < 8) return '当前 Android 版本较低。安装需要 Android 8.0 或更新版本。';
    return '推荐 Android 安装包。请确认系统支持 arm64-v8a、Android 8.0 或以上。';
  }
  const copy = one('#copySha');
  let copyTimer;
  copy.onclick = async () => {
    const code = one('#digest');
    if (!/^[a-f0-9]{64}$/.test(code.textContent)) return;
    let ok = false;
    try { await navigator.clipboard.writeText(code.textContent); ok = true; } catch {
      const range = document.createRange(); range.selectNodeContents(code);
      const selection = window.getSelection();
      selection.removeAllRanges(); selection.addRange(range);
      try { ok = document.execCommand('copy'); } catch {}
      if (ok) selection.removeAllRanges();
    }
    one('span',copy).textContent = ok ? '已复制' : '请手动复制';
    clearTimeout(copyTimer);
    copyTimer = setTimeout(() => { one('span',copy).textContent = '复制'; },2500);
  };

  function render(rows, status) {
    const r = rows[0];
    if (!r?.apk) return false;
    const url = download(r.tag,r.apk.name);
    all('[data-apk]').forEach(a => a.href = url);
    all('[data-version]').forEach(s => s.textContent = r.tag + ' · 最新正式版');
    one('#apkLabel').textContent = '下载 APK · ' + formatSize(r.apk.size);
    one('#recommend').textContent = recommendation();
    one('#apkName').textContent = r.apk.name;
    one('#releaseDate').dateTime = r.date;
    one('#releaseDate').textContent = '发布于 ' + r.date;
    const sha = /^sha256:[0-9a-f]{64}$/.test(r.apk.digest || '') ? r.apk.digest.slice(7) : '';
    one('#verify').hidden = !sha;
    one('#digest').textContent = sha;
    const files = one('#files');
    files.replaceChildren();
    for (const a of r.assets.filter(a => a !== r.apk && a.name !== 'INSTALL.md')) {
      const label = /source\.zip$/i.test(a.name) ? '项目源码' :
        /deploy\.zip$/i.test(a.name) ? '网站部署包' :
        /\.apk$/i.test(a.name) ? '其他安装包' : /SUMS/.test(a.name) ? '校验清单' : '压缩包';
      const link = anchor('',download(r.tag,a.name));
      const name = node('span',label);
      name.append(node('small',a.name));
      link.append(icon(/source/i.test(a.name) ? 'code' : 'down'), name, node('small',formatSize(a.size)),icon('next'));
      files.append(link);
    }
    one('#src').href = github + '/tree/' + r.tag;
    one('#sync').textContent = status;
    timeline(rows);
    scroll();
    return true;
  }
  const snapshot = normalize(window.SCHEDR_RELEASES);
  const hasSnapshot = render(snapshot, '正在核对 GitHub Releases…');
  async function refresh() {
    const abort = new AbortController();
    const timer = setTimeout(() => abort.abort(),8000);
    const get = async (suffix) => {
      const r = await fetch(api + suffix, {signal:abort.signal,credentials:'omit',referrerPolicy:'no-referrer'});
      if (!r.ok) throw Error('GitHub Releases ' + r.status);
      return r.json();
    };
    try {
      const [latest,history] = await Promise.all([get('/latest'), get('?per_page=100').catch(() => [])]);
      const rows = normalize([latest, ...(Array.isArray(history) ? history : []), ...(window.SCHEDR_RELEASES || [])]);
      if (!rows.length || rows[0].tag !== latest.tag_name || !render(rows,'版本来源：GitHub Releases · 已同步正式版。'))
        throw Error('Incomplete metadata');
    } catch {
      if (hasSnapshot) {
        const status = one('#sync');
        status.textContent = '暂时无法连接 GitHub API，当前使用部署时的正式版清单。';
        status.append(anchor('前往 Releases 核对最新版本',github + '/releases/latest'));
      }
    } finally { clearTimeout(timer); }
  }
  refresh();
})();
