/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/renderer/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        mvx: {
          bg: '#09090B',
          secondary: '#111114',
          card: '#18181B',
          purple: '#8B5CF6',
          purple2: '#A855F7',
          blue: '#D4D4D8',
          success: '#22C55E',
          text: '#FAFAFA',
          muted: '#A1A1AA',
        },
      },
      fontFamily: {
        sans: ['Inter', 'Segoe UI', 'system-ui', '-apple-system', 'sans-serif'],
        minevex: ['MinevexClient', 'Inter', 'sans-serif'],
        mono: ['JetBrains Mono', 'Consolas', 'monospace'],
      },
    },
  },
  plugins: [],
}
