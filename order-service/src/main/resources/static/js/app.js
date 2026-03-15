(function () {
  const API = { base: '' };

  function get(path) {
    return fetch(API.base + path).then((r) => {
      if (!r.ok) throw new Error(r.statusText);
      return r.json();
    });
  }

  function showView(id) {
    document.querySelectorAll('.view').forEach((v) => v.classList.remove('active'));
    document.querySelectorAll('.nav-btn').forEach((b) => b.classList.remove('active'));
    const view = document.getElementById('view-' + id);
    const btn = document.querySelector('.nav-btn[data-view="' + id + '"]');
    if (view) view.classList.add('active');
    if (btn) btn.classList.add('active');
    if (id === 'overview') loadOverview();
    if (id === 'orders') loadOrders();
    if (id === 'ai') loadAiPanel();
  }

  function loadOverview() {
    get('/orders/stats')
      .then((s) => {
        document.getElementById('stat-total').textContent = s.totalOrders;
        document.getElementById('stat-pending').textContent = s.pending;
        document.getElementById('stat-confirmed').textContent = s.confirmed;
        document.getElementById('stat-cancelled').textContent = s.cancelled;
      })
      .catch(() => {
        document.getElementById('stat-total').textContent = '—';
        document.getElementById('stat-pending').textContent = '—';
        document.getElementById('stat-confirmed').textContent = '—';
        document.getElementById('stat-cancelled').textContent = '—';
      });

    get('/ai/insights')
      .then((d) => {
        document.getElementById('insight-summary').textContent = d.summary || 'No orders yet.';
      })
      .catch(() => {
        document.getElementById('insight-summary').textContent = 'Unable to load insights.';
      });

    get('/ai/demand-prediction')
      .then((days) => {
        const el = document.getElementById('demand-chart');
        el.innerHTML = '';
        const max = Math.max(1, ...days.map((d) => d.predictedOrders));
        days.forEach((d) => {
          const wrap = document.createElement('div');
          wrap.className = 'demand-bar-wrap';
          const bar = document.createElement('div');
          bar.className = 'demand-bar';
          bar.style.height = (d.predictedOrders / max) * 120 + 'px';
          const label = document.createElement('span');
          label.textContent = d.date.slice(5);
          const val = document.createElement('span');
          val.textContent = d.predictedOrders;
          wrap.appendChild(bar);
          wrap.appendChild(val);
          wrap.appendChild(label);
          el.appendChild(wrap);
        });
      })
      .catch(() => {
        document.getElementById('demand-chart').innerHTML =
          '<p class="empty-state">No forecast data.</p>';
      });
  }

  function loadOrders() {
    const q = document.getElementById('search-orders').value;
    const url = q ? '/ai/search?q=' + encodeURIComponent(q) + '&limit=50' : '/orders?size=50';
    get(url)
      .then((orders) => {
        const list = document.getElementById('orders-list');
        if (!orders.length) {
          list.innerHTML = '<p class="empty-state">No orders found.</p>';
          return;
        }
        list.innerHTML = orders
          .map(
            (o) =>
              '<div class="order-row">' +
              '<div><span class="order-id">' +
              o.id +
              '</span><br>' +
              (o.tenantId || '') +
              '</div>' +
              '<div>' +
              (o.totalAmount != null ? o.totalAmount + ' ' + (o.currency || '') : '') +
              '</div>' +
              '<span class="order-status ' + (o.status || '').toLowerCase() + '">' +
              (o.status || '') +
              '</span>' +
              '</div>'
          )
          .join('');
      })
      .catch(() => {
        document.getElementById('orders-list').innerHTML =
          '<p class="error-state">Failed to load orders.</p>';
      });
  }

  function loadAiPanel() {
    get('/ai/recommendations?limit=8')
      .then((recs) => {
        const el = document.getElementById('ai-recommendations');
        el.innerHTML = recs
          .map(
            (r) =>
              '<li><strong>' + r.sku + '</strong> — ' + r.reason + ' (score: ' + r.score + ')</li>'
          )
          .join('') || '<li class="empty-state">No recommendations yet.</li>';
      })
      .catch(() => {
        document.getElementById('ai-recommendations').innerHTML =
          '<li class="error-state">Failed to load.</li>';
      });

    get('/ai/anomalies?limit=10')
      .then((anomalies) => {
        const el = document.getElementById('ai-anomalies');
        el.innerHTML = anomalies
          .map(
            (a) =>
              '<li>' +
              a.type +
              ': ' +
              a.description +
              ' (order ' +
              (a.orderId || '').slice(0, 8) +
              '…)</li>'
          )
          .join('') || '<li class="empty-state">No anomalies detected.</li>';
      })
      .catch(() => {
        document.getElementById('ai-anomalies').innerHTML =
          '<li class="error-state">Failed to load.</li>';
      });

    const resultsEl = document.getElementById('ai-search-results');
    const searchInput = document.getElementById('ai-search');
    let searchTimeout;
    searchInput.oninput = function () {
      clearTimeout(searchTimeout);
      const q = searchInput.value.trim();
      if (!q) {
        resultsEl.innerHTML = '';
        return;
      }
      searchTimeout = setTimeout(() => {
        get('/ai/search?q=' + encodeURIComponent(q) + '&limit=10')
          .then((orders) => {
            if (!orders.length) {
              resultsEl.innerHTML = '<p class="empty-state">No matches.</p>';
              return;
            }
            resultsEl.innerHTML = orders
              .map(
                (o) =>
                  '<div class="order-row">' +
                  '<div><span class="order-id">' +
                  o.id +
                  '</span> ' +
                  o.tenantId +
                  '</div>' +
                  '<div>' +
                  o.totalAmount +
                  ' ' +
                  o.currency +
                  '</div>' +
                  '<span class="order-status ' +
                  (o.status || '').toLowerCase() +
                  '">' +
                  o.status +
                  '</span>' +
                  '</div>'
              )
              .join('');
          })
          .catch(() => {
            resultsEl.innerHTML = '<p class="error-state">Search failed.</p>';
          });
      }, 300);
    };
  }

  document.querySelectorAll('.nav-btn').forEach((btn) => {
    btn.addEventListener('click', () => showView(btn.dataset.view));
  });

  document.getElementById('btn-refresh-orders').addEventListener('click', loadOrders);

  showView('overview');
})();
