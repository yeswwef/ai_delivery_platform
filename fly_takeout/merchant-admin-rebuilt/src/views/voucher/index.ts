// 团购核销组件（由原运行时 voucher-admin.js 迁入重建工程）
const VoucherAdmin: any = (function () {
  function readToken() {
    var m = document.cookie.match(/(?:^|;\s*)token=([^;]+)/);
    return m ? decodeURIComponent(m[1]) : '';
  }

  function request(path, options) {
    options = options || {};
    var headers = options.headers || {};
    headers['token'] = readToken();
    if (options.body) headers['Content-Type'] = 'application/json';
    return fetch(path, {
      method: options.method || 'GET',
      headers: headers,
      body: options.body
    }).then(function (res) {
      if (res.status === 401) {
        window.location.href = '/#/login';
        throw new Error('登录已过期，请重新登录');
      }
      return res.json();
    });
  }

  var VoucherAdmin = {
    name: 'VoucherAdmin',
    data: function () {
      return {
        code: '',
        keyword: '',
        loading: false,
        result: null,
        logs: [],
        total: 0,
        page: 1,
        pageSize: 10
      };
    },
    mounted: function () {
      this.loadLogs();
    },
    methods: {
      notify: function (type, text) {
        if (this.$message && this.$message[type]) this.$message[type](text);
      },
      verify: function () {
        var self = this;
        var code = (this.code || '').trim().toUpperCase();
        if (!code) {
          this.notify('warning', '请输入券码');
          return;
        }
        this.loading = true;
        this.result = null;
        request('/api/group/voucher/verify', {
          method: 'POST',
          body: JSON.stringify({ code: code })
        }).then(function (res) {
          if (res.code === 1) {
            self.result = {
              ok: true,
              title: '核销成功',
              message: res.data.message || '券码已核销，记录已写入数据库',
              voucher: res.data
            };
            self.code = '';
            self.notify('success', '核销成功');
            self.page = 1;
            self.loadLogs();
          } else {
            self.result = { ok: false, title: '核销失败', message: res.msg || '券码无效或已核销' };
            self.notify('error', res.msg || '核销失败');
            self.loadLogs();
          }
        }).catch(function (err) {
          self.result = { ok: false, title: '核销失败', message: err.message || '网络异常' };
        }).finally(function () {
          self.loading = false;
        });
      },
      loadLogs: function () {
        var self = this;
        var q = '/api/group/voucher/logs?page=' + this.page + '&pageSize=' + this.pageSize +
          '&keyword=' + encodeURIComponent(this.keyword || '');
        request(q).then(function (res) {
          if (res.code === 1) {
            self.logs = res.data.records || [];
            self.total = res.data.total || 0;
          } else {
            self.notify('error', res.msg || '加载核销记录失败');
          }
        }).catch(function () {});
      },
      search: function () {
        this.page = 1;
        this.loadLogs();
      },
      prev: function () {
        if (this.page > 1) {
          this.page--;
          this.loadLogs();
        }
      },
      next: function () {
        if (this.page * this.pageSize < this.total) {
          this.page++;
          this.loadLogs();
        }
      }
    },
    render: function (h) {
      var self = this;
      var successCount = this.logs.filter(function (x) { return x.result === 'SUCCESS'; }).length;
      var failCount = this.logs.filter(function (x) { return x.result === 'FAIL'; }).length;

      function logRow(row) {
        var ok = row.result === 'SUCCESS';
        return h('tr', { key: row.id }, [
          h('td', { staticClass: 'va-time' }, row.verifyTime || '-'),
          h('td', [h('span', { staticClass: 'va-code' }, row.code || '-')]),
          h('td', row.setmealName || '-'),
          h('td', { staticClass: 'va-order' }, row.orderNumber || '-'),
          h('td', row.operatorName || '-'),
          h('td', [h('span', { staticClass: ['va-tag', ok ? 'is-ok' : 'is-fail'] }, ok ? '成功' : '失败')]),
          h('td', { staticClass: 'va-msg' }, row.message || '-')
        ]);
      }

      return h('div', { staticClass: 'voucher-admin' }, [
        h('div', { staticClass: 'va-header' }, [
          h('div', [
            h('h2', { staticClass: 'va-title' }, '团购核销'),
            h('p', { staticClass: 'va-sub' }, '输入券码完成到店核销；所有核销结果都会写入 voucher_verify_log。')
          ]),
          h('div', { staticClass: 'va-badge' }, 'P2 · 团购')
        ]),

        h('div', { staticClass: 'va-top' }, [
          h('div', { staticClass: 'va-card va-verify-card' }, [
            h('div', { staticClass: 'va-card-head' }, [
              h('span', { staticClass: 'va-card-title' }, '券码核销'),
              h('span', { staticClass: 'va-hint' }, '支持扫码枪 / 手动输入')
            ]),
            h('div', { staticClass: 'va-input-row' }, [
              h('input', {
                staticClass: 'va-input',
                attrs: { placeholder: '请输入团购券码，例如 GDJU23GD5W2', maxlength: 32 },
                domProps: { value: this.code },
                on: {
                  input: function (e) { self.code = e.target.value; },
                  keyup: function (e) { if (e.key === 'Enter') self.verify(); }
                }
              }),
              h('button', {
                staticClass: 'va-btn',
                attrs: { disabled: this.loading },
                on: { click: this.verify }
              }, this.loading ? '核销中…' : '立即核销')
            ]),
            this.result ? h('div', { class: ['va-result', this.result.ok ? 'is-ok' : 'is-fail'] }, [
              h('div', { staticClass: 'va-result-title' }, this.result.title),
              h('div', { staticClass: 'va-result-msg' }, this.result.message),
              this.result.voucher ? h('div', { staticClass: 'va-result-meta' }, [
                h('span', '券码：' + (this.result.voucher.code || '')),
                h('span', '套餐：' + (this.result.voucher.setmealName || '')),
                h('span', '订单：' + (this.result.voucher.orderNumber || ''))
              ]) : null
            ]) : null
          ]),

          h('div', { staticClass: 'va-card va-stat-card' }, [
            h('div', { staticClass: 'va-card-title' }, '核销概览'),
            h('div', { staticClass: 'va-stats' }, [
              h('div', { staticClass: 'va-stat' }, [
                h('b', String(this.total)),
                h('span', '记录总数')
              ]),
              h('div', { staticClass: 'va-stat' }, [
                h('b', { staticClass: 'ok' }, String(successCount)),
                h('span', '本页成功')
              ]),
              h('div', { staticClass: 'va-stat' }, [
                h('b', { staticClass: 'fail' }, String(failCount)),
                h('span', '本页失败')
              ])
            ]),
            h('div', { staticClass: 'va-note' }, '重复核销、过期券、无效券都会记录失败原因，便于追溯。')
          ])
        ]),

        h('div', { staticClass: 'va-card' }, [
          h('div', { staticClass: 'va-card-head va-log-head' }, [
            h('span', { staticClass: 'va-card-title' }, '核销记录'),
            h('div', { staticClass: 'va-search' }, [
              h('input', {
                staticClass: 'va-input va-search-input',
                attrs: { placeholder: '搜券码 / 订单号' },
                domProps: { value: this.keyword },
                on: {
                  input: function (e) { self.keyword = e.target.value; },
                  keyup: function (e) { if (e.key === 'Enter') self.search(); }
                }
              }),
              h('button', { staticClass: 'va-btn va-btn-ghost', on: { click: this.search } }, '查询'),
              h('button', { staticClass: 'va-btn va-btn-ghost', on: { click: this.loadLogs } }, '刷新')
            ])
          ]),
          h('div', { staticClass: 'va-table-wrap' }, [
            h('table', { staticClass: 'va-table' }, [
              h('thead', [
                h('tr', [
                  h('th', '核销时间'),
                  h('th', '券码'),
                  h('th', '套餐'),
                  h('th', '订单号'),
                  h('th', '操作人'),
                  h('th', '结果'),
                  h('th', '说明')
                ])
              ]),
              h('tbody', this.logs.length ? this.logs.map(logRow) : [
                h('tr', [h('td', { staticClass: 'va-empty', attrs: { colspan: 7 } }, '暂无核销记录')])
              ])
            ])
          ]),
          h('div', { staticClass: 'va-pager' }, [
            h('span', '共 ' + this.total + ' 条'),
            h('div', [
              h('button', { staticClass: 'va-page-btn', attrs: { disabled: this.page <= 1 }, on: { click: this.prev } }, '上一页'),
              h('span', { staticClass: 'va-page-now' }, this.page),
              h('button', { staticClass: 'va-page-btn', attrs: { disabled: this.page * this.pageSize >= this.total }, on: { click: this.next } }, '下一页')
            ])
          ])
        ])
      ]);
    }
  };

  return VoucherAdmin;
})();

export default VoucherAdmin;
