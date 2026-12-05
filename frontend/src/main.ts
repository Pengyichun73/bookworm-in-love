import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import router from './router';
import { useLibraryStore } from './stores/library';
import { installErrorHandling } from './utils/errors';
import { installMotionVisibility } from './utils/motion';
import './spotify.css';

const app = createApp(App);
const removeMotionVisibility = installMotionVisibility();
const pinia = createPinia();
app.use(pinia);
const library = useLibraryStore(pinia);
const removeErrorHandling = installErrorHandling(app, (message, traceId) => library.notify(message, { kind: 'error', traceId }));
if (import.meta.hot) import.meta.hot.dispose(removeErrorHandling);
if (import.meta.hot) import.meta.hot.dispose(removeMotionVisibility);
app.use(router).mount('#app');
