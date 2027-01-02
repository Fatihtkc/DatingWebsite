import { createElement, StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import '@fontsource-variable/fraunces';
import '@fontsource-variable/figtree';
import './styles/index.css';
import { loadLanguage } from './i18n';

const container = document.getElementById('root');
if (!container) throw new Error('Root element #root not found');
const root = createRoot(container);

// The language first: lists and validation rules translate their texts while their modules load. Without its file the
// application starts in English.
void loadLanguage()
  .catch(() => undefined)
  .then(() => import('./app/providers'))
  .then(({ AppProviders }) => root.render(createElement(StrictMode, null, createElement(AppProviders))));
