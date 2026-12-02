export const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
export const uploadBaseUrl = (import.meta.env.VITE_UPLOAD_BASE_URL || apiBaseUrl).replace(/\/$/, '');
export const isDemoMode = !apiBaseUrl;
export const demoAudioUrl = import.meta.env.VITE_DEMO_AUDIO_URL || 'https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3';
