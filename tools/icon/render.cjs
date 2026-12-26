// Turns branding/*.svg into the PNG files: node tools/icon/render.cjs
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const dir = path.resolve(__dirname, '../../branding');
const icon = (name, size, radius, extra = '') => `<div style="width:${size}px;height:${size}px;border-radius:${radius};overflow:hidden;${extra}">${fs.readFileSync(path.join(dir, name + '.svg'), 'utf8')}</div>`;
(async () => {
  const browser = await chromium.launch();
  const shoot = async (file, width, height, scale, html) => {
    const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: scale });
    await page.setContent(`<style>body{margin:0;display:flex;align-items:center;justify-content:center;gap:36px;height:${height}px;background:#16141d}svg{display:block}</style>${html}`);
    await page.screenshot({ path: path.join(dir, file) });
  };
  await shoot('picsift_icon_512.png', 512, 512, 1, icon('picsift_icon', 512, 0));
  await shoot('picsift_icon_sizes.png', 1000, 360, 2, icon('picsift_icon', 260, '24%') + icon('picsift_icon', 150, '50%') + icon('picsift_icon', 72, '50%')
    + icon('picsift_icon', 36, '50%') + icon('picsift_icon_themed', 150, '50%', 'background:#3b3654'));
  await browser.close();
})();
