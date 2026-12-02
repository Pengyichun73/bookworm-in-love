import { apiBaseUrl, uploadBaseUrl } from '../config';

export const BASE_URL = apiBaseUrl;
export const BASE_UPLOAD_URL = uploadBaseUrl;
export const WebSocket_BASE_URL = import.meta.env.VITE_WEBSOCKET_BASE_URL || `${apiBaseUrl.replace(/^http/, 'ws')}/api/websocket`;
