import { createApp as create_app } from 'vue';
import {
  createRouter as create_router,
  createWebHashHistory as create_web_hash_history
} from 'vue-router';
import App from './App.vue';
import Home from './views/Home.vue';
import Settings from './views/Settings.vue';
import About from './views/About.vue';
import './sapphire.css';
import { initialize } from './state.js';
import { language, supported, use_words } from './words.js';
import words from '../../src/main/words.txt?raw';

use_words(words);
// used until the launcher's own setting arrives.
language.value = supported(navigator.language);
const router = create_router({
  history: create_web_hash_history(),
  routes: [
    {
      path: '/',
      component: Home
    },
    {
      path: '/settings',
      component: Settings
    },
    {
      path: '/about',
      component: About
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/'
    }
  ]
});
create_app(App).use(router).mount('#app');
void initialize(router);
