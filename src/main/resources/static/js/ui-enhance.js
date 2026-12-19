(() => {
  'use strict';

  /* 0. Theme Toggle Slider (Light / Dark) */
  const THEME_KEY = 'shop_nosql_theme';
  const rootEl = document.documentElement;
  function applyTheme(theme) {
    const dark = theme === 'dark';
    rootEl.setAttribute('data-theme', dark ? 'dark' : 'light');
    document.querySelectorAll('#theme-toggle-btn').forEach(btn => {
      btn.setAttribute('aria-checked', String(dark));
      btn.setAttribute('title', dark ? 'Đang ở chế độ tối — bấm để chuyển sáng' : 'Đang ở chế độ sáng — bấm để chuyển tối');
      btn.setAttribute('aria-label', dark ? 'Chuyển sang giao diện sáng' : 'Chuyển sang giao diện tối');
      btn.classList.toggle('is-dark', dark);
    });
  }
  const savedTheme = (() => {
    try { return localStorage.getItem(THEME_KEY); } catch { return null; }
  })();
  applyTheme(savedTheme || 'light');

  document.addEventListener('click', ev => {
    const btn = ev.target.closest('#theme-toggle-btn');
    if (!btn) return;
    const next = rootEl.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
    try { localStorage.setItem(THEME_KEY, next); } catch {}
    applyTheme(next);
  });

  /* 1. Custom Web Confirm Modal & Toast Notifications */
  let toastContainer = null;
  function ensureToastContainer() {
    if (toastContainer && toastContainer.isConnected) return toastContainer;
    toastContainer = document.createElement('div');
    toastContainer.className = 'shop-toast-stack';
    toastContainer.setAttribute('aria-live', 'polite');
    document.body.appendChild(toastContainer);
    return toastContainer;
  }

  function showToast(message, tone = 'info') {
    const stack = ensureToastContainer();
    const item = document.createElement('div');
    item.className = 'shop-toast shop-toast-' + tone;
    const icon = document.createElement('span');
    icon.className = 'shop-toast-icon';
    icon.textContent = tone === 'error' ? '!' : tone === 'success' ? '✓' : 'i';
    const text = document.createElement('span');
    text.textContent = String(message || '');
    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'shop-toast-close';
    close.setAttribute('aria-label', 'Đóng thông báo');
    close.textContent = '×';
    close.addEventListener('click', () => item.remove());
    item.append(icon, text, close);
    stack.appendChild(item);
    window.setTimeout(() => {
      item.classList.add('is-leaving');
      window.setTimeout(() => item.remove(), 220);
    }, 4200);
  }

  function showConfirm(opts) {
    const cfg = typeof opts === 'string' ? { message: opts } : (opts || {});
    const title = cfg.title || 'Xác nhận thao tác';
    const message = cfg.message || 'Bạn có chắc chắn muốn thực hiện?';
    const confirmText = cfg.confirmText || 'Đồng ý';
    const cancelText = cfg.cancelText || 'Hủy';
    const tone = cfg.tone || 'danger';

    return new Promise(resolve => {
      const dialog = document.createElement('dialog');
      dialog.className = 'shop-confirm-dialog';

      const card = document.createElement('div');
      card.className = 'shop-confirm-card';

      const head = document.createElement('div');
      head.className = 'shop-confirm-head';
      const badge = document.createElement('span');
      badge.className = 'shop-confirm-icon tone-' + tone;
      badge.innerHTML = tone === 'danger'
        ? '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>'
        : '<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>';
      const h2 = document.createElement('h2');
      h2.textContent = title;
      head.append(badge, h2);

      const body = document.createElement('p');
      body.className = 'shop-confirm-msg';
      body.textContent = message;

      const actions = document.createElement('div');
      actions.className = 'shop-confirm-actions';
      const cancelBtn = document.createElement('button');
      cancelBtn.type = 'button';
      cancelBtn.className = 'button-secondary';
      cancelBtn.textContent = cancelText;
      const okBtn = document.createElement('button');
      okBtn.type = 'button';
      okBtn.className = tone === 'danger' ? 'button-danger-solid' : 'button-primary';
      okBtn.textContent = confirmText;
      actions.append(cancelBtn, okBtn);

      card.append(head, body, actions);
      dialog.appendChild(card);
      document.body.appendChild(dialog);

      let settled = false;
      const finish = value => {
        if (settled) return;
        settled = true;
        if (dialog.open) dialog.close();
        dialog.remove();
        resolve(value);
      };

      cancelBtn.addEventListener('click', () => finish(false));
      okBtn.addEventListener('click', () => finish(true));
      dialog.addEventListener('cancel', ev => { ev.preventDefault(); finish(false); });
      dialog.addEventListener('click', ev => { if (ev.target === dialog) finish(false); });
      dialog.showModal();
      okBtn.focus();
    });
  }

  window.ShopUI = { confirm: showConfirm, toast: showToast };

  /* 2. Header Cart Counter Badge (counts distinct products in cart) */
  const badge = document.getElementById('header-cart-badge');
  function updateBadgeCount(productCount) {
    if (!badge) return;
    const count = Number(productCount || 0);
    if (count > 0) {
      badge.textContent = count > 99 ? '99+' : String(count);
      badge.hidden = false;
      badge.classList.remove('is-pop');
      void badge.offsetWidth;
      badge.classList.add('is-pop');
    } else {
      badge.textContent = '0';
      badge.hidden = true;
    }
  }

  async function refreshCartBadge() {
    if (!badge) return;
    try {
      const res = await fetch('/api/cart', { credentials: 'same-origin', cache: 'no-store', headers: { Accept: 'application/json' } });
      if (!res.ok) return;
      const body = await res.json();
      const items = body?.data?.items || [];
      updateBadgeCount(items.length);
    } catch (_) {}
  }

  if (badge) {
    refreshCartBadge();
    window.addEventListener('cart:updated', ev => {
      if (ev.detail && ev.detail.itemCount !== undefined) updateBadgeCount(ev.detail.itemCount);
      else refreshCartBadge();
    });
  }

  /* 3. Universal Custom Styled Select Dropdowns (including dynamic & dialog selects) */
  function positionFixedMenu(trigger, menu) {
    const rect = trigger.getBoundingClientRect();
    const spaceBelow = window.innerHeight - rect.bottom - 12;
    const spaceAbove = rect.top - 12;
    const menuWidth = Math.min(Math.max(rect.width, 180), window.innerWidth - 24);
    menu.style.position = 'fixed';
    menu.style.right = 'auto';
    menu.style.left = Math.max(8, Math.min(rect.left, window.innerWidth - menuWidth - 8)) + 'px';
    menu.style.width = menuWidth + 'px';
    menu.style.maxWidth = (window.innerWidth - 24) + 'px';
    if (spaceBelow < 200 && spaceAbove > spaceBelow) {
      menu.style.top = 'auto';
      menu.style.bottom = (window.innerHeight - rect.top + 6) + 'px';
      menu.style.maxHeight = Math.min(280, spaceAbove) + 'px';
    } else {
      menu.style.bottom = 'auto';
      menu.style.top = (rect.bottom + 6) + 'px';
      menu.style.maxHeight = Math.min(280, Math.max(140, spaceBelow)) + 'px';
    }
  }

  function enhanceSelect(select) {
    if (!select || select.dataset.enhancedSelect === 'true' || select.hasAttribute('data-native-select')) return;
    if (select.closest('template')) return;
    select.dataset.enhancedSelect = 'true';

    const wrap = document.createElement('div');
    wrap.className = 'custom-select';
    select.parentNode.insertBefore(wrap, select);
    wrap.appendChild(select);
    select.classList.add('native-select-hidden');
    select.tabIndex = -1;

    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.className = 'custom-select-trigger';
    trigger.setAttribute('aria-haspopup', 'listbox');
    trigger.setAttribute('aria-expanded', 'false');
    if (select.id) trigger.setAttribute('data-for', select.id);

    const labelSpan = document.createElement('span');
    labelSpan.className = 'custom-select-value';
    const arrowSpan = document.createElement('span');
    arrowSpan.className = 'custom-select-arrow';
    arrowSpan.setAttribute('aria-hidden', 'true');
    arrowSpan.innerHTML = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg>';
    trigger.append(labelSpan, arrowSpan);

    const menu = document.createElement('div');
    menu.className = 'custom-select-menu';
    menu.setAttribute('role', 'listbox');
    menu.hidden = true;
    wrap.append(trigger, menu);

    function syncFromSelect() {
      const selected = select.options[select.selectedIndex] || select.options[0];
      labelSpan.textContent = selected ? selected.textContent : '';
      trigger.disabled = select.disabled;
      menu.replaceChildren();
      [...select.options].forEach((opt, idx) => {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'custom-select-option';
        btn.setAttribute('role', 'option');
        btn.dataset.value = opt.value;
        btn.dataset.index = String(idx);
        const isSelected = idx === select.selectedIndex;
        btn.setAttribute('aria-selected', String(isSelected));
        if (isSelected) btn.classList.add('is-selected');
        if (opt.disabled) btn.disabled = true;

        const txt = document.createElement('span');
        txt.textContent = opt.textContent;
        const check = document.createElement('span');
        check.className = 'custom-select-check';
        check.setAttribute('aria-hidden', 'true');
        check.textContent = isSelected ? '✓' : '';
        btn.append(txt, check);

        btn.addEventListener('click', () => {
          select.selectedIndex = idx;
          select.value = opt.value;
          closeMenu();
          syncFromSelect();
          select.dispatchEvent(new Event('change', { bubbles: true }));
          trigger.focus();
        });
        menu.appendChild(btn);
      });
    }

    function openMenu() {
      if (trigger.disabled) return;
      document.querySelectorAll('.custom-select.is-open').forEach(other => {
        if (other !== wrap) other._close?.();
      });
      syncFromSelect();
      if (!select.closest('dialog') && menu.parentNode !== document.body) {
        document.body.appendChild(menu);
      }
      menu.hidden = false;
      positionFixedMenu(trigger, menu);
      wrap.classList.add('is-open');
      trigger.setAttribute('aria-expanded', 'true');
      const active = menu.querySelector('.is-selected') || menu.querySelector('.custom-select-option');
      if (active) active.scrollIntoView({ block: 'nearest' });
    }

    function closeMenu() {
      menu.hidden = true;
      wrap.classList.remove('is-open');
      trigger.setAttribute('aria-expanded', 'false');
    }

    wrap._close = closeMenu;
    wrap._menu = menu;
    wrap._reposition = () => { if (!menu.hidden) positionFixedMenu(trigger, menu); };
    trigger.addEventListener('click', ev => {
      ev.stopPropagation();
      if (wrap.classList.contains('is-open')) closeMenu();
      else openMenu();
    });

    trigger.addEventListener('keydown', ev => {
      if (ev.key === 'ArrowDown' || ev.key === 'Enter' || ev.key === ' ') {
        ev.preventDefault();
        openMenu();
        menu.querySelector('.custom-select-option:not(:disabled)')?.focus();
      } else if (ev.key === 'Escape') {
        closeMenu();
      }
    });

    menu.addEventListener('keydown', ev => {
      const items = [...menu.querySelectorAll('.custom-select-option:not(:disabled)')];
      const current = items.indexOf(document.activeElement);
      if (ev.key === 'ArrowDown') { ev.preventDefault(); items[(current + 1) % items.length]?.focus(); }
      else if (ev.key === 'ArrowUp') { ev.preventDefault(); items[(current - 1 + items.length) % items.length]?.focus(); }
      else if (ev.key === 'Escape') { ev.preventDefault(); closeMenu(); trigger.focus(); }
    });

    select.addEventListener('change', syncFromSelect);
    new MutationObserver(syncFromSelect).observe(select, { attributes: true, attributeFilter: ['disabled'], childList: true });
    syncFromSelect();
  }

  /* 4. Custom Styled Vietnamese Date Picker for <input type="date"> */
  const MONTHS_VI = ['Tháng 1', 'Tháng 2', 'Tháng 3', 'Tháng 4', 'Tháng 5', 'Tháng 6', 'Tháng 7', 'Tháng 8', 'Tháng 9', 'Tháng 10', 'Tháng 11', 'Tháng 12'];
  const DAYS_VI = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

  function parseIsoDate(str) {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(str || '')) return null;
    const [y, m, d] = str.split('-').map(Number);
    return { y, m, d };
  }
  function fmtIso(y, m, d) {
    return String(y).padStart(4, '0') + '-' + String(m).padStart(2, '0') + '-' + String(d).padStart(2, '0');
  }
  function fmtDisplay(str) {
    const p = parseIsoDate(str);
    return p ? `${String(p.d).padStart(2, '0')}/${String(p.m).padStart(2, '0')}/${p.y}` : 'Chọn ngày';
  }

  function enhanceDateInput(input) {
    if (!input || input.dataset.enhancedDate === 'true' || input.closest('template')) return;
    input.dataset.enhancedDate = 'true';

    const wrap = document.createElement('div');
    wrap.className = 'custom-datepicker';
    input.parentNode.insertBefore(wrap, input);
    wrap.appendChild(input);
    input.classList.add('native-select-hidden');
    input.tabIndex = -1;

    const trigger = document.createElement('button');
    trigger.type = 'button';
    trigger.className = 'custom-date-trigger';
    const valSpan = document.createElement('span');
    valSpan.className = 'custom-date-value';
    const calIcon = document.createElement('span');
    calIcon.className = 'custom-date-icon';
    calIcon.innerHTML = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect width="18" height="18" x="3" y="4" rx="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/></svg>';
    trigger.append(valSpan, calIcon);

    const popover = document.createElement('div');
    popover.className = 'custom-date-popover';
    popover.hidden = true;
    wrap.append(trigger, popover);

    let viewYear, viewMonth;
    const initParts = parseIsoDate(input.value) || (() => {
      const now = new Date();
      return { y: now.getFullYear(), m: now.getMonth() + 1, d: now.getDate() };
    })();
    viewYear = initParts.y;
    viewMonth = initParts.m;

    function syncLabel() {
      valSpan.textContent = fmtDisplay(input.value);
      trigger.disabled = input.disabled;
    }

    function renderCalendar() {
      popover.replaceChildren();
      const head = document.createElement('div');
      head.className = 'cdp-head';
      const prevBtn = document.createElement('button');
      prevBtn.type = 'button';
      prevBtn.className = 'cdp-nav';
      prevBtn.setAttribute('aria-label', 'Tháng trước');
      prevBtn.textContent = '‹';
      prevBtn.addEventListener('click', ev => {
        ev.stopPropagation();
        viewMonth--;
        if (viewMonth < 1) { viewMonth = 12; viewYear--; }
        renderCalendar();
      });

      const title = document.createElement('strong');
      title.textContent = `${MONTHS_VI[viewMonth - 1]}, ${viewYear}`;

      const nextBtn = document.createElement('button');
      nextBtn.type = 'button';
      nextBtn.className = 'cdp-nav';
      nextBtn.setAttribute('aria-label', 'Tháng sau');
      nextBtn.textContent = '›';
      nextBtn.addEventListener('click', ev => {
        ev.stopPropagation();
        viewMonth++;
        if (viewMonth > 12) { viewMonth = 1; viewYear++; }
        renderCalendar();
      });
      head.append(prevBtn, title, nextBtn);

      const grid = document.createElement('div');
      grid.className = 'cdp-grid';
      for (const dName of DAYS_VI) {
        const wd = document.createElement('span');
        wd.className = 'cdp-wd';
        wd.textContent = dName;
        grid.appendChild(wd);
      }

      const firstDow = (new Date(Date.UTC(viewYear, viewMonth - 1, 1)).getUTCDay() + 6) % 7;
      const daysInMonth = new Date(Date.UTC(viewYear, viewMonth, 0)).getUTCDate();
      const selected = parseIsoDate(input.value);
      const todayDate = new Date();
      const todayIso = fmtIso(todayDate.getUTCFullYear(), todayDate.getUTCMonth() + 1, todayDate.getUTCDate());

      for (let i = 0; i < firstDow; i++) {
        grid.appendChild(document.createElement('span'));
      }
      for (let day = 1; day <= daysInMonth; day++) {
        const iso = fmtIso(viewYear, viewMonth, day);
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'cdp-day';
        btn.textContent = String(day);
        if (selected && selected.y === viewYear && selected.m === viewMonth && selected.d === day) btn.classList.add('is-selected');
        if (iso === todayIso) btn.classList.add('is-today');
        if ((input.min && iso < input.min) || (input.max && iso > input.max)) btn.disabled = true;
        btn.addEventListener('click', ev => {
          ev.stopPropagation();
          input.value = iso;
          syncLabel();
          closePop();
          input.dispatchEvent(new Event('change', { bubbles: true }));
          input.dispatchEvent(new Event('input', { bubbles: true }));
        });
        grid.appendChild(btn);
      }

      const foot = document.createElement('div');
      foot.className = 'cdp-foot';
      const todayBtn = document.createElement('button');
      todayBtn.type = 'button';
      todayBtn.className = 'cdp-foot-btn';
      todayBtn.textContent = 'Hôm nay';
      todayBtn.addEventListener('click', ev => {
        ev.stopPropagation();
        input.value = todayIso;
        const p = parseIsoDate(todayIso);
        viewYear = p.y; viewMonth = p.m;
        syncLabel();
        closePop();
        input.dispatchEvent(new Event('change', { bubbles: true }));
      });
      const closeBtn = document.createElement('button');
      closeBtn.type = 'button';
      closeBtn.className = 'cdp-foot-btn';
      closeBtn.textContent = 'Đóng';
      closeBtn.addEventListener('click', ev => { ev.stopPropagation(); closePop(); });
      foot.append(todayBtn, closeBtn);

      popover.append(head, grid, foot);
    }

    function openPop() {
      if (trigger.disabled) return;
      document.querySelectorAll('.custom-datepicker.is-open').forEach(o => { if (o !== wrap) o._close?.(); });
      document.querySelectorAll('.custom-select.is-open').forEach(o => o._close?.());
      const p = parseIsoDate(input.value);
      if (p) { viewYear = p.y; viewMonth = p.m; }
      renderCalendar();
      if (!input.closest('dialog') && popover.parentNode !== document.body) {
        document.body.appendChild(popover);
      }
      popover.hidden = false;
      const rect = trigger.getBoundingClientRect();
      popover.style.position = 'fixed';
      popover.style.top = Math.min(rect.bottom + 6, window.innerHeight - 330) + 'px';
      popover.style.left = Math.max(8, Math.min(rect.left, window.innerWidth - 296)) + 'px';
      wrap.classList.add('is-open');
    }

    function closePop() {
      popover.hidden = true;
      wrap.classList.remove('is-open');
    }

    wrap._close = closePop;
    wrap._popover = popover;
    trigger.addEventListener('click', ev => {
      ev.stopPropagation();
      if (wrap.classList.contains('is-open')) closePop();
      else openPop();
    });
    input.addEventListener('change', syncLabel);
    new MutationObserver(syncLabel).observe(input, { attributes: true, attributeFilter: ['disabled', 'value'] });
    // Poll briefly in case JS sets input.value directly (e.g. statistics.js)
    window.setTimeout(syncLabel, 60);
    syncLabel();
  }

  function scanEnhancements(root = document) {
    root.querySelectorAll('select').forEach(enhanceSelect);
    root.querySelectorAll('input[type="date"]').forEach(enhanceDateInput);
  }
  scanEnhancements(document);

  new MutationObserver(mutations => {
    for (const m of mutations) {
      for (const node of m.removedNodes) {
        if (node.nodeType !== 1) continue;
        if (node.matches?.('.custom-select')) node._menu?.remove();
        else node.querySelectorAll?.('.custom-select').forEach(w => w._menu?.remove());
        if (node.matches?.('.custom-datepicker')) node._popover?.remove();
        else node.querySelectorAll?.('.custom-datepicker').forEach(w => w._popover?.remove());
      }
      for (const node of m.addedNodes) {
        if (node.nodeType !== 1) continue;
        if (node.matches('select')) enhanceSelect(node);
        else if (node.matches('input[type="date"]')) enhanceDateInput(node);
        else scanEnhancements(node);
      }
    }
  }).observe(document.body, { childList: true, subtree: true });

  document.addEventListener('click', ev => {
    document.querySelectorAll('.custom-select.is-open').forEach(wrap => {
      if (!wrap.contains(ev.target) && !wrap._menu?.contains(ev.target)) wrap._close?.();
    });
    document.querySelectorAll('.custom-datepicker.is-open').forEach(wrap => {
      if (!wrap.contains(ev.target) && !wrap._popover?.contains(ev.target)) wrap._close?.();
    });
    document.querySelectorAll('details.account-menu[open]').forEach(menu => {
      if (!menu.contains(ev.target)) menu.open = false;
    });
  });

  window.addEventListener('resize', () => {
    document.querySelectorAll('.custom-select.is-open').forEach(w => w._reposition?.());
    document.querySelectorAll('.custom-datepicker.is-open').forEach(w => w._close?.());
  });

  /* 5. Password Show/Hide Toggle */
  document.querySelectorAll('.auth-field input[type="password"]').forEach(input => {
    const wrapper = document.createElement('div');
    wrapper.className = 'password-input-wrap';
    input.parentNode.insertBefore(wrapper, input);
    wrapper.appendChild(input);

    const toggle = document.createElement('button');
    toggle.type = 'button';
    toggle.className = 'password-toggle-btn';
    toggle.setAttribute('aria-label', 'Hiện mật khẩu');
    toggle.setAttribute('aria-pressed', 'false');
    toggle.innerHTML = '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M2 12s3-7 10-7 10 7 10 7-3 7-10 7-10-7-10-7Z"/><circle cx="12" cy="12" r="3"/></svg>';
    toggle.addEventListener('click', () => {
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      toggle.setAttribute('aria-pressed', String(show));
      toggle.setAttribute('aria-label', show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
      toggle.classList.toggle('is-visible', show);
    });
    wrapper.appendChild(toggle);
  });

  /* 6. Collapsible Product Description */
  const descBody = document.getElementById('detail-desc-body');
  const descToggle = document.getElementById('detail-desc-toggle');
  if (descBody && descToggle) {
    if (descBody.scrollHeight <= 170) {
      descBody.classList.remove('is-collapsed');
      descToggle.hidden = true;
    } else {
      descToggle.hidden = false;
    }
    descToggle.addEventListener('click', () => {
      const collapsed = descBody.classList.toggle('is-collapsed');
      descToggle.setAttribute('aria-expanded', String(!collapsed));
      const label = descToggle.querySelector('.desc-toggle-label');
      if (label) label.textContent = collapsed ? 'Xem thêm mô tả chi tiết' : 'Thu gọn mô tả';
    });
  }

  /* 7. Clean trailing decimal zeroes on admin USD prices */
  document.querySelectorAll('.catalog-money').forEach(node => {
    const raw = node.textContent.trim();
    const m = raw.match(/^(\d+)\.(\d+?)(0+)\s+USD$/);
    if (m) node.textContent = (m[2] ? `${m[1]}.${m[2]}` : m[1]) + ' USD';
    else {
      const mZero = raw.match(/^(\d+)\.0+\s+USD$/);
      if (mZero) node.textContent = mZero[1] + ' USD';
    }
  });

  /* 8. Clear stale browser-autofilled credentials on login page after logout */
  const loginForm = document.querySelector('[data-auth-login-form]');
  if (loginForm) {
    const authCard = loginForm.closest('[data-logout-clean]');
    const isLogout = authCard?.dataset.logoutClean === 'true' || new URLSearchParams(location.search).has('logout');
    const fields = [...loginForm.querySelectorAll('input[type="email"], input[type="password"], input[name="email"], input[name="password"]')];
    fields.forEach(inp => {
      const mark = () => { inp.dataset.userTyped = '1'; };
      inp.addEventListener('input', mark);
      inp.addEventListener('keydown', mark);
    });
    function wipeUntouched() {
      fields.forEach(inp => {
        if (!inp.dataset.userTyped) inp.value = '';
      });
    }
    if (isLogout) {
      wipeUntouched();
      setTimeout(wipeUntouched, 80);
      setTimeout(wipeUntouched, 280);
    }
    window.addEventListener('pageshow', () => {
      if (isLogout || performance?.getEntriesByType?.('navigation')?.[0]?.type === 'back_forward') {
        fields.forEach(inp => delete inp.dataset.userTyped);
        wipeUntouched();
      }
    });
  }
})();
