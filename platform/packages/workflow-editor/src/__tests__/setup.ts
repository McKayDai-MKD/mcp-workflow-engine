// Vitest global setup for jsdom environment
// jsdom does not implement ResizeObserver, which ReactFlow requires
class ResizeObserverMock {
  observe() {}
  unobserve() {}
  disconnect() {}
}

global.ResizeObserver = ResizeObserverMock as any;

// jsdom's DataTransfer may not implement setData/getData properly
if (typeof DataTransfer !== "undefined") {
  const origDataTransfer = DataTransfer;
  // Ensure DataTransfer has setData and getData
  if (!origDataTransfer.prototype.setData) {
    origDataTransfer.prototype.setData = function (format: string, data: string) {
      (this as any)._data = (this as any)._data || {};
      (this as any)._data[format] = data;
    };
  }
  if (!origDataTransfer.prototype.getData) {
    origDataTransfer.prototype.getData = function (format: string) {
      return ((this as any)._data || {})[format] || "";
    };
  }
}
