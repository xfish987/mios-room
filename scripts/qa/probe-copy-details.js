(async () => {
  const clipboard = navigator.clipboard || {};
  try {
    Object.defineProperty(clipboard, 'writeText', { configurable: true, value: async (text) => { window.__mioCopied = text; } });
  } catch (error) { return 'patch failed: ' + error.message; }
  const button = Array.from(document.querySelectorAll('button')).find(node => node.textContent && node.textContent.includes('Copy failure details'));
  if (!button) return 'button not found';
  button.click();
  await new Promise(resolve => setTimeout(resolve, 1200));
  return (window.__mioCopied || 'nothing copied').slice(0, 4000);
})()
