/* Aggregate snapshots only: UTC cohorts, decimal strings, N/A, no polling. */
(() => {
  'use strict';
  const ops = window.AdminOperations;
  if (!ops || ops.root.dataset.adminOps !== 'statistics') return;
  const $ = selector => ops.root.querySelector(selector);
  const form = $('#statistics-filter'), from = $('#statistics-from'), to = $('#statistics-to');
  const content = $('#statistics-content'), status = $('#statistics-status'), button = $('#statistics-submit');
  const today = new Date(), start = new Date(today); start.setUTCDate(start.getUTCDate() - 29);
  const query = new URLSearchParams(location.search);
  from.value = query.get('from') || start.toISOString().slice(0, 10);
  to.value = query.get('to') || today.toISOString().slice(0, 10);
  let generation = 0;
  const labels = { PROCESSING: 'Đang xử lý', COMPLETED: 'Đã hoàn tất', REJECTED: 'Bị từ chối', UNKNOWN: 'Chưa xác định', PENDING: 'Chờ thanh toán', SUCCEEDED: 'Đã xác nhận thanh toán', FAILED: 'Thất bại', CANCELLED: 'Đã hủy', EXPIRED: 'Hết hạn' };
  function date(value) {
    if (!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value) || value.slice(0,4) < '1000' || value.slice(0,4) > '9998') return null;
    const parsed = new Date(value + 'T00:00:00Z');
    return Number.isFinite(parsed.getTime()) && parsed.toISOString().slice(0,10) === value ? parsed : null;
  }
  function rows(title, items, description) {
    const section = ops.element('section', null, 'ops-panel ops-metric-section');
    section.append(ops.element('h2', title));
    if (description) section.append(ops.element('p', description, 'ops-note'));
    const table = ops.element('table', null, 'ops-metric-table');table.append(ops.element('caption', title, 'sr-only'));
    const tbody = document.createElement('tbody');
    for (const [label,value,suffix = ''] of items) {
      const tr = document.createElement('tr'), th = ops.element('th', label); th.scope = 'row';
      tr.append(th, ops.element('td', ops.decimal(value, suffix))); tbody.append(tr);
    }
    table.append(tbody); section.append(table); return section;
  }
  function snapshot(data) {
    if (!data || data.timezone !== 'UTC' || !date(data.from) || !date(data.to) || !data.orders) throw Error('Chưa xác nhận được cấu trúc số liệu UTC.');
    const fragment = document.createDocumentFragment();
    fragment.append(ops.element('h2', 'Thống kê đơn hàng từ ' + data.from + ' đến ' + data.to + ' · UTC', 'ops-snapshot-range'));
    const cards = ops.element('div', null, 'ops-kpis');
    for (const [label,value,suffix,scope] of [
      ['Đơn tạo trong kỳ',data.orders.orders_created,'','Theo ngày tạo đơn'],
      ['Đơn đã thanh toán',data.orders.confirmed.count,'','Giao dịch xác nhận thành công'],
      ['Doanh thu xác nhận',data.orders.confirmed.amount_vnd,' VND','Gồm đơn READY và ngoại lệ'],
      ['Đơn sẵn sàng giao (READY)',data.orders.ready.count,'','Giá trị: ' + ops.decimal(data.orders.ready.amount_vnd, ' VND')]
    ]) { const card = ops.element('article', null, 'ops-panel ops-kpi'); card.append(ops.element('h3',label),ops.element('strong',ops.decimal(value,suffix)),ops.element('small',scope)); cards.append(card); }
    fragment.append(cards);
    const groups = ops.element('div', null, 'ops-metric-grid');
    groups.append(rows('Trạng thái đơn tạo trong khoảng ngày', Object.entries(data.orders.current_states).map(([key,value]) => [labels[key] || key,value]), 'Trạng thái hiện tại của các đơn được tạo trong khoảng ngày UTC đã chọn.'));
    groups.append(rows('Chi tiết thanh toán trong khoảng ngày', [
      ['Tổng đơn xác nhận',data.orders.confirmed.count],['Tổng doanh thu xác nhận',data.orders.confirmed.amount_vnd,' VND'],
      ['Số đơn sẵn sàng (READY)',data.orders.ready.count],['Giá trị đơn READY',data.orders.ready.amount_vnd,' VND'],
      ['Số đơn ngoại lệ (PAYMENT_EXCEPTION)',data.orders.exceptions.count],['Giá trị đơn ngoại lệ',data.orders.exceptions.amount_vnd,' VND']
    ], 'Tổng xác nhận = READY + PAYMENT_EXCEPTION (tính theo thời điểm xác nhận thanh toán).'));
    fragment.append(groups);
    return fragment;
  }
  const autoCheck = $('#stats-auto-refresh'), refreshBtn = $('#btn-stats-refresh');
  let polling = false;
  async function load(silent = false) {
    if (silent && polling) return;
    const token = ++generation;
    if (!silent) { content.replaceChildren(); }
    $('#statistics-range-error').textContent = '';from.removeAttribute('aria-invalid');to.removeAttribute('aria-invalid');
    const first = date(from.value), last = date(to.value);
    if (!first || !last || last < first || (last - first) / 86400000 >= 366) {
      $('#statistics-range-error').textContent = 'Cần hai ngày UTC hợp lệ, từ trước hoặc bằng đến, tối đa 366 ngày.';
      const field = !first ? from : to;field.setAttribute('aria-invalid','true');field.focus();
      ops.notice('Khoảng ngày chưa hợp lệ; chưa gọi API thống kê.',true,status);button.disabled = false;return;
    }
    const params = new URLSearchParams({ from: from.value, to: to.value });history.replaceState(null,'',location.pathname + '?' + params);
    polling = true;
    if (!silent) { button.disabled = true;content.setAttribute('aria-busy','true');ops.notice('Đang tải thống kê…',false,status); }
    try {
      const data = await ops.request('/api/admin/statistics?' + params);
      if (!ops.active || token !== generation) return;
      const result = snapshot(data);content.replaceChildren(result);
      const timeLabel = new Date().toLocaleTimeString('vi-VN');
      ops.notice(`Đã đồng bộ số liệu real-time lúc ${timeLabel} (UTC: ${data.from} → ${data.to}).`,false,status);
    } catch (error) {
      if (!ops.active || token !== generation) return;
      if (!silent) { content.replaceChildren(); ops.notice(error.message + ' Chưa có kết quả cho khoảng ngày đang yêu cầu.',true,status); }
    } finally {
      polling = false;
      if (token === generation && ops.active) {button.disabled = false;content.removeAttribute('aria-busy');}
    }
  }
  form.addEventListener('submit', event => {event.preventDefault();load(false);window.dispatchEvent(new CustomEvent('admin:stats-refresh'));});
  refreshBtn?.addEventListener('click', () => {load(false);window.dispatchEvent(new CustomEvent('admin:stats-refresh'));});
  setInterval(() => {
    if (ops.active && !document.hidden && autoCheck?.checked) {
      load(true);
      window.dispatchEvent(new CustomEvent('admin:stats-refresh'));
    }
  }, 5000);
  load(false);
})();
