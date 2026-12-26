import * as THREE from 'three';

function createCanvas(width = 1024, height = width): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d')!;
  return [canvas, ctx];
}

function finalizeColorTexture(
  canvas: HTMLCanvasElement,
  maxAnisotropy: number,
): THREE.CanvasTexture {
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = Math.min(8, maxAnisotropy);
  tex.needsUpdate = true;
  return tex;
}

function roundRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number,
) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.arcTo(x + w, y, x + w, y + h, r);
  ctx.arcTo(x + w, y + h, x, y + h, r);
  ctx.arcTo(x, y + h, x, y, r);
  ctx.arcTo(x, y, x + w, y, r);
  ctx.closePath();
}

function drawPill(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  bg: string,
  border: string,
  textColor: string,
  text: string,
  font = '700 20px monospace',
) {
  ctx.fillStyle = bg;
  roundRect(ctx, x, y, w, h, Math.min(10, h / 2));
  ctx.fill();
  ctx.strokeStyle = border;
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.fillStyle = textColor;
  ctx.font = font;
  ctx.textAlign = 'center';
  ctx.fillText(text, x + w / 2, y + h / 2 + 7);
  ctx.textAlign = 'left';
}

/** Brushed dark anodized metal roughness variation map (linear data texture) */
export function createBrushedRoughnessTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const size = 512;
  const [canvas, ctx] = createCanvas(size);
  ctx.fillStyle = '#484848';
  ctx.fillRect(0, 0, size, size);

  for (let y = 0; y < size; y += 2) {
    const shade = 52 + Math.floor(Math.sin(y * 0.27) * 14 + Math.cos(y * 1.13) * 10);
    ctx.fillStyle = `rgb(${shade},${shade},${shade})`;
    ctx.fillRect(0, y, size, 1.5);
  }
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.NoColorSpace;
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.repeat.set(2, 2);
  tex.anisotropy = Math.min(8, maxAnisotropy);
  tex.needsUpdate = true;
  return tex;
}

/** Soft radial glow/shadow plane texture placed beneath the floating prism */
export function createContactGlowTexture(): THREE.CanvasTexture {
  const size = 512;
  const [canvas, ctx] = createCanvas(size);
  const grad = ctx.createRadialGradient(size / 2, size / 2, 10, size / 2, size / 2, size / 2);
  grad.addColorStop(0, 'rgba(255, 255, 255, 0.56)');
  grad.addColorStop(0.3, 'rgba(255, 255, 255, 0.22)');
  grad.addColorStop(0.65, 'rgba(255, 255, 255, 0.05)');
  grad.addColorStop(1, 'rgba(255, 255, 255, 0.0)');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, size, size);
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.needsUpdate = true;
  return tex;
}

function drawHeroCoreBackground(ctx: CanvasRenderingContext2D) {
  ctx.clearRect(0, 0, 1024, 1024);

  // Deep obsidian background with subtle cyan-emerald center glow
  const bg = ctx.createRadialGradient(512, 470, 30, 512, 512, 560);
  bg.addColorStop(0, '#0F2E32');
  bg.addColorStop(0.45, '#091519');
  bg.addColorStop(1, '#060B0D');
  ctx.fillStyle = bg;
  roundRect(ctx, 0, 0, 1024, 1024, 72);
  ctx.fill();

  // Subtle architectural grid
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.09)';
  ctx.lineWidth = 2;
  for (let i = 128; i < 1024; i += 64) {
    ctx.beginPath();
    ctx.moveTo(i, 64);
    ctx.lineTo(i, 960);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(64, i);
    ctx.lineTo(960, i);
    ctx.stroke();
  }

  // Concentric precision optical rings
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.2)';
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.arc(512, 466, 336, 0, Math.PI * 2);
  ctx.stroke();

  ctx.setLineDash([14, 18]);
  ctx.strokeStyle = 'rgba(16, 214, 126, 0.34)';
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.arc(512, 466, 282, 0, Math.PI * 2);
  ctx.stroke();
  ctx.setLineDash([]);

  // Corner optical ticks
  ctx.strokeStyle = 'rgba(16, 214, 126, 0.55)';
  ctx.lineWidth = 5;
  const corners = [
    [90, 90, 1, 1],
    [934, 90, -1, 1],
    [90, 934, 1, -1],
    [934, 934, -1, -1],
  ];
  corners.forEach(([x, y, dx, dy]) => {
    ctx.beginPath();
    ctx.moveTo(x + dx * 48, y);
    ctx.lineTo(x, y);
    ctx.lineTo(x, y + dy * 48);
    ctx.stroke();
  });

  // Soft circular dark glass lens behind the real OA logo
  ctx.save();
  ctx.shadowColor = 'rgba(0, 212, 181, 0.5)';
  ctx.shadowBlur = 44;
  ctx.fillStyle = '#071418';
  ctx.beginPath();
  ctx.arc(512, 466, 232, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.36)';
  ctx.lineWidth = 4;
  ctx.stroke();
  ctx.restore();

  // Wordmark below logo
  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 46px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('OpenAutomate', 512, 816);
  ctx.fillStyle = '#00D4B5';
  ctx.font = '500 22px monospace';
  ctx.fillText('AUTOMATION CORE', 512, 862);
  ctx.textAlign = 'left';

  // Crisp outer perimeter border
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.42)';
  ctx.lineWidth = 6;
  roundRect(ctx, 18, 18, 988, 988, 64);
  ctx.stroke();
}

/** Hero (0%) & Chapter 5 Hub Core: Actual uploaded OpenAutomate logo inside dark obsidian optical glass */
export function createHeroCoreFaceTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024);
  drawHeroCoreBackground(ctx);

  const tex = finalizeColorTexture(canvas, maxAnisotropy);

  // Load actual OpenAutomate logo PNG (transparent RGBA 1276x1276) and paint onto core face
  const img = new Image();
  img.onload = () => {
    drawHeroCoreBackground(ctx);
    ctx.save();
    ctx.shadowColor = 'rgba(0, 212, 181, 0.55)';
    ctx.shadowBlur = 32;
    const drawSize = 420;
    ctx.drawImage(img, 512 - drawSize / 2, 466 - drawSize / 2, drawSize, drawSize);
    ctx.restore();
    tex.needsUpdate = true;
  };
  img.src = '/assets/aistudio/logo_9c17bbf2.png';

  return tex;
}

/** Chapter 1 — Web Recorder view inspired by actual app screenshot */
export function createBrowserFaceTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024);

  const bg = ctx.createLinearGradient(0, 0, 1024, 1024);
  bg.addColorStop(0, '#0B1317');
  bg.addColorStop(1, '#060C0F');
  ctx.fillStyle = bg;
  roundRect(ctx, 0, 0, 1024, 1024, 72);
  ctx.fill();

  // Top Web Recorder header bar
  ctx.fillStyle = '#111C21';
  roundRect(ctx, 48, 48, 928, 98, 22);
  ctx.fill();
  ctx.strokeStyle = '#23363E';
  ctx.lineWidth = 3;
  ctx.stroke();

  // Rose record icon halo
  ctx.fillStyle = 'rgba(244, 63, 94, 0.16)';
  ctx.beginPath();
  ctx.arc(104, 97, 26, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = '#FB7185';
  ctx.lineWidth = 3;
  ctx.stroke();
  ctx.fillStyle = '#FB7185';
  ctx.beginPath();
  ctx.arc(104, 97, 10, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 34px sans-serif';
  ctx.fillText('Web Recorder', 150, 109);

  drawPill(
    ctx,
    404,
    78,
    220,
    38,
    'rgba(244, 63, 94, 0.12)',
    'rgba(244, 63, 94, 0.45)',
    '#FDA4AF',
    'RECORD & PLAYBACK',
    '700 17px monospace',
  );

  // Compact Stop / Pause visual controls
  drawPill(ctx, 742, 75, 102, 44, '#18242A', '#3B3022', '#FBBF24', 'Pause', '600 20px sans-serif');
  drawPill(ctx, 858, 75, 92, 44, '#18242A', '#33464E', '#F3F7F6', 'Stop', '600 20px sans-serif');

  // Live session banner
  ctx.fillStyle = '#0D171B';
  roundRect(ctx, 48, 168, 928, 78, 18);
  ctx.fill();
  ctx.strokeStyle = '#1F3139';
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.fillStyle = '#F43F5E';
  ctx.beginPath();
  ctx.arc(88, 207, 9, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 21px monospace';
  ctx.fillText('RECORDING', 114, 202);
  ctx.fillStyle = '#8B9DA3';
  ctx.font = '500 20px sans-serif';
  ctx.fillText('· Browser Extension Session', 252, 202);
  ctx.fillStyle = '#6FA8B5';
  ctx.font = '500 19px monospace';
  ctx.fillText('https://www.saucedemo.com/', 114, 232);

  // Main Recorded Steps container
  ctx.fillStyle = '#0E181D';
  roundRect(ctx, 48, 268, 928, 594, 24);
  ctx.fill();
  ctx.strokeStyle = '#1E3038';
  ctx.lineWidth = 3;
  ctx.stroke();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 28px sans-serif';
  ctx.fillText('Recorded Steps (5)', 86, 322);

  const steps = [
    {
      num: '1.',
      badge: 'OPEN_URL',
      bg: 'rgba(59, 130, 246, 0.16)',
      border: 'rgba(96, 165, 250, 0.5)',
      fg: '#93C5FD',
      title: 'Open saucedemo.com',
      sub: 'Navigate to login page',
      masked: false,
      active: false,
    },
    {
      num: '2.',
      badge: 'SET_TEXT',
      bg: 'rgba(168, 85, 247, 0.16)',
      border: 'rgba(192, 132, 252, 0.5)',
      fg: '#D8B4FE',
      title: 'input [Username]',
      sub: '"standard_user"',
      masked: false,
      active: false,
    },
    {
      num: '3.',
      badge: 'SET_TEXT',
      bg: 'rgba(168, 85, 247, 0.16)',
      border: 'rgba(192, 132, 252, 0.5)',
      fg: '#D8B4FE',
      title: 'input [Password]',
      sub: 'Protected input',
      masked: true,
      active: true,
    },
    {
      num: '4.',
      badge: 'CLICK',
      bg: 'rgba(16, 214, 126, 0.16)',
      border: 'rgba(16, 214, 126, 0.52)',
      fg: '#6EE7B7',
      title: 'input [login-button]',
      sub: 'Submit sign-in form',
      masked: false,
      active: false,
    },
    {
      num: '5.',
      badge: 'CLICK',
      bg: 'rgba(16, 214, 126, 0.16)',
      border: 'rgba(16, 214, 126, 0.52)',
      fg: '#6EE7B7',
      title: 'button: "Add to cart"',
      sub: 'Add item to shopping bag',
      masked: false,
      active: false,
    },
  ];

  steps.forEach((step, idx) => {
    const y = 348 + idx * 98;
    ctx.save();
    if (step.active) {
      ctx.shadowColor = 'rgba(251, 191, 36, 0.25)';
      ctx.shadowBlur = 18;
    }
    ctx.fillStyle = step.active ? '#122026' : '#111C21';
    roundRect(ctx, 78, y, 868, 84, 16);
    ctx.fill();
    ctx.strokeStyle = step.active ? 'rgba(251, 191, 36, 0.55)' : '#21343D';
    ctx.lineWidth = step.active ? 3 : 2;
    ctx.stroke();
    ctx.restore();

    ctx.fillStyle = '#8B9DA3';
    ctx.font = '600 22px monospace';
    ctx.fillText(step.num, 102, y + 50);

    drawPill(ctx, 146, y + 22, 134, 40, step.bg, step.border, step.fg, step.badge, '700 18px monospace');

    ctx.fillStyle = '#F3F7F6';
    ctx.font = '600 25px sans-serif';
    ctx.fillText(step.title, 304, y + 38);

    if (step.masked) {
      ctx.fillStyle = '#8B9DA3';
      ctx.font = '500 19px sans-serif';
      ctx.fillText(step.sub, 304, y + 66);
      drawPill(
        ctx,
        466,
        y + 44,
        122,
        28,
        'rgba(245, 158, 11, 0.14)',
        'rgba(245, 158, 11, 0.55)',
        '#FCD34D',
        '● Masked',
        '700 16px sans-serif',
      );
    } else {
      ctx.fillStyle = '#8098A1';
      ctx.font = '500 19px monospace';
      ctx.fillText(step.sub, 304, y + 66);
    }

    // Green Valid pill
    drawPill(
      ctx,
      814,
      y + 24,
      102,
      36,
      'rgba(16, 214, 126, 0.14)',
      'rgba(16, 214, 126, 0.45)',
      '#34D399',
      'Valid',
      '700 18px sans-serif',
    );
  });

  // Footer CTA bar inspired by Import as Test Case
  ctx.fillStyle = '#0D171C';
  roundRect(ctx, 48, 882, 928, 92, 20);
  ctx.fill();
  ctx.strokeStyle = '#1E3139';
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.fillStyle = '#9BB5BC';
  ctx.font = '500 22px sans-serif';
  ctx.fillText('Creates clean test steps & reusable objects automatically', 84, 936);

  drawPill(
    ctx,
    684,
    902,
    264,
    52,
    'rgba(16, 214, 126, 0.2)',
    '#10D67E',
    '#6EE7B7',
    'Import Test Case →',
    '700 21px sans-serif',
  );

  // Outer perimeter rim
  ctx.strokeStyle = 'rgba(16, 214, 126, 0.58)';
  ctx.lineWidth = 6;
  roundRect(ctx, 18, 18, 988, 988, 64);
  ctx.stroke();

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 2 — Web Spy / Object Spy blueprint plate inspired by actual app screenshot */
export function createObjectLayerTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024);

  ctx.fillStyle = 'rgba(9, 17, 21, 0.96)';
  roundRect(ctx, 0, 0, 1024, 1024, 68);
  ctx.fill();

  // Subtle precision grid
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.08)';
  ctx.lineWidth = 2;
  for (let i = 64; i < 1024; i += 64) {
    ctx.beginPath();
    ctx.moveTo(i, 48);
    ctx.lineTo(i, 976);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(48, i);
    ctx.lineTo(976, i);
    ctx.stroke();
  }

  // Top Web Spy header bar
  ctx.fillStyle = '#111E24';
  roundRect(ctx, 48, 48, 928, 94, 22);
  ctx.fill();
  ctx.strokeStyle = '#223942';
  ctx.lineWidth = 3;
  ctx.stroke();

  // Crosshair Spy icon
  ctx.strokeStyle = '#10D67E';
  ctx.lineWidth = 4;
  ctx.beginPath();
  ctx.arc(104, 95, 19, 0, Math.PI * 2);
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(104, 95, 6, 0, Math.PI * 2);
  ctx.stroke();
  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 32px sans-serif';
  ctx.fillText('Web Spy / Object Spy', 146, 107);

  drawPill(
    ctx,
    702,
    75,
    244,
    40,
    'rgba(0, 212, 181, 0.14)',
    'rgba(0, 212, 181, 0.5)',
    '#5EEAD4',
    'ELEMENT_SELECTED',
    '700 18px monospace',
  );

  // Left card: Inspected Element summary
  ctx.fillStyle = '#0F1B20';
  roundRect(ctx, 48, 174, 386, 650, 24);
  ctx.fill();
  ctx.strokeStyle = '#213640';
  ctx.lineWidth = 3;
  ctx.stroke();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 26px sans-serif';
  ctx.fillText('Inspected Element', 78, 232);
  drawPill(
    ctx,
    302,
    206,
    102,
    34,
    'rgba(0, 212, 181, 0.14)',
    'rgba(0, 212, 181, 0.45)',
    '#5EEAD4',
    '<input>',
    '700 18px monospace',
  );

  const attrs = [
    { label: 'TEST ID', val: 'username', col: '#5EEAD4' },
    { label: 'ELEMENT ID', val: 'user-name', col: '#F3F7F6' },
    { label: 'ARIA ROLE', val: 'textbox', col: '#F3F7F6' },
    { label: 'PLACEHOLDER', val: 'Username', col: '#F3F7F6' },
  ];
  attrs.forEach((a, i) => {
    const y = 270 + i * 108;
    ctx.fillStyle = '#0A1317';
    roundRect(ctx, 76, y, 330, 88, 14);
    ctx.fill();
    ctx.strokeStyle = '#1D313A';
    ctx.lineWidth = 2;
    ctx.stroke();

    ctx.fillStyle = '#738E96';
    ctx.font = '700 16px monospace';
    ctx.fillText(a.label, 98, y + 31);
    ctx.fillStyle = a.col;
    ctx.font = '600 26px monospace';
    ctx.fillText(a.val, 98, y + 66);
  });

  drawPill(
    ctx,
    76,
    724,
    112,
    40,
    'rgba(16, 214, 126, 0.14)',
    'rgba(16, 214, 126, 0.45)',
    '#34D399',
    'Visible',
    '700 19px sans-serif',
  );
  drawPill(
    ctx,
    206,
    724,
    120,
    40,
    'rgba(16, 214, 126, 0.14)',
    'rgba(16, 214, 126, 0.45)',
    '#34D399',
    'Enabled',
    '700 19px sans-serif',
  );

  // Right frame backing for floating 3D priority candidate tiles
  ctx.fillStyle = '#0F1B20';
  roundRect(ctx, 462, 174, 514, 650, 24);
  ctx.fill();
  ctx.strokeStyle = '#213640';
  ctx.lineWidth = 3;
  ctx.stroke();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 26px sans-serif';
  ctx.fillText('Priority Fallback Stack', 494, 232);
  ctx.fillStyle = '#8B9DA3';
  ctx.font = '500 19px sans-serif';
  ctx.fillText('Unique matches ranked for reuse', 494, 266);

  // Bottom dashed slots showing where the floating 3D candidate tiles pop out from
  ctx.setLineDash([10, 8]);
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.28)';
  ctx.lineWidth = 2.5;
  for (let i = 0; i < 4; i++) {
    ctx.strokeRect(492, 304 + i * 124, 454, 102);
  }
  ctx.setLineDash([]);

  // Bottom Save / Reuse bar
  ctx.fillStyle = '#0D1A1E';
  roundRect(ctx, 48, 852, 928, 120, 22);
  ctx.fill();
  ctx.strokeStyle = 'rgba(16, 214, 126, 0.42)';
  ctx.lineWidth = 3;
  ctx.stroke();

  ctx.fillStyle = '#8B9DA3';
  ctx.font = '700 17px monospace';
  ctx.fillText('SAVED TO REPOSITORY', 84, 896);
  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 30px monospace';
  ctx.fillText('txt_username', 84, 938);

  drawPill(
    ctx,
    668,
    884,
    274,
    56,
    'rgba(16, 214, 126, 0.16)',
    '#10D67E',
    '#6EE7B7',
    '4 Ranked Locators Saved',
    '700 19px sans-serif',
  );

  // Crisp border
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.55)';
  ctx.lineWidth = 6;
  roundRect(ctx, 20, 20, 984, 984, 58);
  ctx.stroke();

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 2 — Individual floating 3D candidate tile texture popping out of the Web Spy frame */
export function createCandidateTileTexture(
  priority: string,
  kind: string,
  expr: string,
  accentHex: string,
  maxAnisotropy: number,
): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(920, 200);

  const bg = ctx.createLinearGradient(0, 0, 920, 200);
  bg.addColorStop(0, '#10242B');
  bg.addColorStop(1, '#0B181D');
  ctx.fillStyle = bg;
  roundRect(ctx, 0, 0, 920, 200, 28);
  ctx.fill();

  ctx.strokeStyle = accentHex;
  ctx.lineWidth = 7;
  roundRect(ctx, 6, 6, 908, 188, 24);
  ctx.stroke();

  // Checkbox checked mark
  ctx.fillStyle = accentHex;
  roundRect(ctx, 32, 70, 56, 56, 12);
  ctx.fill();
  ctx.strokeStyle = '#05140E';
  ctx.lineWidth = 8;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  ctx.beginPath();
  ctx.moveTo(45, 99);
  ctx.lineTo(56, 111);
  ctx.lineTo(76, 86);
  ctx.stroke();

  // Type badge
  drawPill(
    ctx,
    112,
    66,
    182,
    64,
    'rgba(0, 212, 181, 0.14)',
    accentHex,
    '#E6FFFA',
    kind,
    '700 28px monospace',
  );

  // Value / Expression
  ctx.fillStyle = '#FFFFFF';
  ctx.font = '700 40px monospace';
  ctx.fillText(expr, 320, 110);

  // Right priority + unique match indicator
  ctx.fillStyle = '#34D399';
  ctx.font = '700 26px sans-serif';
  ctx.textAlign = 'right';
  ctx.fillText('✓ Unique', 882, 82);
  ctx.fillStyle = '#9BB5BC';
  ctx.font = '700 24px monospace';
  ctx.fillText(`Priority ${priority}`, 882, 134);
  ctx.textAlign = 'left';

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 3 — Self-healing clean split alignment plate informed by industry auto-heal UX (broken locator -> fallback scan -> 96% confidence score -> approve/reject gate) */
export function createHealingHalfTexture(
  side: 'left' | 'right',
  maxAnisotropy: number,
): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(512, 1024);

  const bg = ctx.createLinearGradient(0, 0, 512, 1024);
  bg.addColorStop(0, side === 'left' ? '#13161B' : '#0B1A1B');
  bg.addColorStop(1, '#070D11');
  ctx.fillStyle = bg;
  ctx.fillRect(0, 0, 512, 1024);

  // Subtle precision grid
  ctx.strokeStyle =
    side === 'left' ? 'rgba(245, 158, 11, 0.08)' : 'rgba(16, 214, 126, 0.12)';
  ctx.lineWidth = 2;
  for (let y = 64; y < 1024; y += 64) {
    ctx.beginPath();
    ctx.moveTo(0, y);
    ctx.lineTo(512, y);
    ctx.stroke();
  }
  for (let x = 64; x < 512; x += 64) {
    ctx.beginPath();
    ctx.moveTo(x, 0);
    ctx.lineTo(x, 1024);
    ctx.stroke();
  }

  if (side === 'left') {
    // HEADER: Broken Target Detected
    drawPill(
      ctx,
      36,
      54,
      268,
      44,
      'rgba(244, 63, 94, 0.16)',
      'rgba(244, 63, 94, 0.55)',
      '#FDA4AF',
      '● TARGET CHANGED',
      '700 20px monospace',
    );
    ctx.fillStyle = '#F3F7F6';
    ctx.font = '700 40px sans-serif';
    ctx.fillText('UI Moved', 36, 156);
    ctx.fillStyle = '#8B9DA3';
    ctx.font = '500 23px sans-serif';
    ctx.fillText('Original selector failed', 36, 194);

    // Old Broken Element card (dashed red/amber)
    ctx.save();
    ctx.setLineDash([12, 10]);
    ctx.fillStyle = 'rgba(244, 63, 94, 0.08)';
    roundRect(ctx, 36, 250, 434, 186, 22);
    ctx.fill();
    ctx.strokeStyle = 'rgba(244, 63, 94, 0.72)';
    ctx.lineWidth = 4;
    ctx.stroke();
    ctx.restore();

    ctx.fillStyle = '#FDA4AF';
    ctx.font = '700 20px monospace';
    ctx.fillText('OLD TARGET · NOT FOUND', 64, 300);

    // Struck-through old button label
    ctx.fillStyle = '#9BA8AE';
    ctx.font = '700 38px monospace';
    ctx.fillText('#btn-pay-v1', 64, 364);
    ctx.strokeStyle = '#FB7185';
    ctx.lineWidth = 5;
    ctx.beginPath();
    ctx.moveTo(60, 353);
    ctx.lineTo(318, 353);
    ctx.stroke();

    ctx.fillStyle = '#FB7185';
    ctx.font = '600 22px sans-serif';
    ctx.fillText('✕  Element missing after update', 64, 408);

    // Fallback scan checklist
    ctx.fillStyle = '#8B9DA3';
    ctx.font = '700 19px monospace';
    ctx.fillText('AUTO-SCAN FALLBACKS', 36, 514);

    const checks = [
      { txt: 'Role & label match', col: '#00D4B5' },
      { txt: 'Nearby form context', col: '#00D4B5' },
      { txt: 'Visual button position', col: '#10D67E' },
    ];
    checks.forEach((c, i) => {
      const y = 542 + i * 74;
      ctx.fillStyle = '#0F1B20';
      roundRect(ctx, 36, y, 434, 58, 14);
      ctx.fill();
      ctx.strokeStyle = '#20363F';
      ctx.lineWidth = 2;
      ctx.stroke();

      ctx.fillStyle = c.col;
      ctx.beginPath();
      ctx.arc(68, y + 29, 9, 0, Math.PI * 2);
      ctx.fill();

      ctx.fillStyle = '#DCE5E4';
      ctx.font = '600 23px sans-serif';
      ctx.fillText(c.txt, 96, y + 37);
    });

    // Bottom left connector arrow toward healed match
    ctx.fillStyle = '#0D171C';
    roundRect(ctx, 36, 816, 442, 126, 20);
    ctx.fill();
    ctx.strokeStyle = 'rgba(245, 158, 11, 0.45)';
    ctx.lineWidth = 3;
    ctx.stroke();
    ctx.fillStyle = '#FCD34D';
    ctx.font = '700 21px monospace';
    ctx.fillText('BEFORE', 64, 862);
    ctx.fillStyle = '#9BB5BC';
    ctx.font = '600 26px sans-serif';
    ctx.fillText('Test paused safely →', 64, 908);

    // Glowing right seam bar connecting into the healed half
    ctx.fillStyle = '#00D4B5';
    ctx.fillRect(502, 28, 10, 968);
  } else {
    // RIGHT HALF: Healed Candidate + Confidence Ring + Approval Gate
    drawPill(
      ctx,
      204,
      54,
      272,
      44,
      'rgba(16, 214, 126, 0.16)',
      'rgba(16, 214, 126, 0.58)',
      '#6EE7B7',
      '✓ SAFE MATCH FOUND',
      '700 20px monospace',
    );
    ctx.textAlign = 'right';
    ctx.fillStyle = '#F3F7F6';
    ctx.font = '700 40px sans-serif';
    ctx.fillText('Suggested Fix', 476, 156);
    ctx.fillStyle = '#8B9DA3';
    ctx.font = '500 23px sans-serif';
    ctx.fillText('Same button verified', 476, 194);
    ctx.textAlign = 'left';

    // New Healed Element Card
    ctx.save();
    ctx.shadowColor = 'rgba(16, 214, 126, 0.35)';
    ctx.shadowBlur = 24;
    ctx.fillStyle = 'rgba(16, 214, 126, 0.12)';
    roundRect(ctx, 42, 250, 434, 186, 22);
    ctx.fill();
    ctx.strokeStyle = '#10D67E';
    ctx.lineWidth = 4;
    ctx.stroke();
    ctx.restore();

    ctx.fillStyle = '#34D399';
    ctx.font = '700 20px monospace';
    ctx.fillText('NEW TARGET · UNIQUE MATCH', 70, 300);
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '700 38px sans-serif';
    ctx.fillText('button "Pay Now"', 70, 362);
    ctx.fillStyle = '#6EE7B7';
    ctx.font = '600 22px sans-serif';
    ctx.fillText('✓  Re-aligned automatically', 70, 408);

    // Large Confidence Score Ring (96% MATCH)
    ctx.fillStyle = '#0D1C1F';
    roundRect(ctx, 42, 480, 434, 286, 24);
    ctx.fill();
    ctx.strokeStyle = '#1F3A3D';
    ctx.lineWidth = 3;
    ctx.stroke();

    const cx = 166;
    const cy = 623;
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.1)';
    ctx.lineWidth = 20;
    ctx.beginPath();
    ctx.arc(cx, cy, 82, 0, Math.PI * 2);
    ctx.stroke();

    ctx.save();
    ctx.shadowColor = 'rgba(16, 214, 126, 0.7)';
    ctx.shadowBlur = 20;
    ctx.strokeStyle = '#10D67E';
    ctx.lineWidth = 20;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.arc(cx, cy, 82, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * 0.96);
    ctx.stroke();
    ctx.restore();

    ctx.fillStyle = '#FFFFFF';
    ctx.font = '800 44px monospace';
    ctx.textAlign = 'center';
    ctx.fillText('96%', cx, cy + 16);
    ctx.textAlign = 'left';

    ctx.fillStyle = '#34D399';
    ctx.font = '700 20px monospace';
    ctx.fillText('CONFIDENCE', 278, 578);
    ctx.fillStyle = '#F3F7F6';
    ctx.font = '700 30px sans-serif';
    ctx.fillText('High Match', 278, 622);
    ctx.fillStyle = '#8B9DA3';
    ctx.font = '500 21px sans-serif';
    ctx.fillText('No wrong clicks', 278, 662);
    ctx.fillText('awaiting review', 278, 692);

    // Human-in-the-loop Approval Gate (Approve Fix / Reject)
    ctx.fillStyle = '#0D171C';
    roundRect(ctx, 42, 816, 434, 126, 20);
    ctx.fill();
    ctx.strokeStyle = 'rgba(16, 214, 126, 0.45)';
    ctx.lineWidth = 3;
    ctx.stroke();

    ctx.fillStyle = '#8B9DA3';
    ctx.font = '700 18px monospace';
    ctx.fillText('YOUR APPROVAL', 68, 854);

    // Approve button
    drawPill(
      ctx,
      68,
      868,
      238,
      54,
      '#10D67E',
      '#10D67E',
      '#05140E',
      '✓ Approve Fix',
      '700 23px sans-serif',
    );
    // Reject button
    drawPill(
      ctx,
      322,
      868,
      128,
      54,
      '#152228',
      '#344B54',
      '#9BB5BC',
      'Reject',
      '600 22px sans-serif',
    );

    // Glowing left seam bar snapping flush with left half
    ctx.fillStyle = '#10D67E';
    ctx.fillRect(0, 28, 10, 968);
  }

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 4 — Workspace Header bar texture inspired by real Test Projects card */
export function createWorkspaceHeaderTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024, 128);
  ctx.fillStyle = '#0F1B20';
  roundRect(ctx, 0, 0, 1024, 128, 28);
  ctx.fill();
  ctx.strokeStyle = 'rgba(0, 212, 181, 0.48)';
  ctx.lineWidth = 5;
  roundRect(ctx, 4, 4, 1016, 120, 24);
  ctx.stroke();

  // Folder icon
  ctx.strokeStyle = '#10D67E';
  ctx.lineWidth = 5;
  roundRect(ctx, 38, 42, 46, 40, 8);
  ctx.stroke();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 36px sans-serif';
  ctx.fillText('Member_portal', 106, 62);
  ctx.fillStyle = '#8B9DA3';
  ctx.font = '500 23px sans-serif';
  ctx.fillText('Visual Test Case · Sign-In Flow', 106, 98);

  drawPill(
    ctx,
    732,
    38,
    102,
    48,
    'rgba(16, 214, 126, 0.16)',
    'rgba(16, 214, 126, 0.48)',
    '#34D399',
    'WEB',
    '700 22px monospace',
  );
  drawPill(
    ctx,
    852,
    38,
    136,
    48,
    'rgba(0, 212, 181, 0.14)',
    'rgba(0, 212, 181, 0.45)',
    '#5EEAD4',
    '4 STEPS',
    '700 21px monospace',
  );

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 4 — Individual crisp visual test step block styled after real app action pills */
export function createStepBlockTexture(
  stepNum: string,
  actionBadge: string,
  title: string,
  subtitle: string,
  badgeBg: string,
  badgeFg: string,
  accentHex: string,
  maxAnisotropy: number,
): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024, 224);

  const bg = ctx.createLinearGradient(0, 0, 1024, 224);
  bg.addColorStop(0, '#101F25');
  bg.addColorStop(1, '#0B161B');
  ctx.fillStyle = bg;
  roundRect(ctx, 0, 0, 1024, 224, 34);
  ctx.fill();

  ctx.strokeStyle = accentHex;
  ctx.lineWidth = 7;
  roundRect(ctx, 6, 6, 1012, 212, 28);
  ctx.stroke();

  // Step number
  ctx.fillStyle = '#8B9DA3';
  ctx.font = '800 48px monospace';
  ctx.textAlign = 'center';
  ctx.fillText(stepNum, 68, 130);
  ctx.textAlign = 'left';

  // Color-coded real OpenAutomate action pill (OPEN_URL / SET_TEXT / CLICK / VERIFY)
  drawPill(
    ctx,
    118,
    68,
    220,
    88,
    badgeBg,
    accentHex,
    badgeFg,
    actionBadge,
    '800 32px monospace',
  );

  // Step title & target object name
  ctx.fillStyle = '#FFFFFF';
  ctx.font = '700 44px sans-serif';
  ctx.fillText(title, 368, 104);

  ctx.fillStyle = '#9BB5BC';
  ctx.font = '500 30px monospace';
  ctx.fillText(subtitle, 368, 158);

  // Green Valid badge on the right
  drawPill(
    ctx,
    838,
    78,
    144,
    68,
    'rgba(16, 214, 126, 0.14)',
    'rgba(16, 214, 126, 0.5)',
    '#34D399',
    'Valid',
    '700 30px sans-serif',
  );

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 5 — Crisp floating sprite label texture for each orbiting Execution Node (UNCHANGED) */
export function createNodeLabelTexture(
  label: string,
  accentHex: string,
  maxAnisotropy: number,
): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(512, 128);
  ctx.clearRect(0, 0, 512, 128);

  ctx.fillStyle = 'rgba(11, 19, 23, 0.92)';
  roundRect(ctx, 16, 16, 480, 96, 48);
  ctx.fill();

  ctx.strokeStyle = accentHex;
  ctx.lineWidth = 5;
  roundRect(ctx, 16, 16, 480, 96, 48);
  ctx.stroke();

  // Accent dot
  ctx.fillStyle = accentHex;
  ctx.beginPath();
  ctx.arc(62, 64, 14, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 36px sans-serif';
  ctx.textAlign = 'left';
  ctx.fillText(label, 96, 77);

  return finalizeColorTexture(canvas, maxAnisotropy);
}

/** Chapter 6 — Execution Report plate harmonized with real Execution Detail modal & Standalone Report */
export function createResultsFaceTexture(maxAnisotropy: number): THREE.CanvasTexture {
  const [canvas, ctx] = createCanvas(1024);

  const bg = ctx.createLinearGradient(0, 0, 1024, 1024);
  bg.addColorStop(0, '#0B161B');
  bg.addColorStop(1, '#060E12');
  ctx.fillStyle = bg;
  roundRect(ctx, 0, 0, 1024, 1024, 72);
  ctx.fill();

  ctx.strokeStyle = 'rgba(16, 214, 126, 0.58)';
  ctx.lineWidth = 6;
  roundRect(ctx, 20, 20, 984, 984, 62);
  ctx.stroke();

  // Top Report Header
  ctx.fillStyle = '#60A5FA';
  ctx.font = '700 20px monospace';
  ctx.fillText('OPENAUTOMATE EXECUTION REPORT', 62, 82);
  ctx.fillStyle = '#F3F7F6';
  ctx.font = '700 38px sans-serif';
  ctx.fillText('Member Checkout Flow', 62, 130);
  drawPill(
    ctx,
    784,
    84,
    176,
    46,
    'rgba(16, 214, 126, 0.16)',
    'rgba(16, 214, 126, 0.6)',
    '#34D399',
    'PASSED',
    '700 22px monospace',
  );

  // Left card: Big Donut Pass Rate Chart (inspired by report.png)
  ctx.fillStyle = '#0F1B21';
  roundRect(ctx, 62, 168, 412, 344, 24);
  ctx.fill();
  ctx.strokeStyle = '#1E333C';
  ctx.lineWidth = 3;
  ctx.stroke();

  ctx.fillStyle = '#8B9DA3';
  ctx.font = '700 18px monospace';
  ctx.textAlign = 'center';
  ctx.fillText('TEST RUN OUTCOME', 268, 212);

  // Donut track
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.08)';
  ctx.lineWidth = 28;
  ctx.beginPath();
  ctx.arc(268, 344, 94, 0, Math.PI * 2);
  ctx.stroke();

  // Emerald arc (88% emerald + cyan segment = 100%)
  ctx.save();
  ctx.shadowColor = 'rgba(16, 214, 126, 0.62)';
  ctx.shadowBlur = 24;
  ctx.strokeStyle = '#10D67E';
  ctx.lineWidth = 28;
  ctx.lineCap = 'round';
  ctx.beginPath();
  ctx.arc(268, 344, 94, -Math.PI / 2, Math.PI * 1.44);
  ctx.stroke();
  ctx.restore();

  ctx.fillStyle = '#FFFFFF';
  ctx.font = '800 50px sans-serif';
  ctx.fillText('100%', 268, 354);
  ctx.fillStyle = '#8B9DA3';
  ctx.font = '700 17px monospace';
  ctx.fillText('PASS RATE', 268, 386);
  ctx.textAlign = 'left';

  // Right metric card stack (echoing real Execution Detail modal)
  const metrics = [
    { label: 'DURATION', val: '2.34 s', sub: 'Total elapsed runtime', col: '#F3F7F6' },
    { label: 'STEPS', val: '8 / 8 Passed', sub: '0 Failed · 0 Skipped', col: '#34D399' },
    { label: 'ENGINE', val: 'Chromium', sub: 'Trace & shots saved', col: '#5EEAD4' },
  ];
  metrics.forEach((m, i) => {
    const y = 168 + i * 119;
    ctx.fillStyle = '#0F1B21';
    roundRect(ctx, 498, y, 464, 104, 20);
    ctx.fill();
    ctx.strokeStyle = '#1E333C';
    ctx.lineWidth = 2.5;
    ctx.stroke();

    ctx.fillStyle = '#738E96';
    ctx.font = '700 16px monospace';
    ctx.fillText(m.label, 528, y + 32);
    ctx.fillStyle = m.col;
    ctx.font = '700 32px sans-serif';
    ctx.fillText(m.val, 528, y + 70);
    ctx.fillStyle = '#8B9DA3';
    ctx.font = '500 17px sans-serif';
    ctx.textAlign = 'right';
    ctx.fillText(m.sub, 934, y + 66);
    ctx.textAlign = 'left';
  });

  // Step Execution Breakdown segmented bar
  ctx.fillStyle = '#0F1B21';
  roundRect(ctx, 62, 536, 900, 90, 20);
  ctx.fill();
  ctx.strokeStyle = '#1E333C';
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.fillStyle = '#F3F7F6';
  ctx.font = '600 21px sans-serif';
  ctx.fillText('Step Execution Breakdown', 92, 572);
  ctx.textAlign = 'right';
  ctx.fillStyle = '#34D399';
  ctx.font = '600 19px monospace';
  ctx.fillText('Passed: 8  Failed: 0', 932, 572);
  ctx.textAlign = 'left';

  ctx.fillStyle = '#10D67E';
  roundRect(ctx, 92, 590, 840, 14, 7);
  ctx.fill();

  // Slowest Steps Performance Ranking bars (inspired by both report screenshots)
  ctx.fillStyle = '#0F1B21';
  roundRect(ctx, 62, 648, 900, 238, 22);
  ctx.fill();
  ctx.strokeStyle = '#1E333C';
  ctx.lineWidth = 2.5;
  ctx.stroke();

  ctx.fillStyle = '#8B9DA3';
  ctx.font = '700 18px monospace';
  ctx.fillText('SLOWEST STEPS PERFORMANCE RANKING', 92, 686);

  const rows = [
    { label: '#1  Open portal page', time: '0.49s', fill: 0.72, color: '#10D67E' },
    { label: '#4  Click btn_login', time: '0.32s', fill: 0.46, color: '#00D4B5' },
    { label: '#2  Set text in txt_username', time: '0.09s', fill: 0.2, color: '#60A5FA' },
    { label: '#5  Verify receipt banner', time: '0.06s', fill: 0.14, color: '#60A5FA' },
  ];

  rows.forEach((row, i) => {
    const y = 708 + i * 42;
    ctx.fillStyle = '#DCE5E4';
    ctx.font = '500 20px sans-serif';
    ctx.fillText(row.label, 92, y + 20);

    ctx.fillStyle = 'rgba(255, 255, 255, 0.06)';
    roundRect(ctx, 514, y + 7, 326, 12, 6);
    ctx.fill();
    ctx.fillStyle = row.color;
    roundRect(ctx, 514, y + 7, 326 * row.fill, 12, 6);
    ctx.fill();

    ctx.fillStyle = '#9BB5BC';
    ctx.font = '600 19px monospace';
    ctx.textAlign = 'right';
    ctx.fillText(row.time, 932, y + 20);
    ctx.textAlign = 'left';
  });

  // Bottom Evidence & Reports pills row
  const pills = [
    { x: 62, w: 208, txt: 'HTML Report', col: '#93C5FD', border: '#2D4F78' },
    { x: 288, w: 208, txt: 'Trace (.zip)', col: '#C4B5FD', border: '#463770' },
    { x: 514, w: 214, txt: 'Screenshots', col: '#6EE7B7', border: '#1F5B48' },
    { x: 746, w: 216, txt: 'Console Logs', col: '#5EEAD4', border: '#1B5350' },
  ];
  pills.forEach((p) => {
    drawPill(ctx, p.x, 908, p.w, 56, '#0F1C22', p.border, p.col, p.txt, '600 21px sans-serif');
  });

  return finalizeColorTexture(canvas, maxAnisotropy);
}
