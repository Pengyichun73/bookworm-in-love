export const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
export const uploadBaseUrl = (import.meta.env.VITE_UPLOAD_BASE_URL || apiBaseUrl).replace(/\/$/, '');
export const isDemoMode = !apiBaseUrl;
export const studyEnabled = !isDemoMode && import.meta.env.VITE_STUDY_ENABLED === 'true';
export const studyStatistics = studyEnabled && import.meta.env.VITE_STUDY_STATISTICS_ENABLED === 'true';
export const studyOfflineSync = studyEnabled && import.meta.env.VITE_STUDY_OFFLINE_SYNC_ENABLED === 'true';
export const demoAudioUrl = (import.meta.env.VITE_DEMO_AUDIO_URL || '').trim();
