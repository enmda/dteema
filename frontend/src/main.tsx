import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { app } from './core/app';
import './styles.css';
import { Root } from './ui/Root';

void app.start();

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Root />
  </StrictMode>,
);
