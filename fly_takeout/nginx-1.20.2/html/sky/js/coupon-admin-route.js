// 商户端“优惠券管理”路由：复用独立页，嵌入 SPA 内容区
window.CouponAdmin = {
  name: 'CouponAdmin',
  render: function (h) {
    return h('iframe', {
      attrs: { src: '/coupon-admin.html?embed=1' },
      style: { width: '100%', height: 'calc(100vh - 50px)', border: '0', display: 'block', background: '#f5f6f8' }
    })
  }
}
