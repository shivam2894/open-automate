import { type MutableRefObject, useEffect, useRef, useState } from 'react';
import * as THREE from 'three';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import { RectAreaLightUniformsLib } from 'three/addons/lights/RectAreaLightUniformsLib.js';
import { buildAutomationCore } from './buildAutomationCore';

interface AutomationCoreCanvasProps {
  /** Continuous scroll progress from 0 (Hero) through 6 (Chapter 6) */
  progressRef: MutableRefObject<number>;
  reducedMotion: boolean;
}

interface CoreKeyframe {
  x: number;
  y: number;
  scale: number;
  rotX: number;
  rotY: number;
  rotZ: number;
  explode: number;
  accent: string;
  secondary: string;
}

const KEYFRAMES: CoreKeyframe[] = [
  // 0: Hero — iconic OA Core emblem centered cleanly below headline
  {
    x: 0,
    y: -0.92,
    scale: 0.78,
    rotX: 0.14,
    rotY: -0.32,
    rotZ: 0.03,
    explode: 0.06,
    accent: '#00D4B5',
    secondary: '#10D67E',
  },
  // 1: Click, Record, Done (text left) — prism right, tilted forward showing sharp checkout lens
  {
    x: 1.85,
    y: -0.02,
    scale: 0.96,
    rotX: -0.04,
    rotY: -0.18,
    rotZ: -0.01,
    explode: 0.12,
    accent: '#10D67E',
    secondary: '#00D4B5',
  },
  // 2: Inspect Once, Reuse Everywhere (text right) — prism left, exploded Web Spy priority fallback tiles
  {
    x: -1.8,
    y: 0.0,
    scale: 0.9,
    rotX: 0.1,
    rotY: 0.46,
    rotZ: 0.02,
    explode: 0.95,
    accent: '#00D4B5',
    secondary: '#10D67E',
  },
  // 3: Tests That Fix Themselves (text left) — prism right, clean split halves align & snap
  {
    x: 1.85,
    y: 0.0,
    scale: 0.94,
    rotX: 0.05,
    rotY: -0.2,
    rotZ: 0.01,
    explode: 0.16,
    accent: '#17E5A8',
    secondary: '#00D4B5',
  },
  // 4: Visual Building, Zero Heavy Code (text right) — prism left, isometric labeled modular steps
  {
    x: -1.78,
    y: -0.02,
    scale: 0.92,
    rotX: 0.34,
    rotY: 0.48,
    rotZ: -0.08,
    explode: 0.28,
    accent: '#00D4B5',
    secondary: '#10D67E',
  },
  // 5: Run Anywhere You Need (text left) — prism right, compact OA hub + 3 in-frame orbiting nodes
  {
    x: 1.65,
    y: 0.0,
    scale: 0.62,
    rotX: 0.12,
    rotY: -0.22,
    rotZ: 0.0,
    explode: 0.14,
    accent: '#35C9FF',
    secondary: '#5C9EFF',
  },
  // 6: See Exactly What Happened (text right) — prism left, unobstructed results + emerald ring
  {
    x: -1.76,
    y: 0.0,
    scale: 0.88,
    rotX: -0.03,
    rotY: Math.PI + 0.14,
    rotZ: 0,
    explode: 0.0,
    accent: '#10D67E',
    secondary: '#00D4B5',
  },
];

// Clean well-spaced anchor positions around the Chapter 5 hub so ALL 3 nodes & labels stay 100% inside viewport!
const NODE_ANCHORS: Array<[number, number, number]> = [
  [-1.65, 1.98, 0.38], // Local Workspace (Emerald) — upper left
  [2.15, 0.15, 0.42], // Team Grid (Electric Cyan) — right
  [-1.45, -1.98, 0.45], // Personal Agent (Indigo-Teal) — lower left
];

const _accentColor = new THREE.Color();
const _secondaryColor = new THREE.Color();
const _tmpColorA = new THREE.Color();
const _tmpColorB = new THREE.Color();
const _nodePos = new THREE.Vector3();
const _zeroVec = new THREE.Vector3(0, 0, 0);

function detectSoftwareGl(): boolean {
  try {
    const probe = document.createElement('canvas');
    const gl = probe.getContext('webgl2');
    if (!gl) return true;
    const ext = gl.getExtension('WEBGL_debug_renderer_info');
    const param = ext ? ext.UNMASKED_RENDERER_WEBGL : gl.RENDERER;
    const gpu = String(gl.getParameter(param));
    gl.getExtension('WEBGL_lose_context')?.loseContext();
    return /SwiftShader|llvmpipe|softpipe|Software|Basic Render/i.test(gpu);
  } catch {
    return true;
  }
}

/** Smooth bell weight centered at `center` with flat-top plateau `halfPlateau` and falloff `fade` */
function chapterWeight(t: number, center: number, halfPlateau = 0.28, fade = 0.28): number {
  const dist = Math.abs(t - center);
  if (dist <= halfPlateau) return 1;
  if (dist >= halfPlateau + fade) return 0;
  const k = 1 - (dist - halfPlateau) / fade;
  return k * k * (3 - 2 * k);
}

function sampleKeyframes(tRaw: number) {
  const t = THREE.MathUtils.clamp(tRaw, 0, KEYFRAMES.length - 1);
  const idx = Math.min(Math.floor(t), KEYFRAMES.length - 2);
  const local = t - idx;
  const e = local * local * (3 - 2 * local);
  const a = KEYFRAMES[idx];
  const b = KEYFRAMES[idx + 1];
  const lerp = (v1: number, v2: number) => v1 + (v2 - v1) * e;

  _tmpColorA.set(a.accent);
  _tmpColorB.set(b.accent);
  _accentColor.copy(_tmpColorA).lerp(_tmpColorB, e);

  _tmpColorA.set(a.secondary);
  _tmpColorB.set(b.secondary);
  _secondaryColor.copy(_tmpColorA).lerp(_tmpColorB, e);

  // Dynamic self-healing split peaks as user scrolls INTO Chapter 3 (~2.68), snaps completely flush at 3.0!
  const healSplit = Math.exp(-Math.pow((t - 2.66) / 0.2, 2));

  return {
    x: lerp(a.x, b.x),
    y: lerp(a.y, b.y),
    scale: lerp(a.scale, b.scale),
    rotX: lerp(a.rotX, b.rotX),
    rotY: lerp(a.rotY, b.rotY),
    rotZ: lerp(a.rotZ, b.rotZ),
    explode: lerp(a.explode, b.explode),
    // Strict per-chapter content visibility weights (zero layer collisions!)
    wHero: Math.max(chapterWeight(t, 0, 0.3, 0.26), chapterWeight(t, 5, 0.34, 0.24)),
    wBrowser: chapterWeight(t, 1, 0.32, 0.24),
    wRepo: chapterWeight(t, 2, 0.32, 0.24),
    wHeal: chapterWeight(t, 3, 0.34, 0.22),
    healSplit,
    wSeq: chapterWeight(t, 4, 0.32, 0.24),
    wNodes: chapterWeight(t, 5, 0.34, 0.25),
    wResults: chapterWeight(t, 6, 0.42, 0.28),
  };
}

export function AutomationCoreCanvas({
  progressRef,
  reducedMotion,
}: AutomationCoreCanvasProps) {
  const mountRef = useRef<HTMLDivElement | null>(null);
  const reducedMotionRef = useRef(reducedMotion);
  reducedMotionRef.current = reducedMotion;
  const [webglFailed, setWebglFailed] = useState(false);

  useEffect(() => {
    const container = mountRef.current;
    if (!container) return;

    const isSoftwareGl = detectSoftwareGl();

    let renderer: THREE.WebGLRenderer;
    try {
      renderer = new THREE.WebGLRenderer({
        antialias: !isSoftwareGl,
        alpha: true,
        powerPreference: 'high-performance',
      });
    } catch {
      setWebglFailed(true);
      return;
    }

    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.toneMapping = THREE.ACESFilmicToneMapping;
    renderer.toneMappingExposure = 1.06;
    renderer.setPixelRatio(isSoftwareGl ? 1 : Math.min(window.devicePixelRatio, 2));
    renderer.shadowMap.enabled = !isSoftwareGl;
    renderer.shadowMap.type = THREE.PCFSoftShadowMap;
    renderer.setClearColor(0x000000, 0);

    const width = container.clientWidth || window.innerWidth;
    const height = container.clientHeight || window.innerHeight;
    renderer.setSize(width, height, false);
    renderer.domElement.style.position = 'absolute';
    renderer.domElement.style.inset = '0';
    renderer.domElement.style.width = '100%';
    renderer.domElement.style.height = '100%';
    renderer.domElement.style.display = 'block';
    container.appendChild(renderer.domElement);

    const scene = new THREE.Scene();
    scene.fog = new THREE.FogExp2(0x0b1114, 0.032);

    const camera = new THREE.PerspectiveCamera(36, width / height, 0.1, 60);
    camera.position.set(0, 0.06, 8.6);
    camera.lookAt(0, 0, 0);

    const pmremGenerator = new THREE.PMREMGenerator(renderer);
    const envTex = pmremGenerator.fromScene(new RoomEnvironment(), 0.04).texture;
    scene.environment = envTex;
    pmremGenerator.dispose();

    // Balanced studio lighting tuned for sleek dark metallic bevels without blown-out highlights
    const hemiLight = new THREE.HemisphereLight(0x52d6cb, 0x0b1114, 0.55);
    scene.add(hemiLight);

    const keyLight = new THREE.DirectionalLight(0xeef8f6, 1.25);
    keyLight.position.set(4.5, 5.2, 6.0);
    if (!isSoftwareGl) {
      keyLight.castShadow = true;
      keyLight.shadow.mapSize.set(1024, 1024);
      keyLight.shadow.camera.near = 1;
      keyLight.shadow.camera.far = 20;
      keyLight.shadow.camera.left = -4;
      keyLight.shadow.camera.right = 4;
      keyLight.shadow.camera.top = 4;
      keyLight.shadow.camera.bottom = -4;
      keyLight.shadow.bias = -0.0005;
      keyLight.shadow.normalBias = 0.02;
    }
    scene.add(keyLight);

    const rimLight = new THREE.DirectionalLight(0x00d4b5, 1.45);
    rimLight.position.set(-5.2, 2.6, -4.5);
    scene.add(rimLight);

    const fillLight = new THREE.DirectionalLight(0x10d67e, 0.5);
    fillLight.position.set(2.8, -3.5, 3.2);
    scene.add(fillLight);

    const coreAccentLight = new THREE.PointLight(0x10d67e, 1.2, 12, 2);
    coreAccentLight.position.set(0, 0.2, 2.6);
    scene.add(coreAccentLight);

    if (!isSoftwareGl) {
      RectAreaLightUniformsLib.init();
      const softbox = new THREE.RectAreaLight(0x7be8d6, 0.55, 5.4, 1.2);
      softbox.position.set(0, 4.4, 3.0);
      softbox.lookAt(0, 0, 0);
      scene.add(softbox);
    }

    const core = buildAutomationCore(renderer, isSoftwareGl);
    scene.add(core.root);

    if (!isSoftwareGl) {
      renderer.compile(scene, camera);
    }

    let pointerX = 0;
    let pointerY = 0;
    const onPointerMove = (e: PointerEvent) => {
      if (reducedMotionRef.current) return;
      pointerX = (e.clientX / window.innerWidth) * 2 - 1;
      pointerY = (e.clientY / window.innerHeight) * 2 - 1;
    };
    window.addEventListener('pointermove', onPointerMove, { passive: true });

    let isDesktop = (container.clientWidth || window.innerWidth) >= 1024;
    const onResize = () => {
      const w = container.clientWidth || window.innerWidth;
      const h = container.clientHeight || window.innerHeight;
      if (w < 1 || h < 1) return;
      isDesktop = w >= 1024;
      camera.aspect = w / h;
      camera.updateProjectionMatrix();
      renderer.setSize(w, h, false);
      renderer.setPixelRatio(isSoftwareGl ? 1 : Math.min(window.devicePixelRatio, 2));
    };
    window.addEventListener('resize', onResize, { passive: true });
    const resizeObserver = new ResizeObserver(onResize);
    resizeObserver.observe(container);

    let contextLost = false;
    const onLost = (e: Event) => {
      e.preventDefault();
      contextLost = true;
    };
    const onRestored = () => {
      contextLost = false;
    };
    renderer.domElement.addEventListener('webglcontextlost', onLost);
    renderer.domElement.addEventListener('webglcontextrestored', onRestored);

    const cur = {
      x: 0,
      y: -0.92,
      scale: 0.78,
      rotX: 0.14,
      rotY: -0.32,
      rotZ: 0.03,
      explode: 0.06,
      wHero: 1,
      wBrowser: 0,
      wRepo: 0,
      wHeal: 0,
      healSplit: 0,
      wSeq: 0,
      wNodes: 0,
      wResults: 0,
      mouseX: 0,
      mouseY: 0,
    };

    const clock = new THREE.Clock();
    let elapsed = 0;
    let frameId = 0;
    let disposed = false;

    const afterDraw = (cb: () => void) => {
      const gl = renderer.getContext() as WebGL2RenderingContext;
      const sync = gl.fenceSync?.(gl.SYNC_GPU_COMMANDS_COMPLETE, 0);
      gl.flush();
      const poll = () => {
        if (disposed) return;
        const state = sync && gl.getSyncParameter(sync, gl.SYNC_STATUS);
        if (state === gl.UNSIGNALED) {
          frameId = window.setTimeout(poll, 5);
        } else {
          if (sync) gl.deleteSync(sync);
          frameId = window.setTimeout(cb, 80);
        }
      };
      frameId = window.setTimeout(poll, 5);
    };

    const tick = () => {
      if (disposed) return;
      if (contextLost) {
        frameId = requestAnimationFrame(tick);
        return;
      }

      const rawDt = clock.getDelta();
      const dt = Math.min(rawDt, 0.05);
      elapsed += dt;
      const motionScale = reducedMotionRef.current ? 0 : 1;

      const t = progressRef.current;
      const target = sampleKeyframes(t);

      const aspectRatioFactor = THREE.MathUtils.clamp(camera.aspect / 1.55, 0.78, 1.15);
      const targetX = isDesktop ? target.x * aspectRatioFactor : 0;
      const targetY = isDesktop ? target.y : t < 0.4 ? -0.78 : 1.05;
      const targetScale = isDesktop
        ? target.scale * THREE.MathUtils.clamp(camera.aspect / 1.48, 0.86, 1.04)
        : target.scale * 0.54;

      const lambda = reducedMotionRef.current ? 18 : 6.4;
      const layerLambda = reducedMotionRef.current ? 20 : 11.5;

      cur.x = THREE.MathUtils.damp(cur.x, targetX, lambda, dt);
      cur.y = THREE.MathUtils.damp(cur.y, targetY, lambda, dt);
      cur.scale = THREE.MathUtils.damp(cur.scale, targetScale, lambda, dt);
      cur.rotX = THREE.MathUtils.damp(cur.rotX, target.rotX, lambda, dt);
      cur.rotY = THREE.MathUtils.damp(cur.rotY, target.rotY, lambda, dt);
      cur.rotZ = THREE.MathUtils.damp(cur.rotZ, target.rotZ, lambda, dt);
      cur.explode = THREE.MathUtils.damp(cur.explode, target.explode, lambda, dt);

      cur.wHero = THREE.MathUtils.damp(cur.wHero, target.wHero, layerLambda, dt);
      cur.wBrowser = THREE.MathUtils.damp(cur.wBrowser, target.wBrowser, layerLambda, dt);
      cur.wRepo = THREE.MathUtils.damp(cur.wRepo, target.wRepo, layerLambda, dt);
      cur.wHeal = THREE.MathUtils.damp(cur.wHeal, target.wHeal, layerLambda, dt);
      cur.healSplit = THREE.MathUtils.damp(cur.healSplit, target.healSplit, 9.5, dt);
      cur.wSeq = THREE.MathUtils.damp(cur.wSeq, target.wSeq, layerLambda, dt);
      cur.wNodes = THREE.MathUtils.damp(cur.wNodes, target.wNodes, 6.2, dt);
      cur.wResults = THREE.MathUtils.damp(cur.wResults, target.wResults, layerLambda, dt);
      cur.mouseX = THREE.MathUtils.damp(cur.mouseX, pointerX, 4.0, dt);
      cur.mouseY = THREE.MathUtils.damp(cur.mouseY, pointerY, 4.0, dt);

      const floatY = Math.sin(elapsed * 1.15) * 0.065 * motionScale;
      const breathRotY = Math.sin(elapsed * 0.65) * 0.04 * motionScale;
      const breathRotX = Math.cos(elapsed * 0.52) * 0.025 * motionScale;

      core.root.position.set(cur.x, cur.y + floatY, 0);
      core.root.scale.setScalar(cur.scale);
      core.root.rotation.set(
        cur.rotX + breathRotX + cur.mouseY * 0.065 * motionScale,
        cur.rotY + breathRotY + cur.mouseX * 0.095 * motionScale,
        cur.rotZ,
      );

      // Smooth dynamic color lighting shift per chapter
      core.edgeLightsMat.color.lerp(_accentColor, Math.min(1, dt * 6));
      core.edgeLightsMat.emissive.lerp(_accentColor, Math.min(1, dt * 6));
      core.contactGlowMat.color.lerp(_accentColor, Math.min(1, dt * 6));
      rimLight.color.lerp(_secondaryColor, Math.min(1, dt * 5));
      coreAccentLight.color.lerp(_accentColor, Math.min(1, dt * 5));
      coreAccentLight.position.set(cur.x * 0.65, cur.y + 0.3, 2.8);

      // Outer subtle clearcoat glass separates cleanly in Chapter 2 exploded view
      const exp = cur.explode;
      core.glassFrontMesh.position.z = 0.28 + exp * 1.05;
      core.glassBackMesh.position.z = -0.28 - exp * 1.05;

      // 1. Hero & Chapter 5 OA Core Emblem
      core.heroCoreLayer.visible = cur.wHero > 0.04;
      core.heroCoreLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.86, 1, cur.wHero)));
      core.heroCoreLayer.position.z = 0.06 + (1 - cur.wHero) * -0.08;

      // 2. Chapter 1 — Browser Recorder Lens (zero glass glare washout!)
      core.browserLayer.visible = cur.wBrowser > 0.04;
      core.browserLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.86, 1, cur.wBrowser)));
      core.browserLayer.position.z = 0.14 + cur.wBrowser * 0.08;
      const cursorWave = Math.sin(elapsed * 1.25) * motionScale;
      core.cursorMesh.position.set(
        0.72 + cursorWave * 0.09,
        -0.78 + Math.cos(elapsed * 0.95) * 0.06 * motionScale,
        0.14,
      );

      // 3. Chapter 2 — Exploded Web Spy Priority Fallback Stack
      core.repoLayer.visible = cur.wRepo > 0.04;
      core.repoLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.88, 1, cur.wRepo)));
      core.repoLayer.position.z = 0.06 + exp * 0.26;
      core.repoTiles.forEach((tile, i) => {
        const wave = Math.sin(elapsed * 1.5 + i * 0.7) * 0.018 * motionScale;
        tile.position.z = 0.09 + exp * (0.2 + (3 - i) * 0.075) + wave;
      });

      // 4. Chapter 3 — Clean Self-Healing Split Frame (NO stray blocks behind or on top!)
      core.healingLayer.visible = cur.wHeal > 0.04;
      core.healingLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.88, 1, cur.wHeal)));
      core.healingLayer.position.z = 0.12 + cur.wHeal * 0.08;
      const splitGap = cur.healSplit * 0.48;
      core.healHalfLeft.position.x = -0.59 - splitGap;
      core.healHalfRight.position.x = 0.59 + splitGap;
      core.healHalfLeft.rotation.z = cur.healSplit * 0.075;
      core.healHalfRight.rotation.z = -cur.healSplit * 0.075;
      core.healHalfLeft.position.y = cur.healSplit * 0.12;
      core.healHalfRight.position.y = -cur.healSplit * 0.1;
      core.healSeamMat.opacity = cur.wHeal * (0.3 + cur.healSplit * 0.7);
      core.healSeamMat.emissiveIntensity = 1.6 + cur.healSplit * 2.4;

      // 5. Chapter 4 — Isometric Labeled Modular Visual Step Blocks (NO stray layers!)
      core.sequenceLayer.visible = cur.wSeq > 0.04;
      core.sequenceLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.86, 1, cur.wSeq)));
      core.sequenceLayer.position.z = 0.14 + cur.wSeq * 0.24;
      core.sequenceBlocks.forEach((block, i) => {
        const wave = Math.sin(elapsed * 1.6 - i * 0.6) * 0.025 * motionScale;
        block.position.z = cur.wSeq * (0.14 + (3 - i) * 0.08) + wave;
      });

      // 6. Chapter 5 — Three Well-Spaced In-Frame Orbiting Execution Nodes with Crisp Labels
      const open = cur.wNodes;
      core.nodesGroup.visible = open > 0.03;
      if (core.nodesGroup.visible) {
        core.nodes.forEach((node, i) => {
          const [ax, ay, az] = NODE_ANCHORS[i];
          const hoverX = Math.sin(elapsed * 0.85 + i * 2.0) * 0.12 * motionScale;
          const hoverY = Math.cos(elapsed * 1.05 + i * 1.7) * 0.14 * motionScale;
          _nodePos.set((ax + hoverX) * open, (ay + hoverY) * open, az * open);

          node.group.position.copy(_nodePos);
          node.group.scale.setScalar(Math.max(0.001, open));
          node.group.rotation.y = elapsed * (0.55 + i * 0.14) * motionScale;
          node.group.rotation.x = Math.sin(elapsed * 0.8 + i) * 0.2 * motionScale;

          // Position floating label directly beneath node
          node.labelSprite.position.set(_nodePos.x, _nodePos.y - 0.68 * open, _nodePos.z);
          (node.labelSprite.material as THREE.SpriteMaterial).opacity = THREE.MathUtils.clamp(
            (open - 0.15) * 1.35,
            0,
            1,
          );

          // Update tether line from hub center to node
          const lineAttr = node.tetherLine.geometry.getAttribute('position') as THREE.BufferAttribute;
          lineAttr.setXYZ(0, _zeroVec.x, _zeroVec.y, _zeroVec.z);
          lineAttr.setXYZ(1, _nodePos.x, _nodePos.y, _nodePos.z);
          lineAttr.needsUpdate = true;
          (node.tetherLine.material as THREE.LineBasicMaterial).opacity = open * 0.62;
        });
      }

      // 7. Chapter 6 — Unobstructed Results & Evidence Back Plate + Completion Ring Gyroscope
      core.resultsLayer.visible = cur.wResults > 0.04;
      core.resultsLayer.scale.setScalar(Math.max(0.01, THREE.MathUtils.lerp(0.88, 1, cur.wResults)));
      core.resultsLayer.position.z = -0.14;

      core.completionRingMat.opacity = cur.wResults * 0.94;
      core.completionRingGroup.visible = cur.wResults > 0.02;
      core.completionRingGroup.scale.setScalar(0.86 + cur.wResults * 0.16);
      core.completionRingGroup.rotation.z = elapsed * 0.18 * motionScale;
      core.completionRingGroup.rotation.x = (1 - cur.wResults) * 0.4;

      core.particles.rotation.y = elapsed * 0.035 * motionScale;

      renderer.render(scene, camera);

      if (isSoftwareGl) {
        afterDraw(tick);
      } else {
        frameId = requestAnimationFrame(tick);
      }
    };

    tick();

    return () => {
      disposed = true;
      cancelAnimationFrame(frameId);
      clearTimeout(frameId);
      window.removeEventListener('pointermove', onPointerMove);
      window.removeEventListener('resize', onResize);
      resizeObserver.disconnect();
      renderer.domElement.removeEventListener('webglcontextlost', onLost);
      renderer.domElement.removeEventListener('webglcontextrestored', onRestored);
      core.dispose();
      envTex.dispose();
      renderer.dispose();
      if (renderer.domElement.parentNode === container) {
        container.removeChild(renderer.domElement);
      }
    };
  }, [progressRef]);

  if (webglFailed) {
    return (
      <div className="flex h-full w-full items-center justify-center">
        <div className="h-64 w-64 rounded-3xl border border-[#10D67E]/40 bg-gradient-to-br from-[#0F2426] via-[#0B1114] to-[#0A1F1B] shadow-[0_0_80px_-20px_rgba(16,214,126,0.35)]" />
      </div>
    );
  }

  return <div ref={mountRef} className="relative h-full w-full" aria-hidden="true" />;
}
