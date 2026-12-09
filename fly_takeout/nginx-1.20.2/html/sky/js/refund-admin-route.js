// 商户端“退款审批”路由组件：复用独立页，嵌入 SPA 内容区
window.RefundAdmin = {
  name: 'RefundAdmin',
  render: function (h) {
    return h('iframe', {
      attrs: { src: '/refund-admin.html?embed=1' },
      style: { width: '100%', height: 'calc(100vh - 50px)', border: '0', display: 'block', background: '#f5f6f8' }
    })
  }
}
