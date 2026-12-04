import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import router from './router';
import { useLibraryStore } from './stores/library';
import { installErrorHandling } from './utils/errors';
import './spotify.css';

const app = createApp(App);
const pinia = createPinia();
app.use(pinia);
const library = useLibraryStore(pinia);
const removeErrorHandling = installErrorHandling(app, (message, traceId) => library.notify(message, { kind: 'error', traceId }));
if (import.meta.hot) import.meta.hot.dispose(removeErrorHandling);
app.use(router).mount('#app');
