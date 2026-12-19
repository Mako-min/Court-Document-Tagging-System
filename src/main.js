import { createApp } from 'vue';
import './styles.css';

if (import.meta.env.MODE === 'demo') {
  Promise.all([import('./App.vue'), import('./router')]).then(([app, router]) =>
    createApp(app.default).use(router.default).mount('#app'),
  );
} else {
  import('./online/start.js').then(({ start }) => start(createApp));
}
