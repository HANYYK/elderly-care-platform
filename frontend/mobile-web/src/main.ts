import { createApp } from 'vue';
import { createPinia } from 'pinia';
import Vant from 'vant';
import 'vant/lib/index.css';

import App from './App.vue';
import router from './router';
import './styles/elder-theme.css';
import './styles/family-theme.css';
import './styles/worker-theme.css';

const app = createApp(App);

app.use(createPinia());
app.use(router);
app.use(Vant);

app.mount('#app');
