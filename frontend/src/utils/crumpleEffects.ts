import { ProjectSummary } from '../types';

/**
 * Generates an offscreen Canvas PNG data URL resembling a project card
 * so PaperCrumple's THREE.TextureLoader can texture the 3D sheet without CORS issues.
 */
export function renderProjectCardSnapshot(
  project: ProjectSummary,
  width = 360,
  height = 286
): string {
  if (typeof document === 'undefined') return '';
  const canvas = document.createElement('canvas');
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  canvas.width = Math.round(width * dpr);
  canvas.height = Math.round(height * dpr);

  const ctx = canvas.getContext('2d');
  if (!ctx) return '';
  ctx.scale(dpr, dpr);

  // Card background
  const radius = 16;
  ctx.beginPath();
  ctx.roundRect(0, 0, width, height, radius);
  const bg = ctx.createLinearGradient(0, 0, width, height);
  bg.addColorStop(0, '#0f172a');
  bg.addColorStop(1, '#09111e');
  ctx.fillStyle = bg;
  ctx.fill();

  // Border
  ctx.strokeStyle = 'rgba(34, 211, 238, 0.28)';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  // Top highlight line
  const lineGrad = ctx.createLinearGradient(32, 0, width - 32, 0);
  lineGrad.addColorStop(0, 'transparent');
  lineGrad.addColorStop(0.5, 'rgba(16, 185, 129, 0.7)');
  lineGrad.addColorStop(1, 'transparent');
  ctx.fillStyle = lineGrad;
  ctx.fillRect(32, 0, width - 64, 2);

  // Folder icon pill
  ctx.fillStyle = 'rgba(16, 185, 129, 0.14)';
  ctx.beginPath();
  ctx.roundRect(24, 24, 34, 34, 10);
  ctx.fill();
  ctx.strokeStyle = 'rgba(16, 185, 129, 0.35)';
  ctx.lineWidth = 1;
  ctx.stroke();

  // Project Name
  ctx.fillStyle = '#f8fafc';
  ctx.font = '600 16px Inter, system-ui, sans-serif';
  const displayName =
    project.name.length > 22 ? project.name.slice(0, 21) + '…' : project.name;
  ctx.fillText(displayName, 68, 47);

  // Project Type badge
  ctx.fillStyle = 'rgba(16, 185, 129, 0.15)';
  ctx.beginPath();
  ctx.roundRect(width - 78, 28, 54, 22, 11);
  ctx.fill();
  ctx.fillStyle = '#34d399';
  ctx.font = '600 11px ui-monospace, monospace';
  ctx.fillText(project.projectType || 'WEB', width - 65, 43);

  // Description
  ctx.fillStyle = '#94a3b8';
  ctx.font = '400 12px Inter, system-ui, sans-serif';
  const desc = project.description || 'No description provided.';
  ctx.fillText(desc.length > 44 ? desc.slice(0, 43) + '…' : desc, 24, 86);

  // ID Box
  ctx.fillStyle = 'rgba(2, 6, 23, 0.75)';
  ctx.beginPath();
  ctx.roundRect(24, 106, width - 48, 28, 8);
  ctx.fill();
  ctx.fillStyle = '#cbd5e1';
  ctx.font = '400 11px ui-monospace, monospace';
  const shortId = project.id.length > 34 ? project.id.slice(0, 33) + '…' : project.id;
  ctx.fillText(`ID: ${shortId}`, 34, 124);

  // Path & Created Date
  ctx.fillStyle = '#64748b';
  ctx.font = '400 11px ui-monospace, monospace';
  const shortPath =
    project.path.length > 38 ? '…' + project.path.slice(-36) : project.path;
  ctx.fillText(shortPath, 24, 166);
  ctx.fillText(`Created ${new Date(project.createdAt).toLocaleDateString()}`, 24, 186);

  // Open Workspace button
  ctx.fillStyle = 'rgba(16, 185, 129, 0.16)';
  ctx.beginPath();
  ctx.roundRect(24, height - 62, width - 86, 36, 8);
  ctx.fill();
  ctx.strokeStyle = 'rgba(16, 185, 129, 0.32)';
  ctx.stroke();
  ctx.fillStyle = '#34d399';
  ctx.font = '600 12px Inter, system-ui, sans-serif';
  ctx.fillText('Open Workspace', (width - 86) / 2 - 22, height - 40);

  return canvas.toDataURL('image/png');
}

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  const Ctor =
    window.AudioContext ||
    (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
  if (!Ctor) return null;
  try {
    return new Ctor();
  } catch {
    return null;
  }
}

/**
 * Synthesizes a crisp multi-burst paper crumpling sound using Web Audio API.
 */
export function playPaperCrumpleSound(): void {
  const ctx = getAudioContext();
  if (!ctx) return;

  try {
    const now = ctx.currentTime;
    const duration = 0.55;
    const sampleRate = ctx.sampleRate;
    const bufferSize = Math.floor(sampleRate * duration);
    const buffer = ctx.createBuffer(1, bufferSize, sampleRate);
    const data = buffer.getChannelData(0);

    // Envelope with 6 sharp crinkle bursts
    for (let i = 0; i < bufferSize; i++) {
      const t = i / sampleRate;
      const burst =
        Math.pow(Math.abs(Math.sin(t * 28 + Math.sin(t * 9) * 1.5)), 2.2) *
        (0.55 + 0.45 * Math.sin(t * 17));
      const fade = Math.min(1, t / 0.04) * Math.max(0, 1 - t / duration);
      data[i] = (Math.random() * 2 - 1) * burst * fade * 0.65;
    }

    const source = ctx.createBufferSource();
    source.buffer = buffer;

    const bandpass = ctx.createBiquadFilter();
    bandpass.type = 'bandpass';
    bandpass.frequency.setValueAtTime(2200, now);
    bandpass.frequency.linearRampToValueAtTime(3600, now + duration * 0.6);
    bandpass.Q.value = 1.4;

    const highpass = ctx.createBiquadFilter();
    highpass.type = 'highpass';
    highpass.frequency.value = 900;

    const gain = ctx.createGain();
    gain.gain.setValueAtTime(0.5, now);
    gain.gain.exponentialRampToValueAtTime(0.05, now + duration);

    source.connect(bandpass);
    bandpass.connect(highpass);
    highpass.connect(gain);
    gain.connect(ctx.destination);

    source.start(now);
    source.stop(now + duration);
    window.setTimeout(() => {
      ctx.close().catch(() => {});
    }, Math.ceil((duration + 0.15) * 1000));
  } catch {
    ctx.close().catch(() => {});
  }
}

/**
 * Synthesizes a quick air whoosh followed by a soft bin drop/thud sound.
 */
export function playBinThrowSound(): void {
  const ctx = getAudioContext();
  if (!ctx) return;

  try {
    const now = ctx.currentTime;

    // 1. Whoosh (filtered noise sweep)
    const whooshDur = 0.28;
    const buf = ctx.createBuffer(1, Math.floor(ctx.sampleRate * whooshDur), ctx.sampleRate);
    const ch = buf.getChannelData(0);
    for (let i = 0; i < ch.length; i++) {
      const t = i / ctx.sampleRate;
      const env = Math.sin((t / whooshDur) * Math.PI);
      ch[i] = (Math.random() * 2 - 1) * env * 0.4;
    }
    const noise = ctx.createBufferSource();
    noise.buffer = buf;
    const filter = ctx.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(900, now);
    filter.frequency.exponentialRampToValueAtTime(320, now + whooshDur);
    filter.Q.value = 1.8;

    const whooshGain = ctx.createGain();
    whooshGain.gain.setValueAtTime(0.38, now);
    whooshGain.gain.exponentialRampToValueAtTime(0.01, now + whooshDur);

    noise.connect(filter);
    filter.connect(whooshGain);
    whooshGain.connect(ctx.destination);
    noise.start(now);
    noise.stop(now + whooshDur);

    // 2. Soft bin thud at impact (~0.32s after throw)
    const thudStart = now + 0.3;
    const osc = ctx.createOscillator();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(165, thudStart);
    osc.frequency.exponentialRampToValueAtTime(52, thudStart + 0.14);

    const thudGain = ctx.createGain();
    thudGain.gain.setValueAtTime(0.001, thudStart);
    thudGain.gain.linearRampToValueAtTime(0.45, thudStart + 0.012);
    thudGain.gain.exponentialRampToValueAtTime(0.001, thudStart + 0.16);

    osc.connect(thudGain);
    thudGain.connect(ctx.destination);
    osc.start(thudStart);
    osc.stop(thudStart + 0.18);

    window.setTimeout(() => {
      ctx.close().catch(() => {});
    }, 650);
  } catch {
    ctx.close().catch(() => {});
  }
}
