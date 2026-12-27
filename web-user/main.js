// #ifdef H5
// 桌面浏览器自动进入手机壳预览，避免把 750rpx 的移动页硬拉成宽屏
if (window.self === window.top && window.innerWidth > 480 && !/[?&]embed=1/.test(location.search)) {
  var pcBase = location.pathname.indexOf('/user/') === 0 ? '/user' : ''
  location.replace(pcBase + '/static/pc.html')
}
// #endif

import Vue from 'vue'
import App from './App'
import store from './store'
import "@/styles/common.scss"
// 1
Vue.config.productionTip = false
Vue.prototype.$store = store

App.mpType = 'app'

const app = new Vue({
	store,
    ...App
})
app.$mount()
