// node render-stills.cjs   ->  docs/media/hero-{light,dark}.png, docs/media/store/1..6.png
const { chromium } = require('playwright');
const path = require('path'), fs = require('fs');
const media = path.resolve(__dirname, '../../docs/media');
(async () => {
  fs.mkdirSync(path.join(media, 'store'), { recursive: true });
  const browser = await chromium.launch();
  const open = async (file, width, height, deviceScaleFactor) => {
    const p = await browser.newPage({ viewport: { width, height }, deviceScaleFactor });
    await p.goto('file://' + path.join(__dirname, file), { waitUntil: 'networkidle' });
    await p.evaluate(() => document.fonts.ready);
    return p;
  };
  const hero = await open('hero.html', 1600, 800, 2);
  for (const theme of ['light', 'dark']) {
    await hero.evaluate((t) => { document.documentElement.dataset.theme = t; }, theme);
    await hero.screenshot({ path: path.join(media, `hero-${theme}.png`) });
  }
  const store = await open('store.html', 7740, 2796, 1);
  for (let i = 0; i < 6; i++) await store.screenshot({ path: path.join(media, 'store', `${i + 1}.png`), clip: { x: i * 1290, y: 0, width: 1290, height: 2796 } });
  await browser.close();
})();
