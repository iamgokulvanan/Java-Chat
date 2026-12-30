/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        wa: {
          teal: '#008069',
          green: '#00a884',
          badge: '#25d366',
          bubble: '#d9fdd3',
          darkBubble: '#005c4b',
          wall: '#efeae2',
          darkWall: '#0b141a',
          panel: '#f0f2f5',
          darkPanel: '#202c33',
          darkBg: '#111b21',
        },
      },
    },
  },
  plugins: [],
};
