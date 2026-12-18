import Vue from 'vue'
import App from './App'

// #ifdef H5
if (typeof window !== 'undefined' && window.self === window.top && window.innerWidth > 480 && !/[?&]embed=1/.test(window.location.search)) {
  const path = window.location.pathname || '/'
  const base = path.indexOf('/rider') === 0 ? '/rider/' : '/'
  window.location.replace(base + 'static/pc.html')
}
// #endif

Vue.config.productionTip = false

App.mpType = 'app'

const app = new Vue({
  ...App
})
app.$mount()
