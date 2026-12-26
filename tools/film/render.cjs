// Renders film.html frame by frame at an exact 60 fps.
//   node render.cjs out.mp4            whole film, four browser pages in parallel
//   node render.cjs sheet out.jpg 1,4  only the given seconds, as stills
const { chromium } = require('playwright');
const { spawnSync } = require('child_process');
const fs = require('fs'), os = require('os'), path = require('path');
const FPS = 60, WORKERS = 4;
(async () => {
  const sheet = process.argv[2] === 'sheet';
  const out = path.resolve(process.argv[sheet ? 3 : 2]);
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'film-'));
  const browser = await chromium.launch();
  const probe = await browser.newPage();
  await probe.goto('file://' + path.resolve(__dirname, 'film.html'));
  const total = Math.round(await probe.evaluate(() => DURATION) * FPS);
  const times = sheet ? process.argv[4].split(',').map(Number) : Array.from({ length: total }, (_, i) => i / FPS);
  await Promise.all(Array.from({ length: WORKERS }, async (_, w) => {
    const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
    await page.goto('file://' + path.resolve(__dirname, 'film.html'), { waitUntil: 'networkidle' });
    await page.evaluate(() => document.fonts.ready);
    for (let i = w; i < times.length; i += WORKERS) {
      await page.evaluate((t) => seek(t), times[i]);
      await page.screenshot({ path: path.join(dir, `${String(i).padStart(5, '0')}.jpg`), type: 'jpeg', quality: 95 });
    }
  }));
  await browser.close();
  const input = ['-loglevel', 'error', '-y', '-framerate', String(FPS), '-i', path.join(dir, '%05d.jpg')];
  spawnSync('ffmpeg', sheet ? [...input, '-vf', `scale=640:-1,tile=3x${Math.ceil(times.length / 3)}`, '-frames:v', '1', out]
    : [...input, '-vf', 'scale=out_color_matrix=bt709:out_range=tv', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709',
      '-c:v', 'libx264', '-preset', 'medium', '-crf', '17', '-pix_fmt', 'yuv420p', '-movflags', '+faststart', out], { stdio: 'inherit' });
  fs.rmSync(dir, { recursive: true });
})();
