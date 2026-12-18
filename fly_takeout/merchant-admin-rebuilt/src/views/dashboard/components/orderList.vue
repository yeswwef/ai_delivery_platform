// Generated wrapper: combines recovered TS script with the compiled render function.
import Script from './orderList.script'
import { render, staticRenderFns } from './orderList.render.js'
const Comp = (Script && Script.__esModule) ? Script.default : Script
const opts = (typeof Comp === 'function' && Comp.options) ? Comp.options : Comp
if (opts) {
  if (!opts.render) {
    opts.render = render
    opts.staticRenderFns = staticRenderFns
  }
  if (!opts._scopeId) { opts._scopeId = 'data-v-7afbbb1e' }
}
export default Comp
