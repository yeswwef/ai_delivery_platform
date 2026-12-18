// Generated wrapper: combines recovered TS script with the compiled render function.
import Script from './turnoverStatistics.script'
import { render, staticRenderFns } from './turnoverStatistics.render.js'
const Comp = (Script && Script.__esModule) ? Script.default : Script
const opts = (typeof Comp === 'function' && Comp.options) ? Comp.options : Comp
if (opts) {
  if (!opts.render) {
    opts.render = render
    opts.staticRenderFns = staticRenderFns
  }
}
export default Comp
