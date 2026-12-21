// jsdom 环境补齐：NScrollbar 暴露的 scrollTo、焦点跟随用的 scrollIntoView 在 jsdom 缺失，仅测试环境 polyfill。
if (typeof Element !== 'undefined' && !Element.prototype.scrollTo) {
  Element.prototype.scrollTo = function scrollTo(): void {
    /* no-op in jsdom */
  }
}
if (typeof Element !== 'undefined' && !Element.prototype.scrollIntoView) {
  Element.prototype.scrollIntoView = function scrollIntoView(): void {
    /* no-op in jsdom */
  }
}
