// 基础请求路径
export const BASE_URL = import.meta.env.VITE_API_BASE_URL || (import.meta.env.PROD ? "" : "http://localhost:8500")
// 基础上传路径
export const BASE_UPLOAD_URL = import.meta.env.VITE_UPLOAD_BASE_URL || BASE_URL
// webSocket基础路径
const websocketOrigin = BASE_URL || (typeof location === "undefined" ? "" : location.origin)
export const WebSocket_BASE_URL = import.meta.env.VITE_WEBSOCKET_BASE_URL || `${websocketOrigin.replace(/^http/, "ws")}/api/websocket`
// 基础请求路径
// export const BASE_URL = "http://127.0.0.1:8500"
// // 基础上传路径
// export const BASE_UPLOAD_URL = "http://127.0.0.1:8500"
// // webSocket基础路径
// export const WebSocket_BASE_URL = "ws://127.0.0.1:8500/api/websocket"
