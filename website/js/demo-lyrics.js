/* 五种全屏歌词演示（对应 App 的 LyricStyle）+ TTML 逐字高亮
 * 示例歌词为本站原创文字。
 */
(function () {
  const S = window.Sonance;
  const LINES = [
    { t: 0, x: '作词：山水有清音', credit: true },
    { t: 1.6, x: '作曲：Sonance', credit: true },
    { t: 3.2, x: '编曲：林间', credit: true },
    { t: 4.8, x: '风从山那边过来', tr: 'The wind comes over the hill' },
    { t: 8.4, x: '把昨天的雨 吹成今天的云', tr: "Turning yesterday's rain into today's clouds" },
    { t: 12.0, x: '我把耳机摘下一半', tr: 'I take off half of my headphones' },
    { t: 15.6, x: '听见溪水 在练习换气', tr: 'And hear the creek practising its breath' },
    { t: 19.2, x: '不必丝 也不必竹', tr: 'No need for strings, no need for flutes' },
    { t: 22.8, x: '整座山 都在轻轻地唱', tr: 'The whole mountain is softly singing' },
    { t: 26.4, x: '你听 那是清音', tr: 'Listen, that is the clear sound' },
    { t: 30.0, x: '落在每一片叶子的背面', tr: 'Landing on the back of every leaf' },
    { t: 33.6, x: '（间奏）', credit: true }
  ];
  const LOOP = 37.2;
  const HINT = {
    classic: '经典列表：当前句放大高亮，其余行逐级变淡',
    vertical: '竖屏歌词：从右往左竖排，像翻一本诗集',
    ink: '宣纸诗笺：生宣纸底配水墨山峦与朱红清音印章，长按可导出「一纸诗笺」明信片',
    vinyl: '黑胶环形声轨：左侧半露旋转黑胶与光学唱针，歌词沿柔和弧轨轮转',
    poster: '动态海报声纹：右侧雕塑声纹带与 2× 潮流海报字重反差',
    crystal: '透明彩胶唱机：右上半透明磨砂水晶彩胶配线性追踪唱臂与 SIDE A 刻印',
    lake: '镜湖水波空间：58% 镜湖地平线与实时水波倒影涟漪'
  };
  const ts = t => `${String(Math.floor(t / 60)).padStart(2, '0')}:${String(Math.floor(t % 60)).padStart(2, '0')}`;

  S.onReady(() => {
    const stage = S.$('#lyStage');
    if (!stage) return;
    const tabs = S.$('#lyTabs');
    let style = 'classic', els = [], p = 3, t = 4.8, idx = 3, needLayout = true;

    function build() {
      stage.className = 'ly-stage glass ly-' + style;
      let pre = '';
      if (style === 'ink') pre = '<div class="ly-ink-mt" aria-hidden="true"></div><span class="ly-ink-seal" aria-hidden="true">清音</span>';
      if (style === 'vinyl') pre = '<div class="ly-disc" aria-hidden="true"><i></i></div><span class="ly-needle" aria-hidden="true"></span>';
      if (style === 'poster') pre = '<div class="ly-poster-bars" aria-hidden="true">' + Array.from({ length: 18 }, (_, i) => `<i style="--i:${i}"></i>`).join('') + '</div>';
      if (style === 'crystal') pre = '<div class="ly-crystal" aria-hidden="true"><i></i><b></b></div><span class="ly-arm" aria-hidden="true"></span>';
      if (style === 'lake') pre = '<div class="ly-lake-horizon" aria-hidden="true"><i></i><i></i><i></i></div>';
      stage.innerHTML = pre + `<p class="ly-hint">${HINT[style]}</p>` + LINES.map((l, k) => {
        const tag = (style === 'vinyl' || style === 'poster' || style === 'crystal')
          ? `<small>${ts(l.t)}${style === 'crystal' ? ' · SIDE A' : ''}</small>` : '';
        return `<div class="ly-line${l.credit ? ' credit' : ''}" data-k="${k}">${tag}<span>${l.x}</span>${l.tr ? `<em>${l.tr}</em>` : ''}</div>`;
      }).join('');
      els = S.$$('.ly-line', stage);
      needLayout = false;
      layout(true);
    }

    function layout(force) {
      const W = stage.clientWidth, H = stage.clientHeight;
      const small = W < 560;
      const disc = style === 'vinyl' && force ? S.$('.ly-disc', stage) : null;
      els.forEach((el, k) => {
        const d = k - p;
        const ad = Math.abs(d);
        const cur = k === idx;
        if (cur !== el.__cur || force) { el.classList.toggle('cur', cur); el.__cur = cur; }
        let tr = '', op = 1, blur = 0;
        if (style === 'classic' || style === 'ink') {
          const lh = small ? 48 : 60;
          const sc = cur ? 1 : 0.86;
          tr = `translate(-50%, -50%) translateY(${d * lh + (d > 0 ? 14 : 0)}px) scale(${sc})`;
          op = ad > 4.2 ? 0 : 1 - ad * 0.22;
        } else if (style === 'poster' || style === 'crystal') {
          const lh = small ? 54 : 66;
          const sc = cur ? 1.06 : 0.82;
          const yOff = style === 'crystal' ? 28 : 0;
          tr = `translate(0, -50%) translateY(${d * lh + yOff + (d > 0 ? 14 : 0)}px) scale(${sc})`;
          op = ad > 3.6 ? 0 : (cur ? 1 : Math.max(0.16, 0.72 - ad * 0.2));
        } else if (style === 'lake') {
          const lh = small ? 48 : 58;
          const sc = cur ? 1.02 : 0.84;
          tr = `translate(-50%, -50%) translateY(${d * lh - 26}px) scale(${sc})`;
          op = ad > 3.2 ? 0 : (cur ? 1 : Math.max(0.14, 0.78 - ad * 0.24));
          blur = cur ? 0 : Math.round(Math.min(3, ad * 1.1) * 2) / 2;
        } else if (style === 'vertical') {
          const cw = small ? 58 : 84;
          const extra = d > 0 ? 12 : d < 0 ? -12 : 0;
          tr = `translate(-50%, -50%) translateX(${(-d * cw - extra).toFixed(1)}px)`;
          op = ad > 4.2 ? 0 : 1 - ad * 0.22;
        } else if (style === 'vinyl') {
          const R = Math.min(H * 0.46, W * 0.42);
          const cx = -R * 0.38, cy = H / 2;
          const th = d * (small ? 15 : 12.5) * Math.PI / 180;
          const rl = R + (small ? 26 : 40);
          const x = cx + rl * Math.cos(th), y = cy + rl * Math.sin(th);
          tr = `translate(${x}px, ${y}px) rotate(${th}rad) translateY(-50%)`;
          op = ad > 5.5 ? 0 : 1 - ad * 0.16;
          if (disc) { disc.style.width = disc.style.height = (R * 2) + 'px'; disc.style.left = (cx - R) + 'px'; disc.style.top = (cy - R) + 'px'; }
        }
        el.style.transform = tr;
        el.style.opacity = op.toFixed(3);
        if (el.__blur !== blur || force) {
          el.__blur = blur;
          el.style.filter = blur > 0.05 ? `blur(${blur}px)` : '';
        }
      });
    }

    tabs.addEventListener('click', e => {
      const b = e.target.closest('button'); if (!b) return;
      S.$$('button', tabs).forEach(x => { x.classList.toggle('on', x === b); x.setAttribute('aria-selected', x === b); });
      style = b.dataset.style;
      build();
    });
    window.addEventListener('resize', () => layout(true));
    build();

    S.tick(dt => {
      if (S.motionOn) t = (t + dt) % LOOP;
      let n = 0;
      LINES.forEach((l, k) => { if (t >= l.t) n = k; });
      if (n !== idx) {
        if (n < idx) p = n - 1; // 循环回到开头时只滑一行，不倒卷整段
        idx = n;
        needLayout = true;
      }
      if (Math.abs(p - idx) >= 0.002) {
        p = S.approach(p, idx, 7, dt);
        if (Math.abs(p - idx) < 0.002) p = idx;
        needLayout = true;
      }
      if (needLayout) {
        needLayout = false;
        layout(false);
      }
    }, stage);

    /* ---------- TTML 逐字 ---------- */
    const box = S.$('#ttml');
    if (box) {
      const words = ['听', '见', '溪', '水', ' ', '在', '练', '习', '换', '气'];
      const dur = [0.32, 0.32, 0.36, 0.5, 0.2, 0.28, 0.32, 0.32, 0.38, 0.9];
      let acc = 0;
      const spans = words.map((w, i) => { const b = acc; acc += dur[i]; return { w, b, e: acc }; });
      const total = acc + 1.4;
      box.innerHTML = spans.map(s => `<span>${s.w === ' ' ? '&nbsp;' : s.w}</span>`).join('');
      S.$('#ttmlTr').textContent = 'And hear the creek practising its breath';
      const sp = S.$$('span', box);
      let tt = 0;
      S.tick(dt => {
        if (!S.motionOn) return;
        tt = (tt + dt) % total;
        spans.forEach((s, i) => {
          const k = S.clamp((tt - s.b) / (s.e - s.b), 0, 1);
          if (sp[i].__k === k) return;
          sp[i].__k = k;
          sp[i].style.setProperty('--p', (k * 100).toFixed(1) + '%');
          sp[i].style.transform = k > 0 && k < 1 ? `translateY(${(-2.5 * Math.sin(Math.PI * k)).toFixed(2)}px)` : '';
        });
      }, box);
    }
  });
})();
