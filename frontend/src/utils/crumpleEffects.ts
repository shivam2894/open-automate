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

  const isLight = document.documentElement.dataset.theme === 'light';

  // Card background
  const radius = 16;
  ctx.beginPath();
  ctx.roundRect(0, 0, width, height, radius);
  const bg = ctx.createLinearGradient(0, 0, width, height);
  if (isLight) {
    bg.addColorStop(0, '#ffffff');
    bg.addColorStop(1, '#f1f5f9');
  } else {
    bg.addColorStop(0, '#0f172a');
    bg.addColorStop(1, '#09111e');
  }
  ctx.fillStyle = bg;
  ctx.fill();

  // Border
  ctx.strokeStyle = isLight ? 'rgba(15, 118, 110, 0.28)' : 'rgba(34, 211, 238, 0.28)';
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
  ctx.fillStyle = isLight ? 'rgba(16, 185, 129, 0.12)' : 'rgba(16, 185, 129, 0.14)';
  ctx.beginPath();
  ctx.roundRect(24, 24, 34, 34, 10);
  ctx.fill();
  ctx.strokeStyle = 'rgba(16, 185, 129, 0.35)';
  ctx.lineWidth = 1;
  ctx.stroke();

  // Project Name
  ctx.fillStyle = isLight ? '#0f172a' : '#f8fafc';
  ctx.font = '600 16px Inter, system-ui, sans-serif';
  const displayName =
    project.name.length > 22 ? project.name.slice(0, 21) + '…' : project.name;
  ctx.fillText(displayName, 68, 47);

  // Project Type badge
  ctx.fillStyle = isLight ? 'rgba(16, 185, 129, 0.12)' : 'rgba(16, 185, 129, 0.15)';
  ctx.beginPath();
  ctx.roundRect(width - 78, 28, 54, 22, 11);
  ctx.fill();
  ctx.fillStyle = isLight ? '#047857' : '#34d399';
  ctx.font = '600 11px ui-monospace, monospace';
  ctx.fillText(project.projectType || 'WEB', width - 65, 43);

  // Description
  ctx.fillStyle = isLight ? '#475569' : '#94a3b8';
  ctx.font = '400 12px Inter, system-ui, sans-serif';
  const desc = project.description || 'No description provided.';
  ctx.fillText(desc.length > 44 ? desc.slice(0, 43) + '…' : desc, 24, 86);

  // ID Box
  ctx.fillStyle = isLight ? 'rgba(241, 245, 249, 0.95)' : 'rgba(2, 6, 23, 0.75)';
  ctx.beginPath();
  ctx.roundRect(24, 106, width - 48, 28, 8);
  ctx.fill();
  if (isLight) {
    ctx.strokeStyle = 'rgba(203, 213, 225, 0.9)';
    ctx.lineWidth = 1;
    ctx.stroke();
  }
  ctx.fillStyle = isLight ? '#334155' : '#cbd5e1';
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
  ctx.fillStyle = isLight ? 'rgba(16, 185, 129, 0.14)' : 'rgba(16, 185, 129, 0.16)';
  ctx.beginPath();
  ctx.roundRect(24, height - 62, width - 86, 36, 8);
  ctx.fill();
  ctx.strokeStyle = 'rgba(16, 185, 129, 0.35)';
  ctx.stroke();
  ctx.fillStyle = isLight ? '#047857' : '#34d399';
  ctx.font = '600 12px Inter, system-ui, sans-serif';
  ctx.fillText('Open Workspace', (width - 86) / 2 - 22, height - 40);

  return canvas.toDataURL('image/png');
}
