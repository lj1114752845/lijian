const { contextBridge, ipcRenderer } = require('electron')

contextBridge.exposeInMainWorld('browserShell', {
  minimize: () => ipcRenderer.send('window:minimize'),
  toggleMaximize: () => ipcRenderer.send('window:toggle-maximize'),
  close: () => ipcRenderer.send('window:close'),

  // 标签页模型在主进程（WindowModel），外壳只发命令、收快照
  createTab: () => ipcRenderer.invoke('tabs:create'),
  activateTab: (tabId) => ipcRenderer.invoke('tabs:activate', tabId),
  closeTab: (tabId) => ipcRenderer.invoke('tabs:close', tabId),
  retryTab: (tabId) => ipcRenderer.invoke('tabs:retry', tabId),
  showTabList: (position) => ipcRenderer.invoke('tabs:show-list', position),
  onTabListClosed: (handler) => ipcRenderer.on('tab-list:closed', () => handler()),
  sendShortcut: (payload) => ipcRenderer.send('tab-shortcut', payload),
  reportContentBounds: (bounds) => ipcRenderer.send('layout:content-bounds', bounds),
  onTabsChanged: (handler) => ipcRenderer.on('tabs:changed', (_event, snapshot) => handler(snapshot))
})
