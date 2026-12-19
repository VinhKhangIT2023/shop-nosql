/* Frontend integrations for Elasticsearch Suggest, MongoDB Reviews & Q&A, and NoSQL Admin Dashboard. */
(() => {
  'use strict';

  function getCsrf() {
    const meta = document.querySelector('meta[name="purchase-csrf"]');
    if (meta && meta.content) {
      return { header: meta.dataset.header || 'X-CSRF-TOKEN', token: meta.content };
    }
    const input = document.querySelector('input[name="_csrf"]');
    return input ? { header: 'X-CSRF-TOKEN', token: input.value } : null;
  }

  function el(tag, text, className) {
    const node = document.createElement(tag);
    if (text != null) node.textContent = String(text);
    if (className) node.className = className;
    return node;
  }

  async function apiFetch(url, options = {}) {
    const headers = { ...(options.headers || {}) };
    if (options.method && options.method !== 'GET') {
      const csrf = getCsrf();
      if (csrf) headers[csrf.header] = csrf.token;
    }
    const res = await fetch(url, { credentials: 'same-origin', ...options, headers });
    const body = await res.json().catch(() => ({}));
    if (!res.ok || body.ok === false) {
      const msg = body?.error?.message || body?.message || ('Lỗi ' + res.status);
      throw new Error(msg);
    }
    return body.data;
  }

  /* 1. Elasticsearch Autocomplete on Header Search (#site-search) */
  const siteSearch = document.getElementById('site-search');
  if (siteSearch && siteSearch.form) {
    siteSearch.form.style.position = 'relative';
    const box = el('div', null, 'search-suggest-box');
    box.hidden = true;
    siteSearch.form.appendChild(box);

    let timer = null;
    siteSearch.addEventListener('input', () => {
      clearTimeout(timer);
      const q = siteSearch.value.trim();
      if (q.length < 2) {
        box.hidden = true;
        box.replaceChildren();
        return;
      }
      timer = setTimeout(async () => {
        try {
          const items = await apiFetch('/api/search/suggest?q=' + encodeURIComponent(q));
          box.replaceChildren();
          if (!items || items.length === 0) {
            box.hidden = true;
            return;
          }
          for (const item of items) {
            const link = el('a', null, 'suggest-item');
            link.href = '/products/' + encodeURIComponent(item.productId);
            link.append(el('span', item.title, 'suggest-title'));
            const metaText = [item.brand, item.priceVnd ? item.priceVnd + ' VND' : ''].filter(Boolean).join(' · ');
            if (metaText) link.append(el('small', metaText, 'suggest-meta'));
            box.appendChild(link);
          }
          box.hidden = false;
        } catch {
          box.hidden = true;
        }
      }, 220);
    });

    document.addEventListener('click', ev => {
      if (!siteSearch.form.contains(ev.target)) box.hidden = true;
    });
  }

  /* 2. MongoDB Product Reviews & Q&A on Product Detail */
  const reviewsSection = document.getElementById('nosql-reviews-section');
  if (reviewsSection) {
    const productId = reviewsSection.dataset.productId;
    const authenticated = reviewsSection.dataset.authenticated === 'true';
    const isAdmin = reviewsSection.dataset.isAdmin === 'true';
    const summaryEl = document.getElementById('reviews-summary');
    const listEl = document.getElementById('reviews-list');
    const ratingFilter = document.getElementById('review-filter-rating');
    const sortSelect = document.getElementById('review-sort');
    const verifiedCheck = document.getElementById('review-verified-only');

    function renderSummary(summary) {
      summaryEl.replaceChildren();
      const scoreBox = el('div', null, 'summary-score');
      scoreBox.append(el('strong', summary.averageRating ? summary.averageRating.toFixed(1) : '0.0'));
      scoreBox.append(el('span', '/ 5.0 · ' + summary.totalReviews + ' đánh giá'));
      summaryEl.appendChild(scoreBox);

      const bars = el('div', null, 'rating-bars');
      const total = Math.max(1, summary.totalReviews || 0);
      for (let star = 5; star >= 1; star--) {
        const count = (summary.distribution && summary.distribution[star]) || 0;
        const row = el('div', null, 'rating-bar-row');
        row.append(el('span', star + ' ★'));
        const track = el('div', null, 'rating-bar-track');
        const fill = el('div', null, 'rating-bar-fill');
        fill.style.width = Math.round((count * 100) / total) + '%';
        track.appendChild(fill);
        row.append(track, el('span', String(count)));
        bars.appendChild(row);
      }
      summaryEl.appendChild(bars);
    }

    async function loadReviews() {
      try {
        const params = new URLSearchParams();
        if (ratingFilter.value) params.set('rating', ratingFilter.value);
        if (verifiedCheck.checked) params.set('verified', 'true');
        params.set('sort', sortSelect.value);
        const data = await apiFetch('/api/reviews/' + encodeURIComponent(productId) + '?' + params);
        renderSummary(data.summary);
        listEl.replaceChildren();
        if (!data.items || data.items.length === 0) {
          listEl.appendChild(el('p', 'Chưa có đánh giá phù hợp bộ lọc.', 'empty-state'));
          return;
        }
        for (const r of data.items) {
          const card = el('article', null, 'review-card');
          const head = el('div', null, 'review-head');
          head.append(el('strong', '★'.repeat(r.rating) + '☆'.repeat(5 - r.rating) + ' · ' + r.title));
          const meta = el('small', r.authorName + (r.verifiedPurchase ? ' · Đã mua hàng' : '') + ' · ' + new Date(r.createdAt).toLocaleDateString('vi-VN'));
          head.appendChild(meta);
          card.appendChild(head);
          card.appendChild(el('p', r.comment, 'review-comment'));
          if (r.pros && r.pros.length) card.appendChild(el('p', 'Ưu điểm: ' + r.pros.join(', '), 'review-pros'));
          if (r.cons && r.cons.length) card.appendChild(el('p', 'Nhược điểm: ' + r.cons.join(', '), 'review-cons'));
          if (r.imageUrls && r.imageUrls.length) {
            const imgs = el('div', null, 'review-images');
            for (const u of r.imageUrls) {
              const img = document.createElement('img');
              img.src = u;
              img.alt = 'Ảnh đánh giá';
              img.referrerPolicy = 'no-referrer';
              imgs.appendChild(img);
            }
            card.appendChild(imgs);
          }
          const actions = el('div', null, 'review-actions');
          const helpfulBtn = el('button', 'Hữu ích (' + (r.helpfulCount || 0) + ')', 'button-secondary');
          helpfulBtn.type = 'button';
          helpfulBtn.disabled = !authenticated;
          helpfulBtn.addEventListener('click', async () => {
            try {
              await apiFetch('/api/reviews/' + encodeURIComponent(r.id) + '/helpful', { method: 'POST' });
              loadReviews();
            } catch (e) { window.ShopUI ? window.ShopUI.toast(e.message, 'error') : alert(e.message); }
          });
          actions.appendChild(helpfulBtn);
          if (isAdmin) {
            const delBtn = el('button', 'Xóa', 'button-danger');
            delBtn.type = 'button';
            delBtn.addEventListener('click', async () => {
              const ok = window.ShopUI ? await window.ShopUI.confirm({ title: 'Xóa đánh giá', message: 'Bạn có chắc chắn muốn xóa đánh giá này?', confirmText: 'Xóa', cancelText: 'Hủy', tone: 'danger' }) : confirm('Xóa đánh giá này?');
              if (!ok) return;
              try {
                await apiFetch('/api/reviews/' + encodeURIComponent(r.id), { method: 'DELETE' });
                window.ShopUI?.toast('Đã xóa đánh giá.', 'success');
                loadReviews();
              } catch (e) { window.ShopUI ? window.ShopUI.toast(e.message, 'error') : alert(e.message); }
            });
            actions.appendChild(delBtn);
          }
          card.appendChild(actions);
          listEl.appendChild(card);
        }
      } catch (e) {
        summaryEl.textContent = 'Không tải được đánh giá: ' + e.message;
      }
    }

    ratingFilter.addEventListener('change', loadReviews);
    sortSelect.addEventListener('change', loadReviews);
    verifiedCheck.addEventListener('change', loadReviews);
    loadReviews();

    const createForm = document.getElementById('review-create-form');
    if (createForm) {
      const statusEl = document.getElementById('review-form-status');
      const fileInput = document.getElementById('review-image-files');
      const previewWrap = document.getElementById('review-upload-previews');
      if (fileInput && previewWrap) {
        fileInput.addEventListener('change', () => {
          previewWrap.replaceChildren();
          const files = [...(fileInput.files || [])].slice(0, 4);
          previewWrap.hidden = files.length === 0;
          for (const f of files) {
            const box = el('div', null, 'review-preview-thumb');
            const img = document.createElement('img');
            img.alt = f.name;
            img.src = URL.createObjectURL(f);
            img.onload = () => URL.revokeObjectURL(img.src);
            box.appendChild(img);
            previewWrap.appendChild(box);
          }
        });
      }

      createForm.addEventListener('submit', async ev => {
        ev.preventDefault();
        statusEl.textContent = 'Đang xử lý ảnh và lưu đánh giá vào MongoDB…';
        const fd = new FormData(createForm);
        const splitList = v => String(v || '').split(',').map(s => s.trim()).filter(Boolean);
        const uploadedUrls = [];
        try {
          const files = fileInput ? [...(fileInput.files || [])].slice(0, 4) : [];
          for (const f of files) {
            const up = new FormData();
            up.append('file', f);
            const res = await apiFetch('/api/reviews/images', { method: 'POST', body: up });
            if (res && res.url) uploadedUrls.push(res.url);
          }
          const img = String(fd.get('imageUrl') || '').trim();
          if (img) uploadedUrls.push(img);

          await apiFetch('/api/reviews/' + encodeURIComponent(productId), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              rating: Number(fd.get('rating')),
              title: fd.get('title'),
              comment: fd.get('comment'),
              pros: splitList(fd.get('pros')),
              cons: splitList(fd.get('cons')),
              tags: [],
              imageUrls: uploadedUrls.slice(0, 4)
            })
          });
          createForm.reset();
          if (previewWrap) { previewWrap.replaceChildren(); previewWrap.hidden = true; }
          statusEl.textContent = 'Đã gửi đánh giá thành công!';
          window.ShopUI?.toast('Đã gửi đánh giá thành công!', 'success');
          loadReviews();
        } catch (e) {
          statusEl.textContent = 'Lỗi: ' + e.message;
          window.ShopUI?.toast(e.message, 'error');
        }
      });
    }
  }

  /* 3. MongoDB Embedded Q&A */
  const qaSection = document.getElementById('nosql-qa-section');
  if (qaSection) {
    const productId = qaSection.dataset.productId;
    const authenticated = qaSection.dataset.authenticated === 'true';
    const qaList = document.getElementById('qa-list');

    async function loadQuestions() {
      try {
        const items = await apiFetch('/api/questions/' + encodeURIComponent(productId));
        qaList.replaceChildren();
        if (!items || items.length === 0) {
          qaList.appendChild(el('p', 'Chưa có câu hỏi nào cho sản phẩm này.', 'empty-state'));
          return;
        }
        for (const q of items) {
          const card = el('article', null, 'qa-card');
          card.append(el('p', 'Hỏi (' + q.authorName + '): ' + q.question, 'qa-question'));
          if (q.answers && q.answers.length) {
            const ansWrap = el('div', null, 'qa-answers');
            for (const a of q.answers) {
              const badge = a.role === 'ADMIN' ? ' [Shop]' : '';
              ansWrap.appendChild(el('p', 'Trả lời (' + a.authorName + badge + '): ' + a.content, 'qa-answer'));
            }
            card.appendChild(ansWrap);
          }
          if (authenticated) {
            const ansForm = el('form', null, 'qa-reply-form');
            const input = document.createElement('input');
            input.type = 'text';
            input.placeholder = 'Trả lời câu hỏi này…';
            input.required = true;
            const btn = el('button', 'Trả lời', 'button-secondary');
            btn.type = 'submit';
            ansForm.append(input, btn);
            ansForm.addEventListener('submit', async ev => {
              ev.preventDefault();
              try {
                await apiFetch('/api/questions/' + encodeURIComponent(q.id) + '/answers', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json' },
                  body: JSON.stringify({ content: input.value })
                });
                loadQuestions();
              } catch (e) { window.ShopUI ? window.ShopUI.toast(e.message, 'error') : alert(e.message); }
            });
            card.appendChild(ansForm);
          }
          qaList.appendChild(card);
        }
      } catch (e) {
        qaList.textContent = 'Không tải được hỏi đáp: ' + e.message;
      }
    }
    loadQuestions();

    const qaForm = document.getElementById('qa-create-form');
    if (qaForm) {
      const qaStatus = document.getElementById('qa-form-status');
      qaForm.addEventListener('submit', async ev => {
        ev.preventDefault();
        qaStatus.textContent = 'Đang gửi câu hỏi…';
        const fd = new FormData(qaForm);
        try {
          await apiFetch('/api/questions/' + encodeURIComponent(productId), {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ question: fd.get('question') })
          });
          qaForm.reset();
          qaStatus.textContent = 'Đã gửi câu hỏi!';
          loadQuestions();
        } catch (e) {
          qaStatus.textContent = 'Lỗi: ' + e.message;
        }
      });
    }
  }

  /* 4. Admin NoSQL Dashboard */
  const adminDash = document.getElementById('nosql-admin-dashboard');
  if (adminDash) {
    const cardsEl = document.getElementById('nosql-admin-cards');
    const statusEl = document.getElementById('nosql-admin-status');
    const reindexBtn = document.getElementById('btn-es-reindex');
    const promoBtn = document.getElementById('btn-redis-promo');

    function statCard(title, rows) {
      const box = el('section', null, 'ops-panel ops-metric-section');
      box.appendChild(el('h3', title));
      const tbl = el('table', null, 'ops-metric-table');
      const tbody = document.createElement('tbody');
      for (const [k, v] of rows) {
        const tr = document.createElement('tr');
        const th = el('th', k); th.scope = 'row';
        tr.append(th, el('td', String(v ?? 'N/A')));
        tbody.appendChild(tr);
      }
      tbl.appendChild(tbody);
      box.appendChild(tbl);
      return box;
    }

    async function loadNoSqlStats() {
      try {
        const d = await apiFetch('/api/admin/nosql/stats');
        cardsEl.replaceChildren(
          statCard('MySQL (RDBMS Core)', [
            ['Sản phẩm đang bán', d.mysql?.products],
            ['Danh mục hoạt động', d.mysql?.categories],
            ['Tài khoản', d.mysql?.accounts],
            ['Đơn hàng', d.mysql?.orders]
          ]),
          statCard('MongoDB (Document Store)', [
            ['Kết nối', d.mongodb?.connected ? 'ONLINE' : 'OFFLINE'],
            ['Đánh giá (product_reviews)', d.mongodb?.totalReviews ?? 0],
            ['Thông số mở rộng (product_specs)', d.mongodb?.totalSpecs ?? 0],
            ['Điểm sao trung bình', (d.mongodb?.overallAverageRating ?? 0) + ' ★']
          ]),
          statCard('Redis (Key-Value Store)', [
            ['Kết nối', d.redis?.connected ? 'ONLINE' : 'OFFLINE'],
            ['Tổng số key', d.redis?.totalKeys],
            ['Cache Hits / Misses', (d.redis?.cacheHits || 0) + ' / ' + (d.redis?.cacheMisses || 0)],
            ['ZSET Top Xem / Top Bán', (d.redis?.viewLeaderboardSize || 0) + ' / ' + (d.redis?.soldLeaderboardSize || 0)]
          ]),
          statCard('Elasticsearch (Search Engine)', [
            ['Kết nối', d.elasticsearch?.connected ? 'ONLINE' : 'OFFLINE'],
            ['Cluster Status', d.elasticsearch?.clusterStatus],
            ['Số sản phẩm đã index', d.elasticsearch?.indexedDocs]
          ])
        );
      } catch (e) {
        cardsEl.textContent = 'Không tải được thống kê NoSQL: ' + e.message;
      }
    }

    loadNoSqlStats();
    window.addEventListener('admin:stats-refresh', () => loadNoSqlStats());

    reindexBtn?.addEventListener('click', async () => {
      statusEl.textContent = 'Đang đồng bộ toàn bộ sản phẩm từ MySQL sang Elasticsearch…';
      try {
        const res = await apiFetch('/api/admin/nosql/reindex', { method: 'POST' });
        statusEl.textContent = 'Đã index ' + res.indexed_docs + ' sản phẩm vào Elasticsearch và làm mới Redis Cache.';
        loadNoSqlStats();
      } catch (e) {
        statusEl.textContent = 'Lỗi đồng bộ: ' + e.message;
      }
    });

    promoBtn?.addEventListener('click', async () => {
      statusEl.textContent = 'Đang tạo mã TTL trên Redis…';
      try {
        const res = await apiFetch('/api/admin/nosql/promo', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ code: 'NOSQL2026', ttl_minutes: 30 })
        });
        statusEl.textContent = 'Đã lưu key promo:flash:' + res.code + ' trên Redis (TTL: ' + res.ttl_seconds + 's).';
        loadNoSqlStats();
      } catch (e) {
        statusEl.textContent = 'Lỗi Redis: ' + e.message;
      }
    });
  }
})();
