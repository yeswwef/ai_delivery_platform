(() => {
  const $ = (s, el = document) => el.querySelector(s);
  const esc = v => String(v == null ? '' : v).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const money = v => '¥' + Number(v || 0).toFixed(2);
  const pad = n => String(n == null ? 0 : n).padStart(2, '0');
  const fmt = v => {
    if (!v) return '-';
    if (Array.isArray(v)) {
      const [y, mo, d, h, mi, s] = v;
      return `${y}-${pad(mo)}-${pad(d)} ${pad(h)}:${pad(mi)}:${pad(s)}`;
    }
    return String(v).replace('T', ' ').slice(0, 19);
  };

  function cookie(name) {
    const m = document.cookie.match(new RegExp('(?:^|; )' + name + '=([^;]*)'));
    return m ? decodeURIComponent(m[1]) : '';
  }
  function decodeJwt(token) {
    try { return JSON.parse(decodeURIComponent(escape(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))))); }
    catch (e) { return {}; }
  }
  const token = cookie('token');
  const claims = token ? decodeJwt(token) : {};
  if (!token || claims.role !== 'PLATFORM_ADMIN') {
    location.href = token ? '/#/dashboard' : '/#/login';
    return;
  }
  $('#whoName').textContent = claims.name || '平台管理员';

  async function api(path, opt = {}) {
    const res = await fetch('/api' + path, {
      method: opt.method || 'GET',
      headers: Object.assign({ token, 'Content-Type': 'application/json' }, opt.headers || {}),
      body: opt.body === undefined ? undefined : JSON.stringify(opt.body)
    });
    const json = await res.json().catch(() => ({ code: 0, msg: '响应解析失败' }));
    if (json.code !== 1) throw new Error(json.msg || '请求失败');
    return json.data;
  }
  function toast(msg) {
    const t = $('#toast'); t.textContent = msg; t.classList.add('show');
    setTimeout(() => t.classList.remove('show'), 1800);
  }
  const STATUS = {1:'待付款',2:'待接单',3:'已接单',4:'派送中',5:'已完成',6:'已取消',7:'退款'};
  const TEMPLATE_STATUS = {1:'启用',0:'停用'};
  const ROLES = {PLATFORM_ADMIN:'平台管理员',STORE_MANAGER:'门店店长',STORE_STAFF:'门店员工'};

  const routes = {
    dashboard: { title: '平台工作台', sub: '多门店经营总览', render: renderDashboard },
    stores: { title: '门店管理', sub: '品牌下所有门店', render: renderStores },
    accounts: { title: '门店账号', sub: '为每个门店分配独立商户账号', render: renderAccounts },
    orders: { title: '全局订单', sub: '跨门店查看与筛选', render: renderOrders },
    handoffs: { title: '人工客服', sub: '客服上线 · 自动分配工单 · 人工会话', render: renderHandoffs },
    coupons: { title: '平台优惠券', sub: '全平台券与门店券', render: renderCoupons },
    reviews: { title: '评价治理', sub: '跨门店查看评价与回复', render: renderReviews },
    audit: { title: '审计日志', sub: '权限拒绝与跨店操作留痕', render: renderAudit }
  };
  let handoffUi = null;

  function stopHandoffUi(sendOffline) {
    if (!handoffUi) return;
    const ui = handoffUi;
    handoffUi = null;
    if (ui.pollTimer) clearInterval(ui.pollTimer);
    if (ui.hbTimer) clearInterval(ui.hbTimer);
    if (ui.wsRetry) clearTimeout(ui.wsRetry);
    if (ui.ws) { try { ui.ws.onclose = null; ui.ws.close(); } catch (e) {} }
    window.handoffOpenTicket = undefined;
    window.handoffAccept = undefined;
    window.handoffTransfer = undefined;
    if (sendOffline && ui.online) {
      api('/handoff/agent/offline', { method: 'POST' }).catch(() => {});
    }
  }

  function route() {
    stopHandoffUi(true);
    const key = (location.hash.replace(/^#\/?/, '') || 'dashboard').split('?')[0];
    const r = routes[key] || routes.dashboard;
    $('#pageTitle').textContent = r.title;
    $('#pageSub').textContent = r.sub;
    document.querySelectorAll('#nav a').forEach(a => a.classList.toggle('on', a.dataset.route === key));
    $('#view').innerHTML = '<div class="empty">加载中…</div>';
    r.render(key).catch(e => { $('#view').innerHTML = `<div class="empty">${esc(e.message)}</div>`; });
  }

  async function renderDashboard() {
    const [stores, accounts, orders, coupons, audit] = await Promise.all([
      api('/store/list').catch(() => []),
      api('/store/accounts').catch(() => []),
      api('/platform/orders?page=1&pageSize=1').catch(() => ({ total: 0 })),
      api('/coupon/templates').catch(() => []),
      api('/audit/list').catch(() => [])
    ]);
    const list = Array.isArray(stores) ? stores : (stores.records || []);
    $('#view').innerHTML = `
      <div class="hero">
        <div><h2>真香外卖 · 平台总览</h2><p>3 家门店、独立账号、跨店数据统一治理</p></div>
        <span class="pill">PLATFORM_ADMIN</span>
      </div>
      <div class="grid g4" style="margin-top:16px">
        <div class="card"><div class="muted">门店数</div><div class="kpi">${list.length}</div><div class="muted">品牌下门店</div></div>
        <div class="card"><div class="muted">门店账号</div><div class="kpi">${accounts.length}</div><div class="muted">含总部账号</div></div>
        <div class="card"><div class="muted">全平台订单</div><div class="kpi">${orders.total || 0}</div><div class="muted">含历史订单</div></div>
        <div class="card"><div class="muted">券模板</div><div class="kpi">${coupons.length}</div><div class="muted">平台券 + 门店券</div></div>
      </div>
      <div class="grid g2" style="margin-top:16px">
        <div class="card"><h2>门店概览</h2>
          <table><thead><tr><th>门店</th><th>地址</th><th>状态</th></tr></thead><tbody>
          ${list.map(s => `<tr><td><b>${esc(s.name)}</b></td><td>${esc(s.address || '-')}</td><td><span class="tag ${s.businessStatus === 1 ? 'green' : 'red'}">${s.businessStatus === 1 ? '营业中' : '休息中'}</span></td></tr>`).join('') || '<tr><td colspan="3" class="empty">暂无门店</td></tr>'}
          </tbody></table>
        </div>
        <div class="card"><h2>最近审计</h2>
          <table><thead><tr><th>时间</th><th>动作</th><th>结果</th></tr></thead><tbody>
          ${audit.slice(0, 6).map(a => `<tr><td>${fmt(a.createdAt)}</td><td>${esc(a.action)}</td><td><span class="tag ${a.result === 'SUCCESS' ? 'green' : 'red'}">${esc(a.result)}</span></td></tr>`).join('') || '<tr><td colspan="3" class="empty">暂无记录</td></tr>'}
          </tbody></table>
        </div>
      </div>`;
  }

  async function renderStores() {
    const data = await api('/store/list');
    const list = Array.isArray(data) ? data : (data.records || []);
    $('#view').innerHTML = `
      <div class="card form-card" style="margin-bottom:16px">
        <div class="card-head">
          <div><h2>新增门店</h2><p class="muted">带 * 为必填。创建后会自动生成门店编码和店长账号。</p></div>
          <span class="tag purple">平台管理员操作</span>
        </div>

        <div class="form-section">
          <h3>① 基本信息</h3>
          <div class="field-grid">
            <label class="field span2"><span>门店名称 <i>*</i></span><input id="stName" placeholder="例如：真香小馆·鼓楼店"><small>对外展示的门店名称</small></label>
            <label class="field span2"><span>详细地址 <i>*</i></span><input id="stAddress" placeholder="例如：金山街道金山大道 100 号"><small>用于用户选店和配送展示</small></label>
            <label class="field"><span>门店电话</span><input id="stPhone" placeholder="例如：0591-88000001"><small>座机或手机均可</small></label>
            <label class="field"><span>营业开始时间</span><input id="stOpen" type="time" value="10:00"><small>默认 10:00</small></label>
            <label class="field"><span>营业结束时间</span><input id="stClose" type="time" value="22:00"><small>默认 22:00</small></label>
          </div>
        </div>

        <div class="form-section">
          <h3>② 配送与起送</h3>
          <div class="field-grid">
            <label class="field"><span>配送费（元）</span><input id="stFee" type="number" min="0" step="0.01" value="6"><small>用户下单时收取</small></label>
            <label class="field"><span>起送价（元）</span><input id="stMin" type="number" min="0" step="0.01" value="20"><small>低于该金额不可下单</small></label>
            <label class="field"><span>配送范围（米）</span><input id="stRadius" type="number" min="0" step="100" value="3000"><small>例如 3000 = 3 公里</small></label>
          </div>
        </div>

        <div class="form-section">
          <h3>③ 店长账号</h3>
          <div class="field-grid">
            <label class="field"><span>店长登录账号</span><input id="stAdminUser" placeholder="留空自动生成 store4admin"><small>只能管理本门店</small></label>
            <label class="field"><span>初始密码</span><input id="stAdminPass" type="password" value="123456"><small>默认 123456，可登录后修改</small></label>
            <div class="field field-action"><span>&nbsp;</span><button class="btn" id="stCreate">创建门店</button></div>
          </div>
        </div>
        <div class="hint">创建成功后：门店状态为营业中，店长账号角色为「店长」，数据范围仅限本门店。</div>
      </div>
      <div class="card">
        <div class="toolbar"><button class="btn ghost" onclick="location.reload()">刷新</button><span class="muted">共 ${list.length} 家门店</span></div>
        <table><thead><tr><th>ID</th><th>门店</th><th>编码</th><th>地址</th><th>营业状态</th><th>配送费</th><th>起送</th><th>操作</th></tr></thead><tbody>
        ${list.map(s => `<tr><td>${s.id}</td><td><b>${esc(s.name)}</b></td><td>${esc(s.code || '-')}</td><td>${esc(s.address || '-')}</td>
          <td><span class="tag ${s.businessStatus === 1 ? 'green' : 'red'}">${s.businessStatus === 1 ? '营业中' : '休息中'}</span></td>
          <td>${money(s.deliveryFee)}</td><td>${money(s.minDeliveryAmount)}</td>
          <td><button class="btn sm ghost" onclick="editStore(${s.id})">编辑</button>
            <button class="btn sm ghost" onclick="storeDetail(${s.id})">详情</button>
            <button class="btn sm ghost" onclick="toggleStore(${s.id},${s.status === 1 ? 0 : 1})">${s.status === 1 ? '停用' : '启用'}</button></td></tr>`).join('')}
        </tbody></table>
      </div>`;
    $('#stCreate').onclick = async () => {
      try {
        const body = {
          name: $('#stName').value, address: $('#stAddress').value, phone: $('#stPhone').value,
          deliveryFee: $('#stFee').value, minDeliveryAmount: $('#stMin').value,
          deliveryRadiusM: $('#stRadius').value, openTime: $('#stOpen').value, closeTime: $('#stClose').value,
          adminUsername: $('#stAdminUser').value, adminPassword: $('#stAdminPass').value
        };
        const s = await api('/store', { method: 'POST', body });
        toast('门店已创建：' + s.name); route();
      } catch (e) { toast(e.message); }
    };
  }

  async function editStore(id) {
    const name = prompt('门店名称');
    if (!name) return;
    const address = prompt('地址') || '';
    const phone = prompt('电话') || '';
    const deliveryFee = prompt('配送费', '6') || '6';
    try {
      await api('/store/' + id, { method: 'PUT', body: { name, address, phone, deliveryFee } });
      toast('门店已更新'); route();
    } catch (e) { toast(e.message); }
  }

  async function storeDetail(id) {
    try {
      const d = await api('/store/' + id + '/detail');
      const s = d.store, t = d.stats || {};
      alert(`${s.name}\n地址：${s.address || '-'}\n电话：${s.phone || '-'}\n菜品：${t.dishCount || 0}\n订单：${t.orderCount || 0}\n员工：${t.employeeCount || 0}\n评价：${t.reviewCount || 0}`);
    } catch (e) { toast(e.message); }
  }

  async function toggleStore(id, status) {
    try {
      await api('/store/' + id + '/status?status=' + status, { method: 'PUT' });
      toast(status === 1 ? '门店已启用' : '门店已停用'); route();
    } catch (e) { toast(e.message); }
  }
  window.editStore = editStore; window.storeDetail = storeDetail; window.toggleStore = toggleStore;

  async function renderAccounts() {
    const [accounts, stores] = await Promise.all([api('/store/accounts'), api('/store/list')]);
    const list = Array.isArray(stores) ? stores : (stores.records || []);
    $('#view').innerHTML = `
      <div class="card" style="margin-bottom:16px">
        <h2>新增门店账号</h2>
        <div class="form-row">
          <select id="acStore">${list.map(s => `<option value="${s.id}">${esc(s.name)}</option>`).join('')}</select>
          <select id="acRole"><option value="STORE_MANAGER">店长</option><option value="STORE_STAFF">店员</option></select>
          <input id="acName" placeholder="姓名，如：台江店长">
          <input id="acUser" placeholder="登录账号">
          <input id="acPass" placeholder="初始密码">
          <input id="acPhone" placeholder="手机号（可选）">
          <button class="btn" id="acCreate">新增门店账号</button>
        </div>
        <div class="hint" style="margin-top:12px">店长可管理本门店菜品/订单；店员只读订单，不能改价/退款。</div>
      </div>
      <div class="card" style="margin-bottom:16px">
        <h2>角色权限清单</h2>
        <table><thead><tr><th>角色</th><th>菜单</th><th>订单</th><th>退款</th><th>员工</th><th>门店数据</th></tr></thead><tbody>
          <tr><td><span class="tag purple">店长</span></td><td>读写</td><td>读写</td><td>可审批</td><td>只读</td><td>仅本门店</td></tr>
          <tr><td><span class="tag purple">店员</span></td><td>只读</td><td>只读</td><td>不可</td><td>不可</td><td>仅本门店</td></tr>
        </tbody></table>
      </div>
      <div class="card"><h2>账号列表 <span class="muted">共 ${accounts.length} 个</span></h2>
        <table><thead><tr><th>门店</th><th>角色</th><th>姓名</th><th>账号</th><th>手机号</th><th>状态</th><th>操作</th></tr></thead><tbody>
        ${accounts.map(a => `<tr><td>${esc(a.storeName)}</td><td><span class="tag purple">${roleText(a.roleCode)}</span></td><td>${esc(a.name)}</td><td>${esc(a.username)}</td><td>${esc(a.phone || '-')}</td>
          <td><span class="tag ${a.status === 1 ? 'green' : 'red'}">${a.status === 1 ? '启用' : '停用'}</span></td>
          <td><button class="btn sm ghost" onclick="changeRole(${a.id},'${a.roleCode}')">改角色</button>
            <button class="btn sm ghost" onclick="resetPassword(${a.id})">重置密码</button>
            <button class="btn sm ghost" onclick="toggleAccount(${a.id},${a.status === 1 ? 0 : 1})">${a.status === 1 ? '停用' : '启用'}</button></td></tr>`).join('')}
        </tbody></table>
      </div>`;
    $('#acCreate').onclick = async () => {
      try {
        await api('/store/accounts', { method: 'POST', body: {
          storeId: Number($('#acStore').value), roleCode: $('#acRole').value, name: $('#acName').value,
          username: $('#acUser').value, password: $('#acPass').value, phone: $('#acPhone').value
        }});
        toast('账号已创建'); route();
      } catch (e) { toast(e.message); }
    };
  }

  function showModal(title, body) {
    $('#modal').innerHTML = `<div class="modal-card"><div class="modal-head"><h3>${esc(title)}</h3><button class="modal-close" onclick="closeModal()">×</button></div><div class="modal-body">${body}</div></div>`;
    $('#modal').classList.add('show');
  }
  function closeModal() { $('#modal').classList.remove('show'); $('#modal').innerHTML = ''; }
  window.closeModal = closeModal;

  async function renderOrders() {
    const stores = await api('/store/list');
    const list = Array.isArray(stores) ? stores : (stores.records || []);
    $('#view').innerHTML = `
      <div class="card">
        <div class="filters">
          <select id="ofStore"><option value="">全部门店</option>${list.map(s => `<option value="${s.id}">${esc(s.name)}</option>`).join('')}</select>
          <select id="ofStatus"><option value="">全部状态</option>${Object.entries(STATUS).map(([k,v]) => `<option value="${k}">${v}</option>`).join('')}</select>
          <input id="ofNumber" placeholder="订单号" style="width:150px">
          <input id="ofPhone" placeholder="收货手机号" style="width:130px">
          <input id="ofBegin" type="datetime-local" title="下单开始时间">
          <input id="ofEnd" type="datetime-local" title="下单结束时间">
          <button class="btn" id="ofSearch">查询</button>
          <button class="btn ghost" id="ofReset">重置</button>
        </div>
        <div class="toolbar"><span class="muted" id="ofTotal">加载中…</span></div>
        <table><thead><tr><th>订单号</th><th>门店</th><th>用户 / 手机号</th><th>金额</th><th>状态</th><th>下单时间</th><th>操作</th></tr></thead>
          <tbody id="ofBody"><tr><td colspan="7" class="empty">加载中…</td></tr></tbody></table>
        <div class="pager" id="ofPager"></div>
      </div>`;
    const load = async (page = 1) => {
      const params = new URLSearchParams({ page, pageSize: 20 });
      const storeId = $('#ofStore').value, status = $('#ofStatus').value;
      if (storeId) params.set('storeId', storeId);
      if (status) params.set('status', status);
      if ($('#ofNumber').value.trim()) params.set('number', $('#ofNumber').value.trim());
      if ($('#ofPhone').value.trim()) params.set('phone', $('#ofPhone').value.trim());
      if ($('#ofBegin').value) params.set('beginTime', $('#ofBegin').value.replace('T', ' ') + ':00');
      if ($('#ofEnd').value) params.set('endTime', $('#ofEnd').value.replace('T', ' ') + ':00');
      const data = await api('/platform/orders?' + params.toString());
      const rows = data.records || [];
      $('#ofTotal').textContent = `全平台订单 ${data.total || 0} 笔`;
      $('#ofBody').innerHTML = rows.length ? rows.map(o => `<tr>
        <td>${esc(o.number)}</td><td>${esc(o.storeName || ('店' + o.storeId))}</td>
        <td>${esc(o.consignee || '-')}<br><span class="muted">${esc(o.phone || '-')}</span></td>
        <td>${money(o.amount)}</td><td><span class="tag yellow">${STATUS[o.status] || o.status}</span></td>
        <td>${fmt(o.orderTime)}</td>
        <td><button class="btn sm ghost" onclick="platformOrderDetail(${o.id})">详情</button></td></tr>`).join('') : '<tr><td colspan="7" class="empty">没有符合条件的订单</td></tr>';
      const pages = Math.max(1, Math.ceil((data.total || 0) / 20));
      $('#ofPager').innerHTML = `<button class="btn sm ghost" ${page <= 1 ? 'disabled' : ''} onclick="loadPlatformOrders(${page - 1})">上一页</button>
        <span>第 ${page} / ${pages} 页</span>
        <button class="btn sm ghost" ${page >= pages ? 'disabled' : ''} onclick="loadPlatformOrders(${page + 1})">下一页</button>`;
      window.loadPlatformOrders = load;
    };
    $('#ofSearch').onclick = () => load(1).catch(e => toast(e.message));
    $('#ofReset').onclick = () => renderOrders().catch(e => toast(e.message));
    await load(1);
  }

  async function platformOrderDetail(id) {
    try {
      const d = await api('/platform/orders/' + id);
      const o = d.order || {}, s = d.store || {}, u = d.user || {}, r = d.refund || {}, rv = d.review;
      const details = d.details || [];
      showModal('订单详情 · ' + (o.number || id), `
        <div class="kv-grid">
          <div class="kv">门店<b>${esc(s.name || o.storeName || '-')}</b></div>
          <div class="kv">状态<b>${STATUS[o.status] || o.status || '-'}</b></div>
          <div class="kv">用户<b>${esc(u.name || o.consignee || '-')} / ${esc(o.phone || u.phone || '-')}</b></div>
          <div class="kv">实付金额<b>${money(o.amount)}</b></div>
          <div class="kv">商品金额<b>${money(o.totalAmount)}</b></div>
          <div class="kv">优惠<b>${money(o.discountAmount)}</b></div>
          <div class="kv">支付状态<b>${o.payStatus === 1 ? '已支付' : '未支付'}</b></div>
          <div class="kv">下单时间<b>${fmt(o.orderTime)}</b></div>
          <div class="kv" style="grid-column:span 2">地址<b>${esc(o.address || '-')}</b></div>
          <div class="kv" style="grid-column:span 2">备注<b>${esc(o.remark || '-')}</b></div>
        </div>
        <div class="detail-title">订单商品</div>
        <table><thead><tr><th>菜品</th><th>数量</th><th>单价</th></tr></thead><tbody>
          ${details.map(x => `<tr><td>${esc(x.name)}</td><td>×${x.number}</td><td>${money(x.amount)}</td></tr>`).join('') || '<tr><td colspan="3" class="empty">无明细</td></tr>'}
        </tbody></table>
        ${r.id ? `<div class="detail-title">退款</div><div class="kv-grid"><div class="kv">状态<b>${esc(r.status)}</b></div><div class="kv">金额<b>${money(r.amount)}</b></div><div class="kv">原因<b>${esc(r.reason || '-')}</b></div><div class="kv">时间<b>${fmt(r.createdAt)}</b></div></div>` : ''}
        ${rv ? `<div class="detail-title">评价</div><div class="kv-grid"><div class="kv">星级<b>${rv.star} 星</b></div><div class="kv">状态<b>${esc(rv.status)}</b></div><div class="kv" style="grid-column:span 2">内容<b>${esc(rv.content || '-')}</b></div></div>` : ''}
      `);
    } catch (e) { toast(e.message); }
  }
  window.platformOrderDetail = platformOrderDetail;

  async function renderCoupons() {
    const [data, statData, storeData] = await Promise.all([
      api('/coupon/templates'), api('/coupon/templates/stats'), api('/store/list')
    ]);
    const rows = Array.isArray(data) ? data : (data.records || []);
    const stats = Array.isArray(statData) ? statData : [];
    const stores = Array.isArray(storeData) ? storeData : (storeData.records || []);
    const totalClaimed = stats.reduce((s, x) => s + Number(x.claimed || 0), 0);
    const totalUsed = stats.reduce((s, x) => s + Number(x.used || 0), 0);
    $('#view').innerHTML = `
      <div class="grid g4" style="margin-bottom:16px">
        <div class="card"><div class="muted">券模板</div><div class="kpi">${rows.length}</div><div class="muted">平台券 + 门店券</div></div>
        <div class="card"><div class="muted">累计领取</div><div class="kpi">${totalClaimed}</div><div class="muted">用户领取张数</div></div>
        <div class="card"><div class="muted">已核销</div><div class="kpi">${totalUsed}</div><div class="muted">已用于订单</div></div>
        <div class="card"><div class="muted">整体核销率</div><div class="kpi">${totalClaimed ? Math.round(totalUsed / totalClaimed * 100) : 0}%</div><div class="muted">已用 / 已领</div></div>
      </div>
      <div class="card" style="margin-bottom:16px">
        <div class="card-head"><div><h2>新建优惠券</h2><p class="muted">平台券对所有门店生效；门店券只对绑定门店生效。</p></div></div>
        <div class="form-row" style="margin-top:10px">
          <select id="cpScope"><option value="PLATFORM">全平台券</option><option value="STORE">门店券</option></select>
          <select id="cpStore" style="display:none">${stores.map(s => `<option value="${s.id}">${esc(s.name)}</option>`).join('')}</select>
          <input id="cpName" placeholder="券名称，如：平台 5 元券">
          <input id="cpAmount" type="number" placeholder="券金额（元）" style="width:120px">
          <input id="cpMin" type="number" placeholder="使用门槛（元）" style="width:130px">
          <input id="cpLimit" type="number" placeholder="每日限量" value="50" style="width:110px">
          <input id="cpDays" type="number" placeholder="有效天数" value="7" style="width:110px">
          <button class="btn" id="cpCreate">新建优惠券</button>
        </div>
      </div>
      <div class="card"><h2>券模板与核销统计 <span class="muted">共 ${stats.length} 张</span></h2>
        <table><thead><tr><th>ID</th><th>名称</th><th>范围 / 门店</th><th>金额 / 门槛</th><th>领取</th><th>已用</th><th>过期</th><th>核销率</th><th>状态</th><th>操作</th></tr></thead><tbody>
        ${stats.map(c => {
          const claimed = Number(c.claimed || 0), used = Number(c.used || 0);
          const rate = claimed ? Math.round(used / claimed * 100) : 0;
          return `<tr><td>${c.templateId}</td><td><b>${esc(c.name)}</b></td>
            <td>${c.scope === 'PLATFORM' ? '<span class="tag purple">全平台</span>' : '<span class="tag yellow">门店</span>'}<br><span class="muted">${esc(c.storeName || '-')}</span></td>
            <td>${money(c.amount)} / ${money(c.minAmount)}</td>
            <td>${claimed}</td><td>${used}</td><td>${Number(c.expired || 0)}</td>
            <td class="rate">${rate}%</td>
            <td><span class="tag ${c.status === 1 ? 'green' : 'red'}">${TEMPLATE_STATUS[c.status] || c.status}</span></td>
            <td class="row-actions"><button class="btn sm ghost" onclick="couponDetail(${c.templateId})">明细</button>
              <button class="btn sm ghost" onclick="toggleCoupon(${c.templateId},${c.status === 1 ? 0 : 1})">${c.status === 1 ? '停用' : '启用'}</button></td></tr>`;
        }).join('') || '<tr><td colspan="10" class="empty">暂无券模板</td></tr>'}
        </tbody></table>
      </div>`;
    $('#cpScope').onchange = () => {
      $('#cpStore').style.display = $('#cpScope').value === 'STORE' ? '' : 'none';
    };
    $('#cpCreate').onclick = async () => {
      try {
        await api('/coupon/templates', { method: 'POST', body: {
          scope: $('#cpScope').value, name: $('#cpName').value,
          amount: Number($('#cpAmount').value), minAmount: Number($('#cpMin').value),
          dailyLimit: Number($('#cpLimit').value), validDays: Number($('#cpDays').value),
          storeId: $('#cpScope').value === 'STORE' ? Number($('#cpStore').value) : null, status: 1
        }});
        toast('优惠券已创建'); route();
      } catch (e) { toast(e.message); }
    };
  }

  async function couponDetail(id, name) {
    try {
      const rows = await api('/coupon/templates/' + id + '/coupons');
      showModal('券明细 · ' + (name || ('#' + id)), `
        <p class="muted">最近 ${rows.length} 条领取记录；最多展示 500 条。</p>
        <table><thead><tr><th>用户</th><th>券码</th><th>状态</th><th>订单号</th><th>领取时间</th><th>使用时间</th></tr></thead><tbody>
        ${rows.map(x => `<tr><td>${esc(x.userName || ('用户' + x.userId))}</td><td>${esc(x.code)}</td>
          <td><span class="tag ${x.status === 'USED' ? 'green' : x.status === 'EXPIRED' ? 'red' : 'yellow'}">${esc(x.status)}</span></td>
          <td>${esc(x.orderNumber || '-')}</td><td>${fmt(x.receiveTime)}</td><td>${fmt(x.useTime)}</td></tr>`).join('') || '<tr><td colspan="6" class="empty">暂无领取记录</td></tr>'}
        </tbody></table>`);
    } catch (e) { toast(e.message); }
  }
  window.couponDetail = couponDetail;

  async function renderReviews() {
    $('#view').innerHTML = `
      <div class="card">
        <h2>跨门店评价治理</h2>
        <p class="muted">平台可按门店查看评价、审核与商家回复；详情页复用现有评价管理界面。</p>
        <div class="toolbar"><a class="btn" href="/review-admin.html" target="_blank">打开评价管理</a>
          <a class="btn ghost" href="/review-admin.html?storeId=2" target="_blank">只看台江店</a></div>
      </div>`;
  }

  async function renderAudit() {
    const stores = await api('/store/list');
    const list = Array.isArray(stores) ? stores : (stores.records || []);
    $('#view').innerHTML = `
      <div class="card">
        <div class="filters">
          <input id="afOperator" placeholder="操作人" style="width:120px">
          <input id="afAction" placeholder="动作，如 STORE_CREATE" style="width:200px">
          <select id="afResult"><option value="">全部结果</option><option value="SUCCESS">成功</option><option value="DENY">拒绝</option><option value="FAIL">失败</option></select>
          <select id="afStore"><option value="">全部门店</option>${list.map(s => `<option value="${s.id}">${esc(s.name)}</option>`).join('')}</select>
          <input id="afBegin" type="datetime-local" title="开始时间">
          <input id="afEnd" type="datetime-local" title="结束时间">
          <button class="btn" id="afSearch">查询</button>
          <button class="btn ghost" id="afReset">重置</button>
        </div>
        <div class="toolbar"><span class="muted" id="afTotal">加载中…</span></div>
        <table><thead><tr><th>时间</th><th>操作人</th><th>门店</th><th>动作</th><th>资源</th><th>结果</th><th>IP</th></tr></thead>
          <tbody id="afBody"><tr><td colspan="7" class="empty">加载中…</td></tr></tbody></table>
        <div class="pager" id="afPager"></div>
      </div>`;
    const load = async (page = 1) => {
      const params = new URLSearchParams({ page, size: 20 });
      if ($('#afOperator').value.trim()) params.set('operator', $('#afOperator').value.trim());
      if ($('#afAction').value.trim()) params.set('action', $('#afAction').value.trim());
      if ($('#afResult').value) params.set('result', $('#afResult').value);
      if ($('#afStore').value) params.set('storeId', $('#afStore').value);
      if ($('#afBegin').value) params.set('beginTime', $('#afBegin').value.replace('T', ' ') + ':00');
      if ($('#afEnd').value) params.set('endTime', $('#afEnd').value.replace('T', ' ') + ':00');
      const data = await api('/audit/page?' + params.toString());
      const rows = data.records || [];
      $('#afTotal').textContent = `审计日志 ${data.total || 0} 条`;
      $('#afBody').innerHTML = rows.length ? rows.map(a => `<tr>
        <td>${fmt(a.createdAt)}</td><td>${esc(a.operatorName || ('员工' + (a.employeeId || '-')))}</td>
        <td>${esc(a.storeName || '-')}</td><td>${esc(a.action)}</td>
        <td>${esc(a.resource || '-')}${a.resourceId ? ' #' + esc(a.resourceId) : ''}</td>
        <td><span class="tag ${a.result === 'SUCCESS' ? 'green' : a.result === 'DENY' ? 'red' : 'yellow'}">${esc(a.result || '-')}</span></td>
        <td>${esc(a.ip || '-')}</td></tr>`).join('') : '<tr><td colspan="7" class="empty">没有符合条件的日志</td></tr>';
      const pages = Math.max(1, Math.ceil((data.total || 0) / 20));
      $('#afPager').innerHTML = `<button class="btn sm ghost" ${page <= 1 ? 'disabled' : ''} onclick="loadAuditPage(${page - 1})">上一页</button>
        <span>第 ${page} / ${pages} 页</span>
        <button class="btn sm ghost" ${page >= pages ? 'disabled' : ''} onclick="loadAuditPage(${page + 1})">下一页</button>`;
      window.loadAuditPage = load;
    };
    $('#afSearch').onclick = () => load(1).catch(e => toast(e.message));
    $('#afReset').onclick = () => renderAudit().catch(e => toast(e.message));
    await load(1);
  }

  async function renderHandoffs() {
    let me = {};
    try { me = await api('/handoff/agent/me') || {}; } catch (e) {}
    const ui = {
      online: !!me.online,
      box: 'waiting',
      activeId: null,
      tickets: [],
      me: me,
      pollTimer: null,
      hbTimer: null,
      ws: null,
      wsConnected: false,
      wsRetry: null,
      detail: null,
      history: { keyword: '', status: '', rating: '', page: 1, size: 20, total: 0 },
      transferBusy: false,
      statsOpen: false,
      statsDays: 7,
      stats: null,
      scopes: null,
      scopeBusy: false
    };
    handoffUi = ui;
    $('#view').innerHTML = `
      <div class="ho-head card">
        <div class="ho-who">
          <div class="ho-who-avatar">客</div>
          <div>
            <h2 style="margin:0">人工客服工作台</h2>
            <p class="muted" id="hoName" style="margin:4px 0 0"></p>
          </div>
        </div>
        <div class="ho-stats" id="hoStats"></div>
        <div class="toolbar" style="margin:0">
          <button class="btn ghost" id="hoScopeBtn">分配范围</button>
          <button class="btn ghost" id="hoStatsBtn">绩效统计</button>
          <button class="btn" id="hoToggle"></button>
          <button class="btn ghost" id="hoRefresh">刷新</button>
        </div>
      </div>
      <div class="ho-grid">
        <div class="card ho-side">
          <div class="ho-tabs">
            <button class="ho-tab on" data-box="waiting">等待接入</button>
            <button class="ho-tab" data-box="mine">我的会话</button>
            <button class="ho-tab" data-box="closed">已结束</button>
            <button class="ho-tab" data-box="history">历史查询</button>
          </div>
          <div class="ho-hist" id="hoHist" style="display:none">
            <input id="hoHistKeyword" placeholder="单号 / 用户 / 门店 / 消息关键词">
            <div class="ho-hist-row">
              <select id="hoHistStatus">
                <option value="">全部状态</option>
                <option value="WAITING">待接入</option>
                <option value="ACTIVE">进行中</option>
                <option value="CLOSED">已结束</option>
              </select>
              <select id="hoHistRating">
                <option value="">全部评价</option>
                <option value="SATISFIED">满意</option>
                <option value="UNSATISFIED">不满意</option>
                <option value="UNRATED">未评价</option>
              </select>
              <button class="btn sm" id="hoHistSearch">查询</button>
            </div>
          </div>
          <div class="ho-list" id="hoList"><div class="empty">加载中…</div></div>
          <div class="ho-pager" id="hoPager" style="display:none">
            <button class="btn sm ghost" id="hoPrev">上一页</button>
            <span id="hoPageInfo"></span>
            <button class="btn sm ghost" id="hoNext">下一页</button>
          </div>
        </div>
        <div class="card ho-chat">
          <div class="ho-chat-head" id="hoChatHead"><div class="muted">选择左侧工单开始会话</div></div>
          <div class="ho-chat-body" id="hoChatBody"><div class="empty">暂未选择工单</div></div>
          <div class="ho-composer" id="hoComposer" style="display:none">
            <input id="hoInput" maxlength="1000" placeholder="输入回复内容，回车发送" autocomplete="off">
            <button class="btn" id="hoSend">发送</button>
            <button class="btn ghost" id="hoClose">结束会话</button>
          </div>
        </div>
      </div>
      <div class="card ho-stats-view" id="hoStatsView" style="display:none">
        <div class="ho-stats-bar">
          <div><h2 style="margin:0">客服绩效与质检</h2><p class="muted" id="hoStatsSub" style="margin:4px 0 0"></p></div>
          <div class="toolbar" style="margin:0">
            <select id="hoStatsDays"><option value="7">近7天</option><option value="30">近30天</option></select>
            <button class="btn sm" id="hoStatsRefresh">刷新</button>
            <button class="btn sm ghost" id="hoStatsBack">返回会话</button>
          </div>
        </div>
        <div id="hoSummary" class="ho-summary-grid"></div>
        <div class="ho-stats-section"><h3>客服排行</h3><div class="ho-table-wrap" id="hoAgentTable"></div></div>
        <div class="ho-stats-section"><h3>质检提醒（不满意评价 / 自动结束会话）</h3><div class="ho-table-wrap" id="hoAlertsTable"></div></div>
      </div>`;
    const statusLabel = { WAITING: '待接入', ACTIVE: '进行中', CLOSED: '已结束' };
    const ratingLabel = { SATISFIED: '满意', UNSATISFIED: '不满意' };
    const roleLabel = { user: '用户', assistant: 'AI 管家', agent: '客服', system: '系统' };
    const triggerLabel = { USER_KEYWORD: '用户要求转人工', USER_REQUEST: '用户点击转人工', AI_BOUNDARY: 'AI 到达边界', VERIFY_FAILED: '答案校验未通过', WORKFLOW_FAILED: '复杂任务失败' };
    const knownMineIds = new Set();

    function updateMe(info) {
      if (!handoffUi) return;
      ui.me = Object.assign({}, ui.me, info || {});
      ui.online = !!ui.me.online;
      const nameEl = $('#hoName');
      if (nameEl) nameEl.textContent = `${ui.me.displayName || claims.name || '平台客服'} · 员工 #${ui.me.employeeId || claims.empId || '-'}`;
      const stats = $('#hoStats');
      if (stats) stats.innerHTML = `
        <span class="ho-chip ${ui.online ? 'on' : 'off'}">${ui.online ? '● 在线接待中' : '○ 已离线'}</span>
        <span class="ho-chip">我的会话 <b>${ui.me.activeTickets || 0}</b>/${ui.me.maxTickets || 3}</span>
        <span class="ho-chip">排队 <b>${ui.me.waitingCount || 0}</b></span>
        <span class="ho-chip">在线客服 <b>${ui.me.onlineAgents || 0}</b></span>`;
      const btn = $('#hoToggle');
      if (btn) { btn.textContent = ui.online ? '下线' : '上线'; btn.classList.toggle('dark', ui.online); }
    }

    function renderList() {
      const el = $('#hoList');
      if (!el) return;
      document.querySelectorAll('.ho-tab').forEach(b => b.classList.toggle('on', b.dataset.box === ui.box));
      syncHistoryUi();
      if (!ui.tickets.length) {
        el.innerHTML = `<div class="empty">${ui.box === 'waiting' ? '暂无等待接入的工单' : ui.box === 'mine' ? '暂无进行中的会话' : ui.box === 'history' ? '暂无符合条件的记录' : '暂无已结束会话'}</div>`;
        return;
      }
      el.innerHTML = ui.tickets.map(t => {
        const st = t.status || '';
        const cls = st === 'WAITING' ? 'yellow' : st === 'ACTIVE' ? 'green' : '';
        const rateText = st === 'CLOSED' ? (t.rating ? (ratingLabel[t.rating] || t.rating) : '未评价') : '';
        const rateCls = t.rating === 'SATISFIED' ? 'green' : t.rating === 'UNSATISFIED' ? 'red' : '';
        return `<div class="ho-item ${ui.activeId === t.id ? 'on' : ''}" onclick="handoffOpenTicket(${Number(t.id)})">
          <div class="ho-item-top"><b>#${esc(t.id)} ${esc(t.userName || ('用户' + (t.userId || '-'))) }</b>
            <span class="tag ${cls}">${statusLabel[st] || esc(st)}</span></div>
          <div class="ho-item-sub">${esc(t.storeName || ('门店 ' + (t.storeId || '-'))) } · ${esc(triggerLabel[t.triggerType] || t.triggerType || '-')}${t.agentName ? ' · 客服 ' + esc(t.agentName) : ''}</div>
          <div class="ho-item-msg">${esc(t.lastMessage || t.triggerReason || '暂无消息')}</div>
          <div class="ho-item-time">${fmt(t.createdAt)}${rateText ? ' <span class="tag ' + rateCls + '">' + rateText + '</span>' : ''}</div>
        </div>`;
      }).join('');
    }
    function fmtDuration(sec) {
      if (sec == null || sec === '') return '—';
      const n = Number(sec);
      if (!isFinite(n) || n < 0) return '—';
      if (n < 60) return Math.round(n) + ' 秒';
      const m = Math.floor(n / 60), rest = Math.round(n % 60);
      return `${m} 分 ${rest} 秒`;
    }
    function renderStats() {
      const data = ui.stats;
      const summaryEl = $('#hoSummary');
      const agentEl = $('#hoAgentTable');
      const alertEl = $('#hoAlertsTable');
      const subEl = $('#hoStatsSub');
      if (!summaryEl || !agentEl || !alertEl) return;
      if (!data) {
        summaryEl.innerHTML = '<div class="empty">加载中…</div>';
        return;
      }
      const sum = data.summary || {};
      if (subEl) subEl.textContent = `统计区间 ${data.from || ''} ~ ${data.to || ''}`;
      const cards = [
        ['已结束会话', sum.closedTickets || 0, '其中自动结束 ' + (sum.autoClosed || 0) + ' 单'],
        ['满意率', sum.satisfactionRate == null ? '—' : sum.satisfactionRate + '%', `满意 ${sum.satisfied || 0} · 不满意 ${sum.unsatisfied || 0} · 未评 ${sum.unrated || 0}`],
        ['平均会话时长', fmtDuration(sum.avgSessionSeconds), '接入到结束'],
        ['平均首响', fmtDuration(sum.avgFirstResponseSeconds), '接入到客服首条'],
        ['当前接待', `${sum.activeCount || 0} 进行中`, `排队 ${sum.waitingCount || 0} 位`],
        ['在线客服', `${sum.onlineAgents || 0} 在线`, `可分配 ${sum.availableAgents || 0} 位`]
      ];
      summaryEl.innerHTML = cards.map(c => `<div class="ho-kpi"><div class="k">${esc(c[0])}</div><div class="v">${esc(String(c[1]))}</div><div class="d">${esc(c[2])}</div></div>`).join('');
      const agents = Array.isArray(data.agents) ? data.agents : [];
      agentEl.innerHTML = agents.length
        ? `<table><thead><tr><th>客服</th><th>状态</th><th>进行中</th><th>已结束</th><th>满意率</th><th>满意/不满意/未评</th><th>平均会话</th><th>平均首响</th></tr></thead><tbody>${agents.map(a => `<tr><td><b>${esc(a.displayName || ('员工 #' + a.employeeId))}</b></td><td><span class="tag ${a.online ? 'green' : ''}">${a.online ? '在线' : '离线'}</span></td><td>${a.activeTickets || 0}</td><td>${a.closedTickets || 0}</td><td>${a.satisfactionRate == null ? '—' : a.satisfactionRate + '%'}</td><td>${a.satisfied || 0} / ${a.unsatisfied || 0} / ${a.unrated || 0}</td><td>${fmtDuration(a.avgSessionSeconds)}</td><td>${fmtDuration(a.avgFirstResponseSeconds)}</td></tr>`).join('')}</tbody></table>`
        : '<div class="empty">暂无客服数据</div>';
      const alerts = Array.isArray(data.alerts) ? data.alerts : [];
      alertEl.innerHTML = alerts.length
        ? `<table><thead><tr><th>工单</th><th>用户/门店</th><th>客服</th><th>评价</th><th>结束原因</th><th>结束时间</th></tr></thead><tbody>${alerts.map(a => `<tr><td><b>#${esc(a.id)}</b></td><td>${esc(a.userName || ('用户' + (a.userId || '-')))}<div class="muted">${esc(a.storeName || ('门店 ' + (a.storeId || '-')))}</div></td><td>${esc(a.agentName || '-')}</td><td>${a.rating ? (ratingLabel[a.rating] || esc(a.rating)) + (a.ratingComment ? '（' + esc(a.ratingComment) + '）' : '') : '<span class="muted">未评价</span>'}</td><td>${esc(a.closeReason || '-')}</td><td>${fmt(a.closedAt)}</td></tr>`).join('')}</tbody></table>`
        : '<div class="empty">暂无质检提醒</div>';
    }
    async function loadStats() {
      if (!handoffUi) return;
      try {
        const data = await api('/handoff/stats?days=' + encodeURIComponent(ui.statsDays || 7));
        if (!handoffUi) return;
        ui.stats = data;
        renderStats();
      } catch (e) { toast(e.message); }
    }
    async function openStatsPanel() {
      ui.statsOpen = true;
      const grid = document.querySelector('#view .ho-grid');
      if (grid) grid.style.display = 'none';
      const view = $('#hoStatsView');
      if (view) view.style.display = 'block';
      const days = $('#hoStatsDays');
      if (days) days.value = String(ui.statsDays || 7);
      await loadStats();
    }
    function closeStatsPanel() {
      ui.statsOpen = false;
      const grid = document.querySelector('#view .ho-grid');
      if (grid) grid.style.display = '';
      const view = $('#hoStatsView');
      if (view) view.style.display = 'none';
    }
    function renderScopeModal(data) {
      const box = $('#scopeBox');
      if (!box) return;
      const merchants = Array.isArray(data.merchants) ? data.merchants : [];
      const stores = Array.isArray(data.stores) ? data.stores : [];
      const agents = Array.isArray(data.agents) ? data.agents : [];
      const html = agents.length ? agents.map(a => {
        const mids = (a.merchantIds || []).map(Number);
        const sids = (a.storeIds || []).map(Number);
        const merchantHtml = merchants.map(m => `<label class="ho-scope-check"><input type="checkbox" data-kind="merchant" value="${Number(m.id)}" ${mids.includes(Number(m.id)) ? 'checked' : ''}> ${esc(m.name || ('商户#' + m.id))}</label>`).join('');
        const storeHtml = stores.map(st => `<label class="ho-scope-check"><input type="checkbox" data-kind="store" value="${Number(st.id)}" ${sids.includes(Number(st.id)) ? 'checked' : ''}> ${esc(st.name || ('门店#' + st.id))}</label>`).join('');
        return `<div class="ho-scope-item" id="scope-card-${Number(a.employeeId)}">
          <div class="ho-scope-title"><b>${esc(a.name || a.username || ('员工 #' + a.employeeId))}</b> <span class="muted">#${esc(a.employeeId)} · ${esc(a.roleCode || '')} · ${a.online ? '在线' : '离线'}</span></div>
          <label class="ho-scope-check ho-scope-all"><input type="checkbox" data-kind="all" ${a.scopeAll ? 'checked' : ''}> 全局客服（不限商户/门店）</label>
          <div class="ho-scope-groups">
            <div class="ho-scope-group"><div class="ho-scope-label">按商户</div><div class="ho-scope-checks">${merchantHtml || '<span class="muted">暂无商户</span>'}</div></div>
            <div class="ho-scope-group"><div class="ho-scope-label">按门店</div><div class="ho-scope-checks">${storeHtml || '<span class="muted">暂无门店</span>'}</div></div>
          </div>
          <div class="ho-scope-actions"><button class="btn sm" onclick="hoSaveScope(${Number(a.employeeId)})">保存范围</button></div>
        </div>`;
      }).join('') : '<div class="empty">暂无拥有 handoff:agent 权限的客服</div>';
      box.innerHTML = html;
      box.querySelectorAll('input[type="checkbox"]').forEach(cb => {
        cb.addEventListener('change', () => {
          const card = cb.closest('.ho-scope-item');
          if (!card) return;
          if (cb.dataset.kind === 'all' && cb.checked) {
            card.querySelectorAll('input[data-kind="merchant"], input[data-kind="store"]').forEach(o => { o.checked = false; });
          } else if (cb.dataset.kind !== 'all' && cb.checked) {
            const all = card.querySelector('input[data-kind="all"]');
            if (all) all.checked = false;
          }
        });
      });
    }
    async function openScopeModal() {
      if (!handoffUi || ui.scopeBusy) return;
      ui.scopeBusy = true;
      showModal('客服分配范围', '<div id="scopeBox" class="ho-scope-list"><div class="empty">加载中…</div></div>');
      try {
        const data = await api('/handoff/scopes');
        if (!handoffUi) return;
        ui.scopes = data;
        renderScopeModal(data);
      } catch (e) { toast(e.message); closeModal(); }
      finally { ui.scopeBusy = false; }
    }
    function syncHistoryUi() {
      const hist = $('#hoHist'); const pager = $('#hoPager');
      if (hist) hist.style.display = ui.box === 'history' ? 'block' : 'none';
      if (pager) pager.style.display = ui.box === 'history' ? 'flex' : 'none';
      if (ui.box === 'history') {
        const total = ui.history.total || 0;
        const size = ui.history.size || 20;
        const pages = Math.max(1, Math.ceil(total / size));
        const info = $('#hoPageInfo'); if (info) info.textContent = `第 ${ui.history.page} / ${pages} 页 · 共 ${total} 条`;
        const prev = $('#hoPrev'), next = $('#hoNext');
        if (prev) prev.disabled = ui.history.page <= 1;
        if (next) next.disabled = ui.history.page >= pages;
      }
    }
    function clearChat() {
      const head = $('#hoChatHead'); const body = $('#hoChatBody'); const comp = $('#hoComposer');
      if (head) head.innerHTML = '<div class="muted">选择左侧工单开始会话</div>';
      if (body) body.innerHTML = '<div class="empty">暂未选择工单</div>';
      if (comp) comp.style.display = 'none';
      ui.detail = null;
    }

    function renderChat(data) {
      if (!data || !data.ticket) return;
      ui.detail = data;
      const t = data.ticket;
      const st = t.status || '';
      const head = $('#hoChatHead');
      if (head) {
        const closedInfo = st === 'CLOSED'
          ? ` · 客服 ${esc(t.agentName || (t.agentId ? '#' + t.agentId : '-'))} · 结束原因：${esc(t.closeReason || '-')} · 评价：${t.rating ? (ratingLabel[t.rating] || esc(t.rating)) : '未评价'}${t.ratingComment ? '（' + esc(t.ratingComment) + '）' : ''}`
          : '';
        const actions = st === 'WAITING'
          ? '<button class="btn sm" onclick="handoffAccept()">接入会话</button>'
          : (st === 'ACTIVE' ? '<div class="toolbar" style="margin:0"><button class="btn sm ghost" onclick="handoffTransfer()">转接其他客服</button></div>' : '');
        head.innerHTML = `<div class="ho-chat-title">
            <div><b>#${esc(t.id)} · ${esc(t.userName || ('用户 ' + (t.userId || '')))}</b>
              <span class="tag ${st === 'WAITING' ? 'yellow' : st === 'ACTIVE' ? 'green' : ''}">${statusLabel[st] || esc(st)}</span>
              <div class="muted">${esc(t.storeName || '')} · ${esc(triggerLabel[t.triggerType] || t.triggerType || '')} · ${fmt(t.createdAt)}${closedInfo}</div></div>
            ${actions}
          </div>`;
      }
      const body = $('#hoChatBody');
      const list = Array.isArray(data.messages) ? data.messages : [];
      if (body) {
        body.innerHTML = list.length ? list.map(m => {
          const role = m.role || 'assistant';
          return `<div class="ho-msg ${esc(role)}">
            <div class="ho-msg-who">${roleLabel[role] || esc(role)} · ${fmt(m.createdAt)}</div>
            <div class="ho-msg-bubble">${esc(m.content || '')}</div>
          </div>`;
        }).join('') : '<div class="empty">暂无消息</div>';
        body.scrollTop = body.scrollHeight;
      }
      const comp = $('#hoComposer');
      if (comp) comp.style.display = st === 'ACTIVE' ? 'flex' : 'none';
    }

    async function refreshMe() {
      try {
        const info = await api('/handoff/agent/me');
        if (!handoffUi) return;
        updateMe(info);
      } catch (e) {}
    }
    async function loadBox(quiet) {
      try {
        if (ui.box === 'history') {
          const h = ui.history;
          const params = new URLSearchParams();
          params.set('page', String(h.page || 1));
          params.set('size', String(h.size || 20));
          if (h.keyword) params.set('keyword', h.keyword);
          if (h.status) params.set('status', h.status);
          if (h.rating) params.set('rating', h.rating);
          const res = await api('/handoff/history?' + params.toString());
          if (!handoffUi) return;
          ui.tickets = (res && Array.isArray(res.list)) ? res.list : [];
          ui.history.total = Number((res && res.total) || 0);
          ui.history.page = Number((res && res.page) || h.page || 1);
          ui.history.size = Number((res && res.size) || h.size || 20);
          renderList();
          return;
        }
        const list = await api('/handoff/tickets?box=' + encodeURIComponent(ui.box));
        if (!handoffUi) return;
        ui.tickets = Array.isArray(list) ? list : [];
        renderList();
      } catch (e) { if (!quiet) toast(e.message); }
    }
    async function loadDetail(quiet) {
      if (!ui.activeId) return;
      const id = ui.activeId;
      try {
        const data = await api('/handoff/tickets/' + id);
        if (!handoffUi || ui.activeId !== id) return;
        renderChat(data);
      } catch (e) { if (!quiet) toast(e.message); }
    }
    function stopHeartbeat() { if (ui.hbTimer) { clearInterval(ui.hbTimer); ui.hbTimer = null; } }
    function startHeartbeat() {
      stopHeartbeat();
      ui.hbTimer = setInterval(async () => {
        if (!handoffUi) return;
        try {
          const info = await api('/handoff/agent/heartbeat', { method: 'POST' });
          if (!handoffUi) return;
          updateMe(info);
          if (!info.online) { stopHeartbeat(); toast('客服状态已下线，请重新上线'); }
        } catch (e) {}
      }, 15000);
    }
    async function pollRefresh() {
      if (!handoffUi) return;
      try {
        if (ui.online) {
          const mine = await api('/handoff/tickets?box=mine');
          if (!handoffUi) return;
          const mineList = Array.isArray(mine) ? mine : [];
          const fresh = mineList.find(t => !knownMineIds.has(t.id));
          mineList.forEach(t => knownMineIds.add(t.id));
          if (fresh) {
            ui.box = 'mine';
            ui.tickets = mineList;
            ui.activeId = fresh.id;
            renderList();
            await loadDetail(true);
            toast(`有新的转人工会话已分配给你：#${fresh.id}`);
          } else if (ui.box === 'mine') {
            ui.tickets = mineList;
            renderList();
          } else {
            await loadBox(true);
          }
          if (ui.activeId) await loadDetail(true);
        } else {
          await loadBox(true);
          if (ui.activeId) await loadDetail(true);
        }
      } catch (e) {}
    }
    function startPolling(interval) {
      if (ui.pollTimer) clearInterval(ui.pollTimer);
      ui.pollTimer = setInterval(pollRefresh, interval || 3000);
    }
    function connectAgentSocket() {
      if (!handoffUi || typeof WebSocket === 'undefined') return;
      const empId = claims.empId || (ui.me && ui.me.employeeId);
      if (!token || !empId) return;
      if (ui.ws && (ui.ws.readyState === 0 || ui.ws.readyState === 1)) return;
      const proto = location.protocol === 'https:' ? 'wss' : 'ws';
      let sock = null;
      try { sock = new WebSocket(`${proto}://${location.host}/ws/handoff/agent/${empId}?token=${encodeURIComponent(token)}`); } catch (e) { return; }
      ui.ws = sock;
      sock.onopen = () => {
        if (!handoffUi || ui.ws !== sock) return;
        ui.wsConnected = true;
        startPolling(15000);
      };
      sock.onmessage = (ev) => {
        if (!handoffUi || ui.ws !== sock) return;
        handleAgentSocket(ev && ev.data);
      };
      sock.onclose = () => {
        if (!handoffUi || ui.ws !== sock) return;
        ui.ws = null;
        ui.wsConnected = false;
        startPolling(3000);
        if (ui.wsRetry) clearTimeout(ui.wsRetry);
        ui.wsRetry = setTimeout(() => { connectAgentSocket(); }, 2000);
      };
      sock.onerror = () => {};
    }
    async function handleAgentSocket(raw) {
      let data = null;
      try { data = JSON.parse(raw); } catch (e) { return; }
      if (!data || !data.type || !handoffUi) return;
      const type = data.type;
      if (type === 'HANDOFF_MESSAGE') {
        const tid = Number(data.ticketId);
        if (ui.detail && ui.detail.ticket && Number(ui.detail.ticket.id) === tid && data.message) {
          const list = Array.isArray(ui.detail.messages) ? ui.detail.messages : [];
          if (!list.some(m => Number(m.id) === Number(data.message.id))) {
            list.push(data.message);
            ui.detail.messages = list;
            renderChat(ui.detail);
          }
        }
        await loadBox(true);
      } else if (type === 'HANDOFF_REMINDER') {
        if (data.message) toast(data.message);
        await loadDetail(true);
      } else if (type === 'HANDOFF_UPDATE') {
        await loadBox(true);
        if (ui.activeId) await loadDetail(true);
      } else if (type === 'TICKET_ASSIGNED') {
        const id = Number(data.ticketId);
        knownMineIds.add(id);
        if (id) {
          ui.box = 'mine';
          ui.activeId = id;
          const input = $('#hoInput'); if (input) input.value = '';
          await loadBox(true);
          await loadDetail(true);
          await refreshMe();
          toast(`有新的转人工会话已分配给你：#${id}`);
        }
      } else if (type === 'TICKET_REMOVED') {
        const id = Number(data.ticketId);
        knownMineIds.delete(id);
        if (ui.activeId === id) { ui.activeId = null; clearChat(); }
        await loadBox(true);
        await refreshMe();
      } else if (type === 'TICKET_CLOSED') {
        const id = Number(data.ticketId);
        if (ui.activeId === id) { ui.activeId = null; clearChat(); }
        await loadBox(true);
        await refreshMe();
      } else if (type === 'QUEUE_UPDATE') {
        ui.me.waitingCount = data.waitingCount == null ? ui.me.waitingCount : data.waitingCount;
        ui.me.onlineAgents = data.onlineAgents == null ? ui.me.onlineAgents : data.onlineAgents;
        ui.me.availableAgents = data.availableAgents == null ? ui.me.availableAgents : data.availableAgents;
        updateMe({});
      }
    }

    window.handoffOpenTicket = async (id) => {
      if (!handoffUi) return;
      ui.activeId = id;
      const input = $('#hoInput'); if (input) input.value = '';
      await loadDetail(false);
      renderList();
    };
    window.handoffAccept = async () => {
      if (!handoffUi || !ui.activeId) return;
      try {
        await api(`/handoff/tickets/${ui.activeId}/accept`, { method: 'POST' });
        knownMineIds.add(ui.activeId);
        toast('已接入会话');
        ui.box = 'mine';
        await loadBox(true);
        await loadDetail(false);
        await refreshMe();
        renderList();
      } catch (e) { toast(e.message); }
    };
    window.handoffTransfer = async () => {
      if (!handoffUi || !ui.activeId || ui.transferBusy) return;
      if (!confirm('确认将会话转接给其他在线客服？')) return;
      ui.transferBusy = true;
      try {
        await api(`/handoff/tickets/${ui.activeId}/transfer`, { method: 'POST' });
        toast('已转接给其他在线客服');
        ui.activeId = null;
        clearChat();
        await loadBox(true);
        await refreshMe();
      } catch (e) { toast(e.message); }
      finally { ui.transferBusy = false; }
    };
    window.hoSaveScope = async (employeeId) => {
      if (!handoffUi) return;
      const card = document.getElementById('scope-card-' + Number(employeeId));
      if (!card) return;
      const all = card.querySelector('input[data-kind="all"]');
      const merchantIds = [];
      const storeIds = [];
      if (!(all && all.checked)) {
        card.querySelectorAll('input[data-kind="merchant"]:checked').forEach(cb => merchantIds.push(Number(cb.value)));
        card.querySelectorAll('input[data-kind="store"]:checked').forEach(cb => storeIds.push(Number(cb.value)));
      }
      try {
        const data = await api('/handoff/scopes/' + Number(employeeId), { method: 'PUT', body: { merchantIds, storeIds } });
        if (!handoffUi) return;
        ui.scopes = data;
        renderScopeModal(data);
        toast('分配范围已保存');
      } catch (e) { toast(e.message); }
    };

    $('#hoToggle').onclick = async () => {
      if (!handoffUi) return;
      try {
        const info = await api(ui.online ? '/handoff/agent/offline' : '/handoff/agent/online', { method: 'POST' });
        updateMe(info);
        if (ui.online) { startHeartbeat(); toast('已上线，系统会自动分配等待工单'); }
        else { stopHeartbeat(); toast('已下线'); }
        await loadBox(true);
        await refreshMe();
        if (!ui.online) {
          ui.activeId = null;
          $('#hoChatHead').innerHTML = '<div class="muted">选择左侧工单开始会话</div>';
          $('#hoChatBody').innerHTML = '<div class="empty">暂未选择工单</div>';
          $('#hoComposer').style.display = 'none';
        }
      } catch (e) { toast(e.message); }
    };
    $('#hoRefresh').onclick = async () => { await loadBox(false); await refreshMe(); if (ui.activeId) await loadDetail(false); };
    const hoStatsBtn = $('#hoStatsBtn'); if (hoStatsBtn) hoStatsBtn.onclick = async () => { await openStatsPanel(); };
    const hoStatsBack = $('#hoStatsBack'); if (hoStatsBack) hoStatsBack.onclick = () => closeStatsPanel();
    const hoStatsRefresh = $('#hoStatsRefresh'); if (hoStatsRefresh) hoStatsRefresh.onclick = async () => { await loadStats(); };
    const hoStatsDays = $('#hoStatsDays'); if (hoStatsDays) hoStatsDays.onchange = async () => { ui.statsDays = Number(hoStatsDays.value) || 7; await loadStats(); };
    const hoScopeBtn = $('#hoScopeBtn'); if (hoScopeBtn) hoScopeBtn.onclick = async () => { await openScopeModal(); };
    document.querySelectorAll('.ho-tab').forEach(btn => {
      btn.onclick = async () => {
        if (!handoffUi) return;
        ui.box = btn.dataset.box || 'waiting';
        ui.activeId = null;
        clearChat();
        await loadBox(false);
        if (ui.box === 'mine') ui.tickets.forEach(t => knownMineIds.add(t.id));
        renderList();
      };
    });
    const histSearch = $('#hoHistSearch');
    if (histSearch) {
      histSearch.onclick = async () => {
        if (!handoffUi) return;
        ui.history.keyword = ($('#hoHistKeyword').value || '').trim();
        ui.history.status = $('#hoHistStatus').value || '';
        ui.history.rating = $('#hoHistRating').value || '';
        ui.history.page = 1;
        ui.box = 'history';
        ui.activeId = null;
        clearChat();
        await loadBox(false);
      };
    }
    const hoPrev = $('#hoPrev');
    if (hoPrev) {
      hoPrev.onclick = async () => {
        if (!handoffUi || ui.box !== 'history' || ui.history.page <= 1) return;
        ui.history.page -= 1;
        await loadBox(false);
      };
    }
    const hoNext = $('#hoNext');
    if (hoNext) {
      hoNext.onclick = async () => {
        if (!handoffUi || ui.box !== 'history') return;
        const pages = Math.max(1, Math.ceil((ui.history.total || 0) / (ui.history.size || 20)));
        if (ui.history.page >= pages) return;
        ui.history.page += 1;
        await loadBox(false);
      };
    }
    const doSend = async () => {
      if (!handoffUi || !ui.activeId) return;
      const el = $('#hoInput');
      const text = (el.value || '').trim();
      if (!text) return;
      try {
        await api(`/handoff/tickets/${ui.activeId}/messages`, { method: 'POST', body: { content: text } });
        el.value = '';
        await loadDetail(true);
        loadBox(true);
      } catch (e) { toast(e.message); }
    };
    $('#hoSend').onclick = doSend;
    $('#hoInput').addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); doSend(); } });
    $('#hoClose').onclick = async () => {
      if (!handoffUi || !ui.activeId) return;
      if (!confirm('确认结束本次人工会话？结束后用户会回到 AI 管家。')) return;
      try {
        await api(`/handoff/tickets/${ui.activeId}/close`, { method: 'POST', body: { reason: '客服结束会话' } });
        toast('会话已结束');
        ui.activeId = null;
        $('#hoChatHead').innerHTML = '<div class="muted">选择左侧工单开始会话</div>';
        $('#hoChatBody').innerHTML = '<div class="empty">暂未选择工单</div>';
        $('#hoComposer').style.display = 'none';
        await loadBox(true);
        await refreshMe();
      } catch (e) { toast(e.message); }
    };

    updateMe(ui.me);
    await loadBox(false);
    if (ui.online) {
      try {
        const mine = await api('/handoff/tickets?box=mine');
        const mineList = Array.isArray(mine) ? mine : [];
        mineList.forEach(t => knownMineIds.add(t.id));
        if (mineList.length && handoffUi) {
          ui.box = 'mine';
          ui.tickets = mineList;
          ui.activeId = mineList[0].id;
          renderList();
          await loadDetail(true);
        }
      } catch (e) {}
    }
    if (ui.online) startHeartbeat();
    startPolling(3000);
    connectAgentSocket();
  }

  function roleText(code) {
    return code === 'STORE_MANAGER' ? '店长' : code === 'STORE_STAFF' ? '店员' : (code || '—');
  }
  window.changeRole = async (id, current) => {
    const next = prompt('输入角色：STORE_MANAGER=店长，STORE_STAFF=店员', current || 'STORE_STAFF');
    if (!next) return;
    try { await api(`/store/accounts/${id}/role?roleCode=${encodeURIComponent(next)}`, { method: 'PUT' }); toast('角色已更新'); route(); }
    catch (e) { toast(e.message); }
  };
  window.resetPassword = async (id) => {
    const pwd = prompt('输入新密码（至少 3 位）');
    if (!pwd) return;
    try { await api(`/store/accounts/${id}/reset`, { method: 'POST', body: { password: pwd } }); toast('密码已重置'); }
    catch (e) { toast(e.message); }
  };
  window.toggleAccount = async (id, status) => {
    try { await api(`/store/accounts/${id}/status?status=${status}`, { method: 'PUT' }); toast('已更新'); route(); }
    catch (e) { toast(e.message); }
  };
  window.toggleCoupon = async (id, status) => {
    try { await api(`/coupon/templates/${id}/status?status=${status}`, { method: 'PUT' }); toast('已更新'); route(); }
    catch (e) { toast(e.message); }
  };

  $('#logout').onclick = (e) => {
    e.preventDefault();
    document.cookie = 'token=; path=/; max-age=0';
    location.href = '/#/login';
  };
  window.addEventListener('hashchange', route);
  route();
})();
