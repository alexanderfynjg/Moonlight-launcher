import React from 'react'
import ReactDOM from 'react-dom/client'
import App from './App'
import { RecorderFloatingHud } from './components/ScreenRecorder'
import './styles/index.css'

if (import.meta.env.PROD) {
  window.addEventListener('keydown', e => {
    const key = e.key.toUpperCase()
    if (
      key === 'F12' ||
      (e.ctrlKey && e.shiftKey && (key === 'I' || key === 'J' || key === 'C')) ||
      (e.ctrlKey && key === 'U')
    ) {
      e.preventDefault()
      e.stopPropagation()
    }
  }, true)

  window.addEventListener('contextmenu', e => {
    const target = e.target as HTMLElement | null
    if (!target) {
      e.preventDefault()
      return
    }
    // Preserve right-click on text inputs and the Screen Recorder icon button
    if (target.closest('input, textarea, [data-allow-context="1"], [title*="Screen Recorder"]')) {
      return
    }
    e.preventDefault()
  })
}

const isRecorderHud = window.location.search.includes('window=recorder-hud')

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    {isRecorderHud ? <RecorderFloatingHud /> : <App />}
  </React.StrictMode>,
)
