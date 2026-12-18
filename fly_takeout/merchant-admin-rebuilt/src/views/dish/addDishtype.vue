// Generated wrapper: combines recovered TS script with the compiled render function.
import Script from './addDishtype.script'
import { render, staticRenderFns } from './addDishtype.render.js'
const Comp = (Script && Script.__esModule) ? Script.default : Script
const opts = (typeof Comp === 'function' && Comp.options) ? Comp.options : Comp
if (opts) {
  if (!opts.render) {
    opts.render = render
    opts.staticRenderFns = staticRenderFns
  }
  if (!opts._scopeId) { opts._scopeId = 'data-v-010ae246' }
}
export default Comp
